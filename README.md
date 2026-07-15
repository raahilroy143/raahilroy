# NativTerm — a native Android terminal

A **full native Android terminal emulator** with a JNI C backend, a built-in
Linux **bootstrap** (rootfs) installer, and a library of **cross-platform shell
scripts** that run natively on Linux, Android, macOS, iOS and Windows.

```
┌─────────────────────────────────────────────────────────┐
│  Kotlin UI (TerminalActivity, TerminalView, ExtraKeys)  │
│            ▲ data │              │ keystrokes            │
│            │      ▼                                       │
│     TerminalEmulator (VT100/xterm parser + scrollback)  │
│            ▲ bytes │             │ bytes                 │
│            │      ▼                                       │
│  NativeLib (JNI) ──► terminal_native.c (PTY fork/exec)│
│                                     │                    │
│                          /dev/ptmx + fork + execve      │
│                                     │                    │
│                          bootstrap rootfs (bash + utils) │
└─────────────────────────────────────────────────────────┘
```

## What is "native" here

* **Native PTY backend** (`app/src/main/jni/terminal_native.c`): opens a
  pseudo-terminal with `/dev/ptmx`, `grantpt`/`unlockpt`/`ptsname`, forks a
  child, sets the controlling terminal with `setsid` + `TIOCSCTTY`, and exec's
  a login shell. A reader thread streams PTY output back to Kotlin via a JNI
  callback. Built with the Android NDK via CMake (`externalNativeBuild`).
* **Native terminal emulator** (`TerminalEmulator.kt`): a hand-written
  VT100/xterm state machine — cursor motion, line/display erase, insert/delete
  line & char, SGR colours (16 + xterm 256), scroll regions, alternate
  screen, OSC title — plus a scrollback ring buffer.
* **Bootstrap** (`Bootstrap.kt` + `app/src/main/assets/bootstrap/*.zip`): a
  per-ABI Linux rootfs (Termux-style) extracted into the app's private files
  dir at first launch. Falls back to the device system shell if no archive is
  bundled.

## Build & run

Requirements: **Android Studio** (Hedgehog+), **Android NDK 26.3** (pinned in
`app/build.gradle`), SDK 34.

1. Open this folder in Android Studio (it will fetch Gradle 8.9).
2. Generate the bootstrap archives (see `app/src/main/assets/bootstrap/README.txt`):

   ```bash
   ./make-bootstrap.sh                 # from local bootstrap/src/<arch>
   # or fetch the official Termux bootstrap:
   BOOTSTRAP_URL_BASE=https://example.org/bootstrap-2024 ./make-bootstrap.sh --fetch
   ```

3. `Build ▸ Make Project`, then run on a device/emulator (arm64-v8a or x86_64).

If you skip step 2 the app still launches a working terminal using
`/system/bin/sh`.

## Platform / architecture support

The bundled shell scripts (`scripts/`) auto-detect the OS and CPU and behave
natively on:

| OS        | Detected as | Archs (arm64/aarch64, x86_64/amd64, armv7, i686, riscv64) |
|-----------|-------------|--------------------------------------------------------------------|
| Linux     | `linux`     | glibc / musl, all common arches                                   |
| Android   | `android`   | aarch64 (arm64-v8a) / arm (armeabi-v7a) via Termux or bootstrap |
| macOS     | `macos`     | Apple Silicon + Intel                                              |
| iOS       | `ios`       | iPhone/iPad (best-effort)                                         |
| Windows   | `windows`   | WSL, MSYS2, MinGW, Cygwin, Git Bash                             |

> **Scope note:** a single Android app cannot *execute* Windows/macOS/iOS
> native binaries — those are different kernels/ABIs. What *is* fully portable is
> **POSIX shell script**: every script in `scripts/` runs unmodified on all of
> the above from their respective shells. The Android app itself only executes
> Linux/ARM (or x86) ELF binaries inside its bootstrap, exactly like Termux.

## The shell scripts (`scripts/`)

| Script            | Purpose                                                        |
|------------------|----------------------------------------------------------------|
| `lib/platform.sh`| OS + arch + libc + package-manager detection (the core)        |
| `lib/common.sh`  | logging, `require_root`, `confirm`, `script_dir` helpers       |
| `sys-info.sh`    | real CPU/mem/kernel/network summary for the current host       |
| `net.sh`         | interfaces, sockets, public IP, DNS, TCP port probes          |
| `pkg.sh`         | one front-end for apt/dnf/apk/pacman/brew/pkg/winget/choco    |
| `dev.sh`         | detect & install native toolchains; C compile sanity test     |
| `bootstrap.sh`   | the universal bootstrap: links scripts, writes a profile       |
| `install.sh`     | install the helpers into `~/bin` or `/usr/local/bin`          |

Quick start on any supported machine:

```bash
cd scripts
bash lib/platform.sh --print     # see what was detected
bash sys-info.sh
bash net.sh all
bash bootstrap.sh --with-tools  # optional: install baseline CLI tools
source ~/.nativterm/profile
```

They reference each other by relative `lib/` paths, so they work from any CWD.

## License

MIT.
