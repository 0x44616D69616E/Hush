#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
javac --release 17 -encoding UTF-8 -d "$TMP" app/src/main/java/org/hush/messenger/{profiles,transport,message}/*.java tests/TransportTest.java tests/DirectProtocolTest.java tests/RetentionTest.java tests/TerminationTest.java
java -cp "$TMP" TransportTest
java -cp "$TMP" RetentionTest
java -cp "$TMP" TerminationTest

for who in a b; do
 keytool -genkeypair -alias test -keyalg EC -groupname secp256r1 -dname CN=Test -validity 2 -storetype PKCS12 -keystore "$TMP/$who.p12" -storepass testpassword -keypass testpassword >/dev/null 2>&1
done
java -cp "$TMP" DirectProtocolTest "$TMP/a.p12" "$TMP/b.p12"
