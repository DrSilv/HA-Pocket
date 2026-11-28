#!/usr/bin/env bash
# Holt proot (die Termux-Version) und legt es als lib*.so in die App.
# Android darf nur Programme aus dem lib-Ordner der App starten – deshalb die Umbenennung.
set -euo pipefail

REPO="https://packages.termux.dev/apt/termux-main"
OUT="$(cd "$(dirname "$0")/.." && pwd)/app/src/main/jniLibs/arm64-v8a"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

curl -fsSL "$REPO/dists/stable/main/binary-aarch64/Packages" -o "$WORK/Packages"

fetch() {
  local pkg="$1"
  local fn sha
  fn=$(awk -v p="$pkg" '$0=="Package: "p{f=1} f&&/^Filename:/{print $2; exit}' "$WORK/Packages")
  sha=$(awk -v p="$pkg" '$0=="Package: "p{f=1} f&&/^SHA256:/{print $2; exit}' "$WORK/Packages")
  [ -n "$fn" ] || { echo "Paket $pkg nicht gefunden" >&2; exit 1; }
  echo "Lade $fn"
  curl -fsSL "$REPO/$fn" -o "$WORK/$pkg.deb"
  echo "$sha  $WORK/$pkg.deb" | sha256sum -c - >/dev/null
  dpkg-deb -x "$WORK/$pkg.deb" "$WORK/x"
}

fetch proot
fetch libtalloc
fetch libandroid-shmem

U="$WORK/x/data/data/com.termux/files/usr"
mkdir -p "$OUT"
cp "$U/bin/proot" "$OUT/libproot.so"
cp "$U/libexec/proot/loader" "$OUT/libproot-loader.so"
cp "$(ls "$U"/lib/libtalloc.so.2.* | head -1)" "$OUT/libtalloc.so"
cp "$U/lib/libandroid-shmem.so" "$OUT/libandroid-shmem.so"

# Verweise auf Termux-Pfade entfernen
patchelf --replace-needed libtalloc.so.2 libtalloc.so "$OUT/libproot.so"
for f in libproot.so libtalloc.so libandroid-shmem.so; do patchelf --remove-rpath "$OUT/$f"; done
patchelf --set-soname libtalloc.so "$OUT/libtalloc.so"
chmod 755 "$OUT"/*.so
ls -la "$OUT"

# Lizenzhinweise in die App legen: genaue Paketversionen (für GPL/LGPL) und unsere Lizenzdateien
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
LIC="$ROOT/app/src/main/assets/licenses"
mkdir -p "$LIC"
{
  echo "Aus dem Termux-Paketarchiv ($REPO), unverändert übernommen:"
  for pkg in proot libtalloc libandroid-shmem; do
    awk -v p="$pkg" '$0=="Package: "p{f=1} f&&/^Version:/{v=$2} f&&/^Filename:/{print p" "v"  ("$2")"; exit}' "$WORK/Packages"
  done
} > "$LIC/proot-versions.txt"
cp "$ROOT/LICENSE" "$LIC/LICENSE.txt"
cp "$ROOT/NOTICE" "$LIC/NOTICE.txt"
cp "$ROOT/THIRD-PARTY-NOTICES.md" "$LIC/THIRD-PARTY-NOTICES.md"
cp "$ROOT/firmware/LICENSE" "$LIC/firmware-LICENSE.txt"
cat "$LIC/proot-versions.txt"
