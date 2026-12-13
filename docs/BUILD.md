# Build Hush v0.3.0

Use the single-paste Termux command in the [README](../README.md#build-from-source) to clone the release tag and build the corresponding source. Toolchain: AAPT2, Java 17 source compatibility (OpenJDK 21), D8, zipalign, apksigner and API 35 android.jar. Supply a trusted API 35 `android.jar` through `ANDROID_JAR` or the SDK directory. The build prepares i2pd and writes the APK to `dist/`.

For an already configured checkout:

```bash
bash build-termux.sh
```

## Signing

The shared applications require a matching signing identity. The README initializes a persistent local PKCS#12 certificate using the checksum-verified [Umbra signing initializer](https://github.com/0x44616D69616E/Umbra/blob/v0.2.5/scripts/init-signing.sh) only when both signing files are absent. The signing script expects `~/.local/share/i2p-suite/signing/suite.p12` and `certificate.sha256` (or the explicit `SUITE_KEYSTORE` and `SUITE_CERT_PIN` overrides). Back up the key and password offline; do not publish them. If either file is missing, recover the existing identity instead of generating a replacement.

Check the APK using `apksigner verify --verbose --print-certs APK_FILE` and compare its signing certificate SHA-256 digest with your independently trusted fingerprint. Self-built APKs cannot update official APKs signed with a different certificate. Back up wanted data and disable Android VPN lockdown before uninstalling a differently signed router. Do not confuse a valid signature with a security audit.
