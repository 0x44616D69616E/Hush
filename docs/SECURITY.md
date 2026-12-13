# Security model

Hush uses pinned mutual TLS 1.3 over I2P streaming connections. The TLS identity is separate from the APK signing identity. Verify contact fingerprints using an independent trusted channel. Persistent destinations and reusable contact keys can be linked by contacts; traffic analysis remains possible.

The local vault is encrypted with AES-GCM using Android Keystore and stored in app-private storage. Encryption at rest does not protect an unlocked or compromised endpoint. Message expiration is cooperative and removes content from the active vault; screenshots, independently saved copies, delayed alarms, clock changes and storage remnants limit deletion. See [retention](RETENTION.md).

Shared Umbra routing requires strict VPN protection and protected membership. Raw local SAM sockets remain unauthenticated. Explicit embedded or external SAM routes do not inherit Umbra's guard. No silent provider fallback is intended. Neither mode guarantees anonymity.

No offline mailbox, attachment support or post-quantum ratchet is implemented. Independent security audit, real-device interoperability, vault migration/crash testing and network leak verification remain outstanding. Do not rely on these controls for high-risk communication without appropriate validation.
