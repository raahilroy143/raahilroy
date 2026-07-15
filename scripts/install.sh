#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# install.sh — install the NativTerm helper scripts system- or user-wide.
#
#   install.sh            link into ~/.local/bin (or ~/bin)
#   install.sh --system  link into /usr/local/bin (requires root)
source "$(dirname "$0")/lib/platform.sh"
source "$(dirname "$0")/lib/common.sh"

SYSTEM=0
while [ $# -gt 0 ]; do
    case "$1" in
        --system) SYSTEM=1 ;;
        -h|--help) sed -n '2,6p' "$0"; exit 0 ;;
        *) die "unknown arg: $1" ;;
    esac
    shift
done

SRC="$(cd "$(dirname "$0")" && pwd)"

if [ "$SYSTEM" = "1" ]; then
    require_root
    DEST="/usr/local/bin"
else
    DEST="${XDG_BIN_HOME:-$HOME/.local/bin}"
    [ -d "$HOME/bin" ] && DEST="$HOME/bin"
fi
ensure_dir "$DEST"

linked=0
for s in "$SRC"/*.sh; do
    [ -e "$s" ] || continue
    name="$(basename "$s" .sh)"
    [ "$name" = "bootstrap" ] && continue
    ln -sf "$s" "$DEST/$name"
    linked=$((linked+1))
done
ok "Installed $linked commands into $DEST"
log "Make sure $DEST is on your PATH."
