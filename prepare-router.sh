#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
VERSION=3.0.0
SHA=38b7ab84347153bd048134d6d2a13a7582a70b0c90d2e63261608223e752b9d6
CACHE="${HUSH_CACHE:-$HOME/.cache/hush-build}"
mkdir -p "$CACHE"
ZIP="$CACHE/i2pd_${VERSION}_android_binary.zip"
verify(){ printf '%s  %s\n' "$SHA" "$1" | sha256sum -c --status; }
if ! verify "$ZIP" 2>/dev/null; then
  curl -fL --retry 3 --connect-timeout 30 "https://github.com/PurpleI2P/i2pd-android/releases/download/$VERSION/i2pd_${VERSION}_android_binary.zip" -o "$ZIP.tmp"
  verify "$ZIP.tmp" || { echo 'Router archive SHA-256 mismatch; refusing to package.' >&2; exit 1; }
  mv "$ZIP.tmp" "$ZIP"
fi
unzip -tq "$ZIP"
S=app/src/main
mkdir -p "$S/jniLibs" "$S/assets"
for pair in arm64-v8a:aarch64 armeabi-v7a:armv7l x86:x86 x86_64:x86_64; do
  abi=${pair%:*}; arch=${pair#*:}
  mkdir -p "$S/jniLibs/$abi"
  out="$S/jniLibs/$abi/librouter_i2pd.so"
  unzip -p "$ZIP" "i2pd-$arch" > "$out.tmp"
  test -s "$out.tmp"
  test "$(od -An -tx1 -N4 "$out.tmp" | tr -d ' \n')" = 7f454c46
  mv "$out.tmp" "$out"
done
unzip -oq "$ZIP" 'certificates/*' -d "$S/assets"
test -n "$(find "$S/assets/certificates" -type f -print -quit)"
test -n "$(find "$S/assets/certificates/reseed" -type f -print -quit)"
cp THIRD_PARTY.md "$S/assets/THIRD_PARTY.md"
for repo in i2pd i2pd-android; do
  curl -fL --retry 3 --connect-timeout 30 "https://raw.githubusercontent.com/PurpleI2P/$repo/$VERSION/LICENSE" -o "$S/assets/LICENSE-$repo.txt"
done
printf '[+] i2pd %s binaries and reseed certificates prepared.\n' "$VERSION"
