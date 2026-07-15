#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
#
# common.sh — shared helpers used by every script in this repo.
# Source it after platform.sh:
#   source "$(dirname "$0")/lib/platform.sh"
#   source "$(dirname "$0")/lib/common.sh"

set -eu

# Colours (disabled automatically when output is not a TTY).
if [ -t 1 ]; then
    C_RED=$'\033[31m'; C_GRN=$'\033[32m'; C_YEL=$'\033[33m'
    C_BLU=$'\033[34m'; C_CYA=$'\033[36m'; C_RST=$'\033[0m'
else
    C_RED=''; C_GRN=''; C_YEL=''; C_BLU=''; C_CYA=''; C_RST=''
fi

log()  { printf '%s[•]%s %s\n'  "$C_BLU" "$C_RST" "$*"; }
ok()   { printf '%s[✓]%s %s\n'  "$C_GRN" "$C_RST" "$*"; }
warn() { printf '%s[!]%s %s\n'  "$C_YEL" "$C_RST" "$*" >&2; }
err()  { printf '%s[✗]%s %s\n'  "$C_RED" "$C_RST" "$*" >&2; }
die()  { err "$*"; exit 1; }

# Require root / administrator privileges for the current platform.
require_root() {
    case "$PLATFORM_OS" in
        windows) ;;  # Windows scripts run as the current user
        android) command -v su >/dev/null 2>&1 || die "root (su) required on Android" ;;
        *)  [ "$(id -u 2>/dev/null || echo 1)" = "0" ] || die "This operation requires root privileges" ;;
    esac
}

# True if we are running interactively.
is_interactive() { [ -t 0 ]; }

# Run a command quietly, returning its status.
quiet() { "$@" >/dev/null 2>&1; }

# Ask a yes/no question (defaults to "no" when not interactive).
confirm() {
    local prompt="$1"; local ans='n'
    if is_interactive; then
        printf '%s[y/N]%s %s ' "$C_YEL" "$C_RST" "$prompt"
        read -r ans
    fi
    case "$ans" in y|Y|yes|YES) return 0 ;; *) return 1 ;; esac
}

# Resolve the directory this script lives in (portable).
script_dir() {
    local src="${BASH_SOURCE[0]}"
    cd "$(dirname "$src")" >/dev/null 2>&1 && pwd
}

# Ensure a directory exists.
ensure_dir() { mkdir -p -- "$@"; }
