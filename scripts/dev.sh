#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# dev.sh — detect and install native toolchains on every platform.
source "$(dirname "$0")/lib/platform.sh"
source "$(dirname "$0")/lib/common.sh"

TOOLCHAIN_PKGS_linux_apt="build-essential cmake git pkg-config"
TOOLCHAIN_PKGS_linux_dnf="gcc gcc-c++ make cmake git pkgconf-pkg-config"
TOOLCHAIN_PKGS_linux_apk="build-base cmake git pkgconf"
TOOLCHAIN_PKGS_linux_pacman="base-devel cmake git pkgconf"
TOOLCHAIN_PKGS_android="clang make cmake git pkg-config"
TOOLCHAIN_PKGS_macos="coreutils make cmake git pkg-config"
TOOLCHAIN_PKGS_windows="mingw-w64-x86_64-toolchain cmake git"

detect_toolchain() {
    log "Detected toolchains:"
    for t in gcc g++ clang cc make cmake ninja go rustc cargo node python3 python perl; do
        if command -v "$t" >/dev/null 2>&1; then
            local v; v="$($t --version 2>/dev/null | head -1 || true)"
            printf '  %-10s %s\n' "$t" "${v:-present}"
        fi
    done
}

install_dev() {
    log "Installing base development toolchain for $PLATFORM_OS ($PLATFORM_PKG)…"
    local pkgs=""
    case "$PLATFORM_PKG" in
        apt)    pkgs="$TOOLCHAIN_PKGS_linux_apt" ;;
        dnf)    pkgs="$TOOLCHAIN_PKGS_linux_dnf" ;;
        apk)    pkgs="$TOOLCHAIN_PKGS_linux_apk" ;;
        pacman) pkgs="$TOOLCHAIN_PKGS_linux_pacman" ;;
        pkg)    pkgs="$TOOLCHAIN_PKGS_android" ;;
        brew)   pkgs="$TOOLCHAIN_PKGS_macos" ;;
        winget|choco) pkgs="$TOOLCHAIN_PKGS_windows" ;;
        *) die "do not know how to install dev tools on $PLATFORM_OS" ;;
    esac
    # shellcheck disable=SC2086
    "$(dirname "$0")/pkg.sh" install $pkgs
}

# Compile a quick C sanity program in the current directory.
c_test() {
    local f; f="$(mktemp /tmp/ntc.XXXXXX.c)"
    cat > "$f" <<'CEOF'
#include <stdio.h>
int main(){ printf("native build OK\n"); return 0; }
CEOF
    ${CC:-cc} "$f" -o "${f%.c}" && "${f%.c}" && rm -f "$f" "${f%.c}"
}

case "${1:-detect}" in
    detect) detect_toolchain ;;
    install) install_dev ;;
    test)   c_test ;;
    *) die "usage: dev.sh [detect|install|test]" ;;
esac
