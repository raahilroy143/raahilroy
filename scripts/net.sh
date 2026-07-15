#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# net.sh — real network diagnostics, portable across all supported platforms.
source "$(dirname "$0")/lib/platform.sh"
source "$(dirname "$0")/lib/common.sh"

cmd_netstat() {
    case "$PLATFORM_OS" in
        linux|android) command -v ss >/dev/null 2>&1 && ss -tunp 2>/dev/null || netstat -tunp 2>/dev/null ;;
        macos|ios)    netstat -tunp 2>/dev/null ;;
        windows)       netstat -tun 2>/dev/null ;;
    esac
}

cmd_ifaces() {
    case "$PLATFORM_OS" in
        linux|android) ip -o -4 addr show 2>/dev/null || ifconfig 2>/dev/null ;;
        macos|ios)    ifconfig -u 2>/dev/null ;;
        windows)       ipconfig 2>/dev/null ;;
    esac
}

public_ip() {
    curl -s --max-time 5 "${1:-https://api.ipify.org}" 2>/dev/null || echo "(offline)"
}

# TCP port probe using bash's built-in /dev/tcp (always available in bash).
probe() {
    local host="$1" port="$2"
    timeout 3 bash -c "exec 3<>/dev/tcp/$host/$port" 2>/dev/null \
        && ok "$host:$port is OPEN" || warn "$host:$port is closed/unreachable"
}

dns() {
    local h="$1"
    case "$PLATFORM_OS" in
        macos|ios)   dscacheutil -q host -a name "$h" 2>/dev/null || nslookup "$h" 2>/dev/null ;;
        linux|android) getent hosts "$h" 2>/dev/null || getent ahosts "$h" 2>/dev/null || nslookup "$h" 2>/dev/null ;;
        windows)       nslookup "$h" 2>/dev/null ;;
    esac
}

usage() {
    cat <<EOF
net.sh — network toolkit
  net.sh ifaces         list network interfaces / addresses
  net.sh stat           show active TCP/UDP sockets
  net.sh pubip [url]   show public IP (default api.ipify.org)
  net.sh dns <host>    resolve a hostname
  net.sh probe <h> <p> TCP-connect probe a host:port
  net.sh all            run everything
EOF
}

case "${1:-all}" in
    ifaces)  log "Network interfaces"; cmd_ifaces ;;
    stat)    log "Sockets"; cmd_netstat ;;
    pubip)   log "Public IP"; public_ip "${2:-}" ;;
    dns)     [ -z "${2:-}" ] && die "usage: net.sh dns <host>"; log "Resolve $2"; dns "$2" ;;
    probe)   [ -z "${2:-}" ] || [ -z "${3:-}" ] && die "usage: net.sh probe <host> <port>"; probe "$2" "$3" ;;
    all)
        log "Network interfaces"; cmd_ifaces; echo
        log "Active sockets"; cmd_netstat; echo
        log "Public IP"; public_ip ;;
    *) usage ;;
esac
