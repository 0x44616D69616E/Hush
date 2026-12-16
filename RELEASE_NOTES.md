# Hush v0.3.2

- Persistent foreground messaging with configurable background connectivity.
- Unified router and messaging connection flow.
- Embedded router startup stages and live connection indicators.
- Bounded reconnection attempts without silent routing fallback.
- Per-conversation Kill Chat and global Kill All Chats.
- Authenticated peer termination with explicit recipient permission.
- Replay-resistant conversation termination records.
- Separate optional network diagnostics.

Android process termination can still interrupt connectivity. Offline delivery, per-chat cryptographic erasure and guaranteed remote deletion are not implemented.
