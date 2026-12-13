#!/usr/bin/env bash
set -euo pipefail
umask 077
[[ $# == 2 ]] || { echo 'Usage: sign-suite.sh input.apk output.apk' >&2; exit 2; }
KEY=${SUITE_KEYSTORE:-$HOME/.local/share/i2p-suite/signing/suite.p12}
PIN=${SUITE_CERT_PIN:-$(dirname "$KEY")/certificate.sha256}
SIGNER=${APKSIGNER:-apksigner}
[[ -f "$KEY" && -f "$PIN" ]] || { echo 'Missing suite signing key or fingerprint. Initialize once using Umbra/scripts/init-signing.sh.' >&2; exit 1; }
[[ ! -e "$2" ]] || rm -f -- "$2"
if [[ -z ${SUITE_KEY_PASSWORD:-} ]]; then
  read -r -s -p 'Suite signing password: ' SUITE_KEY_PASSWORD </dev/tty; printf '\n' >/dev/tty
fi
[[ -n "$SUITE_KEY_PASSWORD" ]]
export SUITE_KEY_PASSWORD
T=$(mktemp -d)
trap 'rm -rf "$T"; unset SUITE_KEY_PASSWORD' EXIT
"$SIGNER" sign --ks "$KEY" --ks-key-alias suite --ks-pass env:SUITE_KEY_PASSWORD --key-pass env:SUITE_KEY_PASSWORD --out "$T/signed.apk" "$1"
"$SIGNER" verify --verbose --print-certs "$T/signed.apk" > "$T/verify"
cat "$T/verify"
actual=$(awk '/certificate SHA-256 digest: / {print tolower($NF)}' "$T/verify" | sort -u)
expected=$(tr -d '[:space:]' < "$PIN" | tr '[:upper:]' '[:lower:]')
[[ "$actual" =~ ^[0-9a-f]{64}$ && "$actual" == "$expected" ]] || { echo 'Suite certificate fingerprint mismatch; refusing output.' >&2; exit 1; }
mv "$T/signed.apk" "$2"
