#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
umask 077
VERSION=0.3.0
NAME="Hush-v${VERSION}"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}"
ANDROID_JAR="${ANDROID_JAR:-$SDK/platforms/android-35/android.jar}"
[[ -f "$ANDROID_JAR" ]] || { echo "Missing API 35 android.jar. Set ANDROID_JAR to your existing SDK jar." >&2; exit 1; }
for tool in javac java jar aapt2 d8 zip zipalign apksigner sha256sum curl unzip; do command -v "$tool" >/dev/null || { echo "Missing $tool" >&2; exit 1; }; done
if [[ -n "${ANDROID_JAR_SHA256:-}" ]]; then printf '%s  %s\n' "$ANDROID_JAR_SHA256" "$ANDROID_JAR" | sha256sum -c -; fi
# Never download or execute unverified dependencies. Use the locally installed SDK and Termux tools.
bash test.sh
bash prepare-router.sh
mkdir -p build dist
W=$(mktemp -d "$PWD/build/work.XXXXXXXX")
trap 'rm -rf "$W"' EXIT
mkdir -p "$W/gen" "$W/classes" "$W/dex"
{
  java -version 2>&1
  javac -version 2>&1
  aapt2 version
  d8 --version
  apksigner version
  sha256sum "$ANDROID_JAR" | cut -d ' ' -f 1 | sed 's/^/android.jar SHA-256: /'
} > "$W/toolchain.txt"
aapt2 compile --dir app/src/main/res -o "$W/res.zip"
aapt2 link -I "$ANDROID_JAR" --manifest app/src/main/AndroidManifest.xml --java "$W/gen" -A app/src/main/assets -o "$W/unsigned.apk" "$W/res.zip"
find app/src/main/java "$W/gen" -name '*.java' -print > "$W/sources.txt"
javac --release 17 -encoding UTF-8 -classpath "$ANDROID_JAR" -d "$W/classes" @"$W/sources.txt"
jar cf "$W/classes.jar" -C "$W/classes" .
d8 --min-api 29 --lib "$ANDROID_JAR" --output "$W/dex" "$W/classes.jar"
(cd "$W/dex" && zip -q "$W/unsigned.apk" classes*.dex)
mkdir -p "$W/native/lib"
cp -a app/src/main/jniLibs/. "$W/native/lib/"
(cd "$W/native" && zip -qr "$W/unsigned.apk" lib)
zipalign -f 4 "$W/unsigned.apk" "$W/aligned.apk"
# Persistent suite certificate.
bash scripts/sign-suite.sh "$W/aligned.apk" "$W/signed.apk"
apksigner verify --verbose --print-certs "$W/signed.apk"
zipalign -c 4 "$W/signed.apk"
mv "$W/signed.apk" "dist/$NAME.apk"
cp "$W/toolchain.txt" "dist/$NAME-toolchain.txt"
(cd dist && sha256sum "$NAME.apk" > "$NAME.apk.sha256")
printf '\nBuilt and signature-verified: %s\n' "$PWD/dist/$NAME.apk"
