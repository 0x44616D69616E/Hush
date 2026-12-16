# Direct messaging protocol (v3)

Hush uses I2P SAM streaming and platform TLS 1.3, not a custom cipher. Contacts exchange an I2P public destination and SHA-256 fingerprint of their TLS public key. Verify that fingerprint independently. Each connection requires a valid peer certificate matching the saved pin; incoming streams must also match a saved SAM route. No CA fallback or older TLS version is accepted.

The application frame contains a message UUID, conversation UUID, timestamp, retention settings, read-receipt flags and UTF-8 text (up to 8192 bytes). Read-receipt frames carry no text. The receiver acknowledges the message ID after storing the record. Delivery confirmation is distinct from read confirmation. Duplicate IDs and expiration records are handled by the encrypted vault. Older messaging frames are rejected rather than dropping retention semantics.

Direct sessions require connected foreground clients. There is no mailbox, attachment transfer or post-quantum ratchet. TLS protects message contents against a router that does not possess the endpoint keys; it does not hide all traffic metadata or authenticate the local SAM listener. See [retention](RETENTION.md) and [security](SECURITY.md).

## Conversation termination

Frame type 3 carries a unique request ID and conversation UUID, no text, and an empty retention policy. It is accepted only after pinned mutual TLS authentication and for an existing shared-retention conversation with explicit local peer-termination consent (or an already terminated ID for idempotent acknowledgement). Older clients reject this frame. Acknowledgement indicates the compatible peer committed removal, not forensic erasure.
