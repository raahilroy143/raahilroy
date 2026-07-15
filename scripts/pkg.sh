#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# pkg.sh — a single package-manager front-end for every platform.
#
#   linux/glibc  -> apt | dnf | apk | pacman
#   android       -> pkg (Termux) / the NativTerm bootstrap
#   macos         -> brew
#   windows      -> winget | choco
#
# Exposes: pkg_update | pkg_install <pkgs> | pkg_remove <pkgs> | pkg_search <q>
source "$(dirname "$0")/lib/platform.sh"
source "$(dirname "$0")/lib/common.sh"

pkg_update() {
    case "$PLATFORM_PKG" in
        apt)    require_root; sudo apt-get update -y ;;
        dnf)    require_root; sudo dnf check-update ;;
        apk)    require_root; sudo apk update ;;
        pacman) require_root; sudo pacman -Sy ;;
        brew)   brew update ;;
        pkg)    pkg update ;;
        winget) winget source update ;;
        choco)  choco upgrade all -y ;;
        *) die "no package manager for $PLATFORM_OS" ;;
    esac
}

pkg_install() {
    [ $# -eq 0 ] && die "usage: pkg_install <pkg> [pkg ...]"
    case "$PLATFORM_PKG" in
        apt)    require_root; sudo apt-get install -y "$@" ;;
        dnf)    require_root; sudo dnf install -y "$@" ;;
        apk)    require_root; sudo apk add "$@" ;;
        pacman) require_root; sudo pacman -S --noconfirm "$@" ;;
        brew)   brew install "$@" ;;
        pkg)    pkg install -y "$@" ;;
        winget) winget install --accept-package-agreements --accept-source-agreements "$@" ;;
        choco)  choco install -y "$@" ;;
        *) die "no package manager for $PLATFORM_OS" ;;
    esac
}

pkg_remove() {
    [ $# -eq 0 ] && die "usage: pkg_remove <pkg> [pkg ...]"
    case "$PLATFORM_PKG" in
        apt)    require_root; sudo apt-get remove -y "$@" ;;
        dnf)    require_root; sudo dnf remove -y "$@" ;;
        apk)    require_root; sudo apk del "$@" ;;
        pacman) require_root; sudo pacman -R --noconfirm "$@" ;;
        brew)   brew uninstall "$@" ;;
        pkg)    pkg uninstall "$@" ;;
        winget) winget uninstall "$@" ;;
        choco)  choco uninstall -y "$@" ;;
        *) die "no package manager for $PLATFORM_OS" ;;
    esac
}

pkg_search() {
    [ $# -eq 0 ] && die "usage: pkg_search <query>"
    case "$PLATFORM_PKG" in
        apt)    apt-cache search "$@" ;;
        dnf)    dnf search "$@" ;;
        apk)    apk search "$@" ;;
        pacman) pacman -Ss "$@" ;;
        brew)   brew search "$@" ;;
        pkg)    pkg search "$@" ;;
        winget) winget search "$@" ;;
        choco)  choco search "$@" ;;
        *) die "no package manager for $PLATFORM_OS" ;;
    esac
}

case "${1:-}" in
    update)  pkg_update ;;
    install) shift; pkg_install "$@" ;;
    remove)  shift; pkg_remove "$@" ;;
    search)  shift; pkg_search "$@" ;;
    "")      log "pkg manager for $PLATFORM_OS = $PLATFORM_PKG"; echo "use: update|install|remove|search" ;;
    *) die "unknown subcommand: $1" ;;
esac
