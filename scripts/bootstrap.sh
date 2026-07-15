#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
#
# bootstrap.sh — the universal NativTerm bootstrap.
#
# Prepares a consistent, portable working environment on every supported
# platform (Linux, Android/Termux, macOS, iOS, Windows). It is idempotent and
# safe: by default it only creates directories, links the helper scripts into
# ~/.nativterm/bin and writes a profile snippet. Pass --with-tools to also
# install a baseline set of CLI utilities via the native package manager.
#
#   bootstrap.sh [--with-tools] [--prefix DIR]
#
source "$(dirname "$0")/lib/platform.sh"
source "$(dirname "$0")/lib/common.sh"

WITH_TOOLS=0
PREFIX="${NATIVTERM_HOME:-$HOME/.nativterm}"

while [ $# -gt 0 ]; do
    case "$1" in
        --with-tools) WITH_TOOLS=1 ;;
        --prefix) PREFIX="$2"; shift ;;
        -h|--help) sed -n '3,14p' "$0"; exit 0 ;;
        *) die "unknown arg: $1" ;;
    esac
    shift
done

SRC="$(cd "$(dirname "$0")" && pwd)"

log "Bootstrap for $PLATFORM_OS / $PLATFORM_ARCH ($PLATFORM_ABI)"
log "Prefix: $PREFIX"

ensure_dir "$PREFIX" "$PREFIX/bin" "$PREFIX/lib" "$PREFIX/tmp"

# Link the helper scripts into PREFIX/bin (skip lib/ which is not executable).
for s in "$SRC"/*.sh; do
    [ -e "$s" ] || continue
    name="$(basename "$s" .sh)"
    [ "$name" = "bootstrap" ] && continue
    ln -sf "$s" "$PREFIX/bin/$name"
done
ln -sf "$SRC/lib" "$PREFIX/lib" 2>/dev/null || true
ok "Linked scripts -> $PREFIX/bin"

# Write a profile snippet that activates this environment.
cat > "$PREFIX/profile" <<EOF
# NativTerm bootstrap profile — source this from your shell rc.
export NATIVTERM_HOME="$PREFIX"
export PATH="$PREFIX/bin:\$PATH"
export TERM=xterm-256color
EOF
ok "Wrote $PREFIX/profile"

if [ "$WITH_TOOLS" = "1" ]; then
    if [ "$PLATFORM_PKG" = "unknown" ]; then
        warn "No package manager detected; skipping tool installation."
    else
        log "Installing baseline tools via $PLATFORM_PKG …"
        case "$PLATFORM_PKG" in
            apt)    sudo apt-get install -y curl wget git coreutils util-linux procps ;;
            dnf)    sudo dnf install -y curl wget git coreutils util-linux procps-ng ;;
            apk)    sudo apk add curl wget git coreutils util-linux procps ;;
            pacman) sudo pacman -S --noconfirm curl wget git coreutils util-linux procps ;;
            brew)   brew install curl wget git coreutils ;;
            pkg)    pkg install -y curl wget git coreutils procps ;;
            winget) winget install --accept-package-agreements Git.Git cURL.cURL ;;
            choco)  choco install -y git curl wget ;;
        esac
        ok "Baseline tools installed"
    fi
fi

hr() { printf '%s%*s%s\n' "$C_CYA" "48" "" "$C_RST" | tr ' ' '='; }
hr
log "Done. Activate with one of:"
echo "   source '$PREFIX/profile'        # current session"
case "$SHELL" in
    *zsh)  echo "   echo \"source '$PREFIX/profile'\" >> ~/.zshrc" ;;
    *bash) echo "   echo \"source '$PREFIX/profile'\" >> ~/.bashrc" ;;
    *)      echo "   echo \"source '$PREFIX/profile'\" >> ~/.profile" ;;
esac
hr
