#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
#
# platform.sh — universal OS + CPU architecture detection.
#
# Works natively on:
#   • Linux   (x86_64, i686, aarch64/arm64, armv7l, riscv64, ppc64le, …)
#   • Android (Termux / the NativTerm bootstrap shell)  -> arch aarch64/arm
#   • macOS   (Darwin, Intel + Apple Silicon)
#   • iOS     (Darwin on iPhone/iPad, best-effort)
#   • Windows (WSL, MSYS2, MinGW, Cygwin, Git Bash)
#
# After sourcing this file the following variables are exported and available
# to every other script in this repository:
#
#   PLATFORM_OS       one of: linux | android | macos | ios | windows
#   PLATFORM_ARCH     one of: x86_64 | i686 | aarch64 | armv7l | riscv64 | ppc64le | unknown
#   PLATFORM_ABI      android-style ABI: arm64-v8a | armeabi-v7a | x86_64 | x86
#   PLATFORM_LIBC     glibc | musl | bionic | apple | msvc | unknown
#   PLATFORM_PKG      package manager: apt | dnf | apk | pacman | brew | pkg (termux) | choco | winget | unknown
#   PLATFORM_BITS     64 | 32
#
# Usage:  source "$(dirname "$0")/lib/platform.sh"   (or ./platform.sh to just print)

set -eu

__plat_uname_s="$(uname -s 2>/dev/null || echo Unknown)"
__plat_uname_m="$(uname -m 2>/dev/null || echo Unknown)"
__plat_ostype="${OSTYPE:-}"

# ---------------------------------------------------------------- OS detect
__detect_os() {
    local s="$1" m="$2" ot="$3"

    # Android (Termux, or the NativTerm bootstrap) exposes getprop / ro.build.
    if command -v getprop >/dev/null 2>&1 && getprop ro.build.version.sdk >/dev/null 2>&1; then
        echo android; return
    fi
    case "$s" in
        Linux*)
            # WSL identifies itself in /proc/version.
            if grep -qi microsoft /proc/version 2>/dev/null; then echo windows; return; fi
            # Plain Android without getprop is rare, but be safe.
            if [ -d /system/app ] && [ -f /system/build.prop ] && ! command -v apt-get >/dev/null 2>&1; then
                echo android; return
            fi
            echo linux; return ;;
        Darwin*)
            # iOS devices report a machine id like "iPhone14,2" via sysctl.
            local mach=""
            mach="$(sysctl -n hw.machine 2>/dev/null || true)"
            case "$mach" in
                iPhone*|iPad*|iPod*) echo ios; return ;;
            esac
            # Fallback: a Darwin host with no /Applications is very likely iOS.
            if [ ! -d /Applications ] && [ -d /System/Library ]; then echo ios; return; fi
            echo macos; return ;;
        CYGWIN*|MINGW*|MSYS*) echo windows; return ;;
        *) echo unknown; return ;;
    esac
}

# Windows detection inside bash-on-Windows variants (Git Bash, Cygwin, MSYS2).
case "$__plat_ostype" in
    msys|cygwin|win32) __plat_os="windows" ;;
    *) __plat_os="$(__detect_os "$__plat_uname_s" "$__plat_uname_m" "$__plat_ostype")" ;;
esac

# ------------------------------------------------------------- arch detect
__detect_arch() {
    local m="$1"
    case "$m" in
        x86_64|amd64|AMD64)              echo x86_64 ;;
        i*86|i386|i486|i586|i686)        echo i686 ;;
        aarch64|arm64|armv8*|ARM64)       echo aarch64 ;;
        armv7*|armv7l|armhf)              echo armv7l ;;
        armv6*|armv6l)                     echo armv6l ;;
        riscv64|rv64)                      echo riscv64 ;;
        ppc64le|powerpc64le)               echo ppc64le ;;
        *)                                  echo unknown ;;
    esac
}
__plat_arch="$(__detect_arch "$__plat_uname_m")"

# --------------------------------------------------------------- ABI map
case "$__plat_arch" in
    aarch64) __plat_abi="arm64-v8a" ;;
    armv7l|armv6l) __plat_abi="armeabi-v7a" ;;
    x86_64)  __plat_abi="x86_64" ;;
    i686)     __plat_abi="x86" ;;
    *)        __plat_abi="unknown" ;;
esac

# -------------------------------------------------------------- libc map
__detect_libc() {
    case "$__plat_os" in
        android) echo bionic ;;
        macos|ios) echo apple ;;
        windows) echo msvc ;;
        linux)
            if ldd --version 2>&1 | grep -qi musl; then echo musl
            elif command -v getconf >/dev/null 2>&1 && getconf GNU_LIBC_VERSION >/dev/null 2>&1; then echo glibc
            else echo glibc; fi ;;
        *) echo unknown ;;
    esac
}
__plat_libc="$(__detect_libc)"

# --------------------------------------------------------- package manager
__detect_pkg() {
    case "$__plat_os" in
        windows)
            if command -v winget >/dev/null 2>&1; then echo winget
            elif command -v choco >/dev/null 2>&1; then echo choco
            else echo unknown; fi ;;
        macos)   command -v brew >/dev/null 2>&1 && echo brew || echo unknown ;;
        ios)     echo unknown ;;
        android) command -v pkg >/dev/null 2>&1 && echo pkg || echo unknown ;;
        linux)
            if command -v apt-get >/dev/null 2>&1; then echo apt
            elif command -v dnf >/dev/null 2>&1; then echo dnf
            elif command -v apk >/dev/null 2>&1; then echo apk
            elif command -v pacman >/dev/null 2>&1; then echo pacman
            else echo unknown; fi ;;
        *) echo unknown ;;
    esac
}
__plat_pkg="$(__detect_pkg)"

# -------------------------------------------------------------- bits
case "$__plat_arch" in
    x86_64|aarch64|armv8*|riscv64|ppc64le|arm64) __plat_bits="64" ;;
    *) __plat_bits="32" ;;
esac

# -------------------------------------------------------------- export
export PLATFORM_OS="$__plat_os"
export PLATFORM_ARCH="$__plat_arch"
export PLATFORM_ABI="$__plat_abi"
export PLATFORM_LIBC="$__plat_libc"
export PLATFORM_PKG="$__plat_pkg"
export PLATFORM_BITS="$__plat_bits"

# Pretty CPU name (best effort).
__plat_cpu="$(uname -p 2>/dev/null || echo "$__plat_arch")"
export PLATFORM_CPU="$__plat_cpu"

# --------------------------------------------------------- self run
if [ "${1:-}" = "--print" ] || [ -z "${_PLATFORM_SOURCED:-}" ]; then
    if [ "${BASH_SOURCE[0]}" = "$0" ]; then
        cat <<EOF
PLATFORM_OS      = $PLATFORM_OS
PLATFORM_ARCH    = $PLATFORM_ARCH
PLATFORM_ABI     = $PLATFORM_ABI
PLATFORM_LIBC    = $PLATFORM_LIBC
PLATFORM_PKG     = $PLATFORM_PKG
PLATFORM_BITS    = $PLATFORM_BITS
PLATFORM_CPU     = $PLATFORM_CPU
EOF
    fi
fi
export _PLATFORM_SOURCED=1
