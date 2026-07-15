#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
#
# make-bootstrap.sh — build the per-ABI bootstrap archives for the NativTerm
# Android app. The resulting zips are placed in:
#   app/src/main/assets/bootstrap/<arch>.zip
# and extracted at first launch by Bootstrap.kt.
#
# Two modes:
#   1) Local source tree (default / safest):
#      Provide a rootfs under bootstrap/src/<arch>/ (bin/, lib/, …) compiled
#      for that ABI, then run:  ./make-bootstrap.sh [arch...]
#
#   2) Fetch the official Termux bootstrap (needs network + a URL):
#      BOOTSTRAP_URL_BASE=https://.../bootstrap-<ver> ./make-bootstrap.sh --fetch [arch...]
#      The script appends the arch name (aarch64 / arm / i686 / x86_64).
#
# Supported arches: aarch64 arm x86_64 i686   (arm64-v8a / armeabi-v7a / x86_64 / x86)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
OUT="$ROOT/app/src/main/assets/bootstrap"
SRC_ROOT="$ROOT/bootstrap/src"
ALL_ARCH=(aarch64 arm x86_64 i686)
FETCH=0
# Default: the latest official Termux bootstrap (a full Linux userland for
# Android). Override with BOOTSTRAP_URL_BASE if you build your own rootfs.
URL_BASE="${BOOTSTRAP_URL_BASE:-https://github.com/termux/termux-packages/releases/download/bootstrap-2026.07.12-r1+apt.android-7}"

while [ $# -gt 0 ]; do
    case "$1" in
        --fetch) FETCH=1 ;;
        -h|--help) sed -n '2,16p' "$0"; exit 0 ;;
        -*) echo "unknown opt $1" >&2; exit 2 ;;
        *) break ;;
    esac
    shift
done

ARCHES=("$@")
[ ${#ARCHES[@]} -eq 0 ] && ARCHES=("${ALL_ARCH[@]}")

mkdir -p "$OUT"

zip_archive() {  # zip_archive <srcdir> <outzip>
    local d="$1" z="$2"
    if command -v zip >/dev/null 2>&1; then
        ( cd "$d" && zip -q -r -y "$z" . )
    elif command -v python3 >/dev/null 2>&1; then
        python3 - "$d" "$z" <<'PY'
import sys, os, zipfile
src, out = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    for root, _, files in os.walk(src):
        for f in files:
            p = os.path.join(root, f)
            z.write(p, os.path.relpath(p, src))
PY
    else
        echo "need 'zip' or 'python3' to create the archive" >&2; exit 1
    fi
}

for arch in "${ARCHES[@]}"; do
    case "$arch" in
        aarch64|arm|x86_64|i686) ;;
        *) echo "skip unknown arch: $arch" >&2; continue ;;
    esac

    if [ "$FETCH" = "1" ]; then
        [ -z "$URL_BASE" ] && { echo "set BOOTSTRAP_URL_BASE for --fetch" >&2; exit 1; }
        url="${URL_BASE%/}/bootstrap-${arch}.zip"
        echo ">> fetching $url"
        tmp="$(mktemp -d)"
        curl -fSL "$url" -o "$tmp/b.zip"
        mkdir -p "$SRC_ROOT/$arch"
        ( cd "$tmp" && unzip -q b.zip -d "$SRC_ROOT/$arch" )
        rm -rf "$tmp"
    fi

    src="$SRC_ROOT/$arch"
    [ -d "$src" ] || { echo "no source for $arch at $src (provide bootstrap/src/$arch or use --fetch)" >&2; exit 1; }

    out="$OUT/$arch.zip"
    echo ">> building $out"
    zip_archive "$src" "$out"
    echo "   done: $(du -h "$out" | cut -f1)"
done

echo "Bootstrap archives ready in $OUT"
