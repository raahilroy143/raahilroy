# Building the NativTerm APK

This sandbox has **no Android SDK/NDK or JDK**, so the APK cannot be compiled
here. Use either **GitHub Actions** (zero local setup) or your own machine.

## Option A — GitHub Actions (recommended)

The workflow `.github/workflows/build.yml` builds the debug APK with the full
Termux bootstrap embedded and uploads it as a downloadable artifact.

1. Push this repo to GitHub.
2. Go to **Actions ▸ Build APK ▸ Run workflow**.
3. When it finishes, download `nativterm-debug-apk` from the run's artifacts.

The workflow:
1. installs JDK 17 + Android SDK/NDK (26.3.11579264),
2. runs `make-bootstrap.sh --fetch` (pulls the latest Termux bootstrap for
   aarch64 / arm / x86_64 / i686),
3. runs `gradle assembleDebug`,
4. uploads `app/build/outputs/apk/debug/app-debug.apk`.

> For a signed release APK, add repo secrets `KEYSTORE_BASE64`,
> `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`; the workflow then also
> uploads `nativterm-release-apk`.

## Option B — local build

Prerequisites: JDK 17, Android SDK (`platforms;android-34`,
`build-tools;34.0.0`, `platform-tools`), NDK `26.3.11579264`, and Gradle 8.9
(`gradle wrapper --gradle-version 8.9` if you have no wrapper).

```bash
chmod +x build-apk.sh
./build-apk.sh
# -> app/build/outputs/apk/debug/app-debug.apk
```

`build-apk.sh` fetches the bootstrap automatically. If you ever need a custom
rootfs instead of Termux's, drop it in `bootstrap/src/<arch>/` and run
`./make-bootstrap.sh` (without `--fetch`).

## What "full bootstrap" means

`app/src/main/assets/bootstrap/<arch>.zip` is a minimal Linux rootfs
(bash + coreutils + libc) compiled for the ABI. At first launch `Bootstrap.kt`
extracts it into the app's private files dir and exec's `bin/bash --login`
inside the native PTY. If no zip is present for the device ABI the app falls
back to `/system/bin/sh`, so the terminal still works.

The binaries themselves are **Linux/ELF** (ARM/x86) — Android cannot execute
Windows/macOS/iOS native binaries, exactly like Termux. The cross-platform
value is the POSIX shell scripts in `scripts/`, which run unchanged on
Linux/Android/macOS/iOS/Windows.
