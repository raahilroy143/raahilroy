/*
 * terminal_native.c
 *
 * Native terminal backend for NativTerm.
 *
 * This is the "native" heart of the app: it opens a pseudo-terminal (PTY),
 * forks a child process and exec's a shell inside that PTY, then streams I/O
 * between the Java/Kotlin layer and the PTY master fd.
 *
 * It is written in plain C and built with the Android NDK via CMake. It does
 * NOT depend on <util.h>/forkpty (which is not reliably available across all
 * Android API levels); instead it allocates the PTY manually using
 * /dev/ptmx + grantpt/unlockpt/ptsname and sets up the controlling terminal
 * with setsid() + TIOCSCTTY.
 */

#include <jni.h>
#include <stdint.h>
#include <unistd.h>
#include <stdlib.h>
#include <string.h>
#include <fcntl.h>
#include <pthread.h>
#include <signal.h>
#include <errno.h>
#include <sys/ioctl.h>
#include <termios.h>
#include <android/log.h>

#define TAG "NativTerm/Native"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

/* Callback method name invoked on the NativeLib instance for incoming data. */
#define CB_CLASS "com/raahil/terminal/NativeLib"
#define CB_METHOD "onData"
#define CB_SIG "([B)V"

typedef struct Session {
    int master_fd;          /* PTY master file descriptor */
    pid_t pid;              /* child shell pid */
    JavaVM *vm;             /* cached JVM pointer */
    jobject obj;            /* global ref to the NativeLib instance */
    jmethodID on_data;      /* cached callback method id */
    volatile int running;   /* reader loop guard */
    pthread_t reader;       /* reader thread */
    int exit_status;        /* populated when child exits */
} Session;

/* ---- small helpers ---------------------------------------------------- */

static char **jstring_array_to_c(JNIEnv *env, jobjectArray arr) {
    if (arr == NULL) return NULL;
    jsize n = (*env)->GetArrayLength(env, arr);
    char **out = (char **)calloc((size_t)n + 1, sizeof(char *));
    for (jsize i = 0; i < n; i++) {
        jstring s = (jstring)(*env)->GetObjectArrayElement(env, arr, i);
        if (s == NULL) { out[i] = NULL; continue; }
        const char *c = (*env)->GetStringUTFChars(env, s, NULL);
        out[i] = strdup(c);
        (*env)->ReleaseStringUTFChars(env, s, c);
        (*env)->DeleteLocalRef(env, s);
    }
    out[n] = NULL;
    return out;
}

static void free_c_string_array(char **arr) {
    if (!arr) return;
    for (size_t i = 0; arr[i]; i++) free(arr[i]);
    free(arr);
}

/* Minimal execvpe: search $PATH (from envp) for `file`, then execve. */
static void my_execvpe(const char *file, char *const argv[], char *const envp[]) {
    if (file[0] == '/' || strchr(file, '/') != NULL) {
        execve(file, argv, envp);
        return;
    }
    const char *path = NULL;
    for (int i = 0; envp && envp[i]; i++) {
        if (strncmp(envp[i], "PATH=", 5) == 0) { path = envp[i] + 5; break; }
    }
    if (!path || !*path) { execvp(file, argv); return; }

    char buf[4096];
    const char *p = path;
    while (*p) {
        size_t len = 0;
        while (*p && *p != ':') { buf[len++] = *p++; }
        if (*p == ':') p++;
        if (len + strlen(file) + 2 >= sizeof(buf)) continue;
        if (len && buf[len - 1] != '/') buf[len++] = '/';
        strcpy(buf + len, file);
        execve(buf, argv, envp);
        if (errno != ENOENT && errno != EACCES) break;
    }
    /* fall back to default search */
    execvp(file, argv);
}

/* ---- reader thread ---------------------------------------------------- */

static void *reader_thread(void *arg) {
    Session *s = (Session *)arg;
    JNIEnv *env = NULL;
    if ((*s->vm)->AttachCurrentThread(s->vm, &env, NULL) != JNI_OK) {
        LOGE("reader: could not attach thread");
        return NULL;
    }

    char buf[4096];
    while (s->running) {
        ssize_t n = read(s->master_fd, buf, sizeof(buf));
        if (n > 0) {
            jbyteArray arr = (*env)->NewByteArray(env, (jsize)n);
            if (!arr) break;
            (*env)->SetByteArrayRegion(env, arr, 0, (jsize)n, (jbyte *)buf);
            (*env)->CallVoidMethod(env, s->obj, s->on_data, arr);
            (*env)->DeleteLocalRef(env, arr);
        } else if (n < 0) {
            if (errno == EINTR) continue;
            break;
        } else {
            /* EOF: child closed the PTY */
            break;
        }
    }

    s->running = 0;
    (*s->vm)->DetachCurrentThread(s->vm);
    return NULL;
}

/* ---- JNI entry points ------------------------------------------------- */

JNIEXPORT jlong JNICALL
Java_com_raahil_terminal_NativeLib_createSession(JNIEnv *env, jobject thiz,
                                                  jobjectArray cmd,
                                                  jobjectArray envArr,
                                                  jstring cwd) {
    char **argv = jstring_array_to_c(env, cmd);
    char **envp = jstring_array_to_c(env, envArr);
    const char *cwd_c = (cwd != NULL) ? (*env)->GetStringUTFChars(env, cwd, NULL) : NULL;

    if (!argv || !argv[0]) {
        LOGE("createSession: empty command");
        free_c_string_array(argv);
        free_c_string_array(envp);
        if (cwd_c) (*env)->ReleaseStringUTFChars(env, cwd, cwd_c);
        return -1;
    }

    int master = open("/dev/ptmx", O_RDWR);
    if (master < 0) {
        LOGE("createSession: open /dev/ptmx failed: %s", strerror(errno));
        free_c_string_array(argv);
        free_c_string_array(envp);
        if (cwd_c) (*env)->ReleaseStringUTFChars(env, cwd, cwd_c);
        return -1;
    }

    if (grantpt(master) != 0 || unlockpt(master) != 0) {
        LOGE("createSession: grantpt/unlockpt failed: %s", strerror(errno));
        close(master);
        free_c_string_array(argv);
        free_c_string_array(envp);
        if (cwd_c) (*env)->ReleaseStringUTFChars(env, cwd, cwd_c);
        return -1;
    }

    char pts_name[256];
    char *pts = ptsname(master);
    if (!pts) {
        close(master);
        free_c_string_array(argv);
        free_c_string_array(envp);
        if (cwd_c) (*env)->ReleaseStringUTFChars(env, cwd, cwd_c);
        return -1;
    }
    strncpy(pts_name, pts, sizeof(pts_name) - 1);
    pts_name[sizeof(pts_name) - 1] = '\0';

    int slave = open(pts_name, O_RDWR);
    if (slave < 0) {
        LOGE("createSession: open slave failed: %s", strerror(errno));
        close(master);
        free_c_string_array(argv);
        free_c_string_array(envp);
        if (cwd_c) (*env)->ReleaseStringUTFChars(env, cwd, cwd_c);
        return -1;
    }

    pid_t pid = fork();
    if (pid < 0) {
        LOGE("createSession: fork failed: %s", strerror(errno));
        close(slave);
        close(master);
        free_c_string_array(argv);
        free_c_string_array(envp);
        if (cwd_c) (*env)->ReleaseStringUTFChars(env, cwd, cwd_c);
        return -1;
    }

    if (pid == 0) {
        /* ---- child ---- */
        setsid();
        if (ioctl(slave, TIOCSCTTY, 0) < 0) { /* best effort */ }
        dup2(slave, STDIN_FILENO);
        dup2(slave, STDOUT_FILENO);
        dup2(slave, STDERR_FILENO);
        if (slave > STDERR_FILENO) close(slave);
        close(master);

        if (cwd_c && chdir(cwd_c) != 0) {
            /* ignore; keep current dir */
        }

        /* Reset some terminal attributes to a sane interactive state. */
        struct termios t;
        if (tcgetattr(STDIN_FILENO, &t) == 0) {
            t.c_lflag |= (ICANON | ECHO | ISIG);
            t.c_iflag |= (ICRNL | BRKINT);
            t.c_oflag |= (OPOST | ONLCR);
            tcsetattr(STDIN_FILENO, TCSANOW, &t);
        }

        my_execvpe(argv[0], argv, envp);
        /* If we get here, exec failed. */
        write(STDERR_FILENO, "exec failed\n", 12);
        _exit(127);
    }

    /* ---- parent ---- */
    close(slave);

    if (cwd_c) (*env)->ReleaseStringUTFChars(env, cwd, cwd_c);

    Session *s = (Session *)calloc(1, sizeof(Session));
    if (!s) {
        kill(pid, SIGKILL);
        close(master);
        free_c_string_array(argv);
        free_c_string_array(envp);
        return -1;
    }
    s->master_fd = master;
    s->pid = pid;
    s->running = 1;
    s->exit_status = -1;

    (*env)->GetJavaVM(env, &s->vm);
    s->obj = (*env)->NewGlobalRef(env, thiz);
    jclass cls = (*env)->GetObjectClass(env, thiz);
    s->on_data = (*env)->GetMethodID(env, cls, CB_METHOD, CB_SIG);
    (*env)->DeleteLocalRef(env, cls);

    free_c_string_array(argv);
    free_c_string_array(envp);

    if (s->on_data == NULL) {
        LOGE("createSession: callback method not found");
        s->running = 0;
        kill(pid, SIGKILL);
        close(master);
        (*env)->DeleteGlobalRef(env, s->obj);
        free(s);
        return -1;
    }

    if (pthread_create(&s->reader, NULL, reader_thread, s) != 0) {
        LOGE("createSession: pthread_create failed");
        s->running = 0;
        kill(pid, SIGKILL);
        close(master);
        (*env)->DeleteGlobalRef(env, s->obj);
        free(s);
        return -1;
    }

    LOGI("createSession: started pid=%d master=%d", (int)pid, master);
    return (jlong)(intptr_t)s;
}

JNIEXPORT jint JNICALL
Java_com_raahil_terminal_NativeLib_write(JNIEnv *env, jobject thiz,
                                         jlong handle, jbyteArray data, jint len) {
    Session *s = (Session *)(intptr_t)handle;
    if (!s || s->master_fd < 0) return -1;
    jbyte *buf = (*env)->GetByteArrayElements(env, data, NULL);
    ssize_t written = 0;
    while (written < len) {
        ssize_t n = write(s->master_fd, buf + written, (size_t)(len - written));
        if (n < 0) {
            if (errno == EINTR) continue;
            break;
        }
        written += n;
    }
    (*env)->ReleaseByteArrayElements(env, data, buf, JNI_ABORT);
    return (jint)written;
}

JNIEXPORT void JNICALL
Java_com_raahil_terminal_NativeLib_setWindowSize(JNIEnv *env, jobject thiz,
                                                 jlong handle, jint cols, jint rows) {
    Session *s = (Session *)(intptr_t)handle;
    if (!s || s->master_fd < 0) return;
    struct winsize ws;
    memset(&ws, 0, sizeof(ws));
    ws.ws_col = (unsigned short)cols;
    ws.ws_row = (unsigned short)rows;
    ioctl(s->master_fd, TIOCSWINSZ, &ws);
}

JNIEXPORT jint JNICALL
Java_com_raahil_terminal_NativeLib_waitForExit(JNIEnv *env, jobject thiz,
                                               jlong handle, jint timeoutMs) {
    Session *s = (Session *)(intptr_t)handle;
    if (!s) return -1;
    int status = 0;
    /* Non-blocking check first. */
    pid_t r = waitpid(s->pid, &status, WNOHANG);
    if (r == s->pid) {
        s->exit_status = WIFEXITED(status) ? WEXITSTATUS(status) : -1;
        return s->exit_status;
    }
    if (timeoutMs <= 0) return -2; /* still running */

    /* Simple polling wait (good enough for a terminal app). */
    int steps = timeoutMs / 20;
    while (steps-- > 0) {
        r = waitpid(s->pid, &status, WNOHANG);
        if (r == s->pid) {
            s->exit_status = WIFEXITED(status) ? WEXITSTATUS(status) : -1;
            return s->exit_status;
        }
        usleep(20000);
    }
    return -2; /* still running */
}

JNIEXPORT void JNICALL
Java_com_raahil_terminal_NativeLib_close(JNIEnv *env, jobject thiz, jlong handle) {
    Session *s = (Session *)(intptr_t)handle;
    if (!s) return;
    s->running = 0;
    if (s->pid > 0) {
        kill(s->pid, SIGHUP);
        kill(s->pid, SIGTERM);
        usleep(50000);
        kill(s->pid, SIGKILL);
        int status = 0;
        waitpid(s->pid, &status, 0);
    }
    if (s->master_fd >= 0) close(s->master_fd);
    if (s->reader) pthread_join(s->reader, NULL);
    if (s->obj) (*env)->DeleteGlobalRef(env, s->obj);
    free(s);
    LOGI("close: session closed");
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    return JNI_VERSION_1_6;
}
