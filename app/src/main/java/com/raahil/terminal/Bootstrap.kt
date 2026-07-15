package com.raahil.terminal

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Bootstraps the embedded Linux userland (the "bootstrap") into the app's
 * private files directory and builds the environment the shell runs in.
 *
 * The bootstrap is a zip of a minimal Linux rootfs (bin/, lib/, etc.)
 * compiled for the device ABI. `make-bootstrap.sh` in the repo produces one
 * per architecture and drops it in `app/src/main/assets/bootstrap/`.
 *
 * If no prebuilt bootstrap is bundled (e.g. during development), the app
 * gracefully falls back to the device's system shell so the terminal still
 * works.
 */
object Bootstrap {

    private const val TAG = "NativTerm/Bootstrap"
    private const val MARKER = ".bootstrap-installed"

    /** Map the device ABI to a bootstrap folder / zip name. */
    fun archName(): String {
        val abi = if (Build.SUPPORTED_ABIS.isNotEmpty()) Build.SUPPORTED_ABIS[0] else Build.CPU_ABI
        return when {
            abi.contains("arm64") || abi.contains("aarch64") -> "aarch64"
            abi.contains("armeabi") || abi.contains("arm") -> "arm"
            abi.contains("x86_64") || abi.contains("amd") -> "x86_64"
            abi.contains("x86") || abi.contains("i686") || abi.contains("i386") -> "i686"
            else -> "aarch64"
        }
    }

    fun rootDir(ctx: Context): File = File(ctx.filesDir, "bootstrap")

    fun isInstalled(ctx: Context): Boolean = File(rootDir(ctx), MARKER).exists()

    /**
     * Install the bootstrap. Calls [onProgress] with a status string, [onDone]
     * when ready, [onError] on failure. Runs on a background thread.
     */
    fun ensureInstalled(
        ctx: Context,
        onProgress: (String) -> Unit,
        onDone: (BootstrapInfo) -> Unit,
        onError: (Exception) -> Unit
    ) {
        Thread {
            try {
                val root = rootDir(ctx)
                root.mkdirs()
                if (!isInstalled(ctx)) {
                    val assetName = "bootstrap/${archName()}.zip"
                    onProgress("Installing bootstrap ($assetName)…")
                    val installed = try {
                        ctx.assets.open(assetName).use { input ->
                            unzip(input, root)
                            true
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "No bundled bootstrap ($assetName): $e")
                        false
                    }
                    if (installed) {
                        File(root, MARKER).writeText(archName())
                    } else {
                        Log.i(TAG, "Using system-shell fallback (no bootstrap bundled).")
                    }
                }

                val info = buildInfo(ctx, root)
                onProgress("Ready.")
                onDone(info)
            } catch (e: Exception) {
                Log.e(TAG, "Bootstrap failed", e)
                onError(e)
            }
        }.start()
    }

    private fun unzip(input: java.io.InputStream, dest: File) {
        BufferedInputStream(input).use { bis ->
            ZipInputStream(bis).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val outFile = File(dest, entry.name)
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            val buf = ByteArray(8192)
                            var len: Int
                            while (zis.read(buf).also { len = it } > 0) {
                                fos.write(buf, 0, len)
                            }
                        }
                        if (entry.name.endsWith("/bin/login") ||
                            entry.name.endsWith("/bin/bash") ||
                            entry.name.endsWith("/bin/sh")
                        ) {
                            outFile.setExecutable(true)
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
    }

    data class BootstrapInfo(
        val shellCommand: Array<String>,
        val environment: Array<String>,
        val cwd: String,
        val usesBootstrap: Boolean
    )

    private fun buildInfo(ctx: Context, root: File): BootstrapInfo {
        val home = ctx.filesDir.absolutePath
        val shellBin = File(root, "bin")
        val hasBash = File(shellBin, "bash").exists()
        val hasLogin = File(shellBin, "login").exists()

        val env = LinkedHashMap<String, String>()
        env["HOME"] = home
        env["TMPDIR"] = ctx.cacheDir.absolutePath
        env["TERM"] = "xterm-256color"
        env["LANG"] = "C.UTF-8"
        env["LC_ALL"] = "C.UTF-8"
        env["ANDROID_ROOT"] = System.getenv("ANDROID_ROOT") ?: "/system"
        env["ANDROID_DATA"] = System.getenv("ANDROID_DATA") ?: "/data"
        env["PATH"] = "${shellBin.absolutePath}:/system/bin:/system/xbin:/sbin:/vendor/bin"
        env["LD_LIBRARY_PATH"] = File(root, "lib").absolutePath

        val (cmd, usesBootstrap) = if (hasBash || hasLogin) {
            val c = if (hasLogin) arrayOf("${shellBin.absolutePath}/login", "-p", "-f", "u0_a1")
            else arrayOf("${shellBin.absolutePath}/bash", "--login")
            c to true
        } else {
            arrayOf("/system/bin/sh", "-l") to false
        }

        for (k in listOf("ANDROID_STORAGE", "EXTERNAL_STORAGE")) {
            System.getenv(k)?.let { env[k] = it }
        }

        return BootstrapInfo(
            shellCommand = cmd,
            environment = env.map { "${it.key}=${it.value}" }.toTypedArray(),
            cwd = home,
            usesBootstrap = usesBootstrap
        )
    }
}
