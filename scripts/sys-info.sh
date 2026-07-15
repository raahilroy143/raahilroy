#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# sys-info.sh — print a real system/architecture summary on every platform.
source "$(dirname "$0")/lib/platform.sh"
source "$(dirname "$0")/lib/common.sh"

hr() { printf '%s%*s%s\n' "$C_CYA" "48" "" "$C_RST" | tr ' ' '='; }

hr
log "NativTerm system information"
hr

printf '%-16s %s\n' "OS:"        "$PLATFORM_OS"
printf '%-16s %s\n' "Arch:"      "$PLATFORM_ARCH ($PLATFORM_ABI)"
printf '%-16s %s\n' "Word size:" "$PLATFORM_BITS-bit"
printf '%-16s %s\n' "libc:"      "$PLATFORM_LIBC"
printf '%-16s %s\n' "Pkg mgr:"   "$PLATFORM_PKG"
printf '%-16s %s\n' "Kernel:"    "$(uname -srm 2>/dev/null)"
printf '%-16s %s\n' "Hostname:"  "$(uname -n 2>/dev/null)"
printf '%-16s %s\n' "Shell:"     "$SHELL"
printf '%-16s %s\n' "CPU:"       "$PLATFORM_CPU"

# OS-specific extras.
case "$PLATFORM_OS" in
    android)
        printf '%-16s %s\n' "Android SDK:" "$(getprop ro.build.version.sdk 2>/dev/null)"
        printf '%-16s %s\n' "Android:"     "$(getprop ro.build.version.release 2>/dev/null)"
        printf '%-16s %s\n' "Device:"      "$(getprop ro.product.model 2>/dev/null)" ;;
    macos|ios)
        if command -v sw_vers >/dev/null 2>&1; then
            printf '%-16s %s\n' "Product:" "$(sw_vers -productName 2>/dev/null)"
            printf '%-16s %s\n' "Version:" "$(sw_vers -productVersion 2>/dev/null)"
        fi ;;
    windows)
        if [ -f /proc/version ]; then
            printf '%-16s %s\n' "Subsystem:" "$(grep -o 'Microsoft\|WSL' /proc/version | head -1)"
        fi ;;
esac

# CPU cores.
case "$PLATFORM_OS" in
    linux|android)
        n="$(grep -c ^processor /proc/cpuinfo 2>/dev/null || echo '?')" ;;
    macos|ios)
        n="$(sysctl -n hw.ncpu 2>/dev/null || echo '?')" ;;
    windows)
        n="$(grep -c ^processor /proc/cpuinfo 2>/dev/null || echo '?')" ;;
    *) n='?' ;;
esac
printf '%-16s %s\n' "CPU cores:" "$n"

# Memory.
mem_line() {
    case "$PLATFORM_OS" in
        linux|android)
            free -h 2>/dev/null | awk '/Mem:/ {printf "total %s  used %s  free %s", $2, $3, $4}' ;;
        macos|ios)
            local t; t="$(sysctl -n hw.memsize 2>/dev/null)"
            [ -n "$t" ] && printf '%s bytes' "$t" ;;
        *) printf '%s' "n/a" ;;
    esac
}
printf '%-16s %s\n' "Memory:" "$(mem_line)"

# Uptime.
printf '%-16s %s\n' "Uptime:" "$(uptime 2>/dev/null | sed 's/^ *//' || echo n/a)"

# Public IP (best-effort, requires network).
pub_ip="$(curl -s --max-time 4 https://api.ipify.org 2>/dev/null || true)"
[ -n "$pub_ip" ] && printf '%-16s %s\n' "Public IP:" "$pub_ip"

ok "Detection complete for $PLATFORM_OS / $PLATFORM_ARCH"
