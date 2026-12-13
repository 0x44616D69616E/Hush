<div align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="112" alt="Hush icon" />
  <h1>Hush</h1>
  <p><strong>Private messaging over I2P</strong></p>
  <p><em>Secure by default. Configurable by choice.</em></p>
  <p><a href="https://github.com/0x44616D69616E/i2p-android">i2p-android</a> · <a href="https://github.com/0x44616D69616E/Hush/releases">Releases</a> · <a href="RELEASE_NOTES.md">Release notes</a></p>
  <p><a href="#getting-started">Getting started</a> · <a href="#recommended-security-settings-and-controls">Security settings</a> · <a href="#faq">FAQ</a> · <a href="#build-from-source">Build from source</a></p>
  <h2>Download</h2>
  <p><a href="https://github.com/0x44616D69616E/Hush/releases/download/v0.3.0/Hush-v0.3.0.apk"><strong>Download Hush v0.3.0 APK</strong></a></p>
  <p>Android 10+ · v0.3.0 · Independent application</p>
</div>

## Overview

Hush supports verified contacts and direct text messaging over I2P, with pinned mutual TLS 1.3, an encrypted local vault, authenticated delivery and read receipts, and independent conversations. Both peers must have Hush open and connected for direct delivery. Each contact can have multiple conversations with separate retention policies.

## Conversation retention

| Setting | Options |
|---|---|
| Expiration | 1 min, 5 min, 30 min, 1 hr, 24 hr, 1 week, 30 days, Off |
| Start timer | On send or on read |
| Scope | Local device or both compatible devices |
| Default for new conversations | 24 hours, on send, local only |

The retention policy is fixed when a conversation is created. Create a new conversation to use a different policy. Existing conversations migrate to Off. Both-device retention is scoped to the authenticated conversation, not an unrestricted remote-delete command. Expired bodies are removed from the vault; minimal encrypted records remain to prevent replay. Android background scheduling can delay cleanup. On-read expiration on the sending device requires an authenticated read receipt. No guarantee of secure flash erasure, deletion of screenshots or enforcement against modified clients.

## Getting started

1. Install Hush and [Umbra](https://github.com/0x44616D69616E/Umbra) from their official releases.
2. Start Umbra with the Hush or Unified profile, then select Umbra routing in Hush and connect.
3. Exchange contact invitations and verify fingerprints independently before sending messages.
4. Create a conversation and choose its retention settings.

Explicit embedded i2pd and external SAM routes are also supported, with different trust boundaries and without Umbra's VPN guard. No silent provider fallback. Both peers must use compatible v0.3.0 clients; older wire formats are rejected. Offline delivery, attachments and post-quantum ratcheting are not implemented in this release.

See [retention](docs/RETENTION.md), [protocol](docs/PROTOCOL.md) and [security notes](docs/SECURITY.md).

## Recommended security settings and controls

| Control | Recommended | Effect and tradeoff |
|---|---|---|
| Routing provider | Umbra, Hush or Unified profile | Shared strict guard reduces direct-egress risk; embedded and external routes lack Umbra's guard. |
| Contact verification | Compare fingerprints using an independent trusted channel | Protects against accepting the wrong identity; an invitation alone is not independent verification. |
| Expiration | 24 hours on send (default); shorter when appropriate | Less retained content; shorter deadlines may discard undelivered messages. Off preserves history. |
| On send / on read | On send for bounded local retention | On read waits for a read event/receipt; unread or unacknowledged content can remain indefinitely. Read receipts expose read timing. |
| Apply to both devices | Enable when both participants want the same policy | Compatible clients enforce the scoped policy; cannot compel a modified peer to delete copies. |
| Local clear | Use when history is no longer needed | Clears message bodies locally; conversation identity and replay records remain. |
| Screenshots | Allowed in this release | Screen captures and other copies are outside retention enforcement. |

Use separate conversations for different retention needs. Changing a conversation's policy requires creating a new conversation, not modifying an existing policy. Avoid sharing contact invitations or fingerprints with unintended recipients. Keep the device locked and updated.

## FAQ

**Can I have several chats with the same contact?** Yes. Each conversation has its own ID, history and fixed retention policy.

**Can I force another person's phone to delete messages?** Both-device retention is enforced by compatible Hush clients. It cannot erase screenshots, exported copies, backups or content preserved by a modified client.

**When does a read timer begin?** Incoming messages are marked read when the conversation is open. The sender's copy depends on an authenticated read receipt; if it never arrives, the timer may never start. This is not proof of human reading.

**Can I send messages while the recipient is offline?** Direct delivery requires both peers online; there is no distributed mailbox in this release. Pending messages may expire before delivery.

**Is deletion instantaneous and irreversible?** No. Android may defer background cleanup. Overdue content is purged before rendering on next access, but flash storage, clock changes and independent copies limit deletion guarantees.

**Is the encryption post-quantum or a Signal-style ratchet?** No. The current direct protocol uses pinned mutual TLS 1.3. Post-quantum ratcheting is not implemented.

## Security and trust boundaries

The suite uses signature-protected status/control IPC with package, UID, signer and operation checks. This does not authenticate raw loopback SAM or HTTP proxy sockets. A malicious local app may interfere with these sockets. Shared routing pools resources and policies; embedded routing uses a separate router state where supported, without the shared VPN guard. Neither mode guarantees anonymity. Screenshots are enabled by default.

**Validation status:** This release has not undergone an independent security audit. Live network isolation and full device interoperability have not been independently verified. Do not rely on unvalidated protections for high-risk activity. No runtime post-quantum channel is implemented.

## Build from source

See [build documentation](docs/BUILD.md). Use a single persistent suite signing certificate for all four applications. Existing suite installations signed with that certificate can be updated without uninstalling; differently signed legacy installs require a one-time migration. Back up wanted data, and disable old VPN lockdown before uninstalling an old router. Never regenerate an existing key or publish its private material.

Install Termux from a maintained distribution, run `termux-setup-storage` once and grant access. Use an unrestricted connection for dependency downloads (Umbra lockdown may block Termux). The command clones the exact release tag into a new directory, initializes a signing identity only if both key files are absent, and builds a signed APK. Self-built APKs use your own certificate, not the official release certificate; use the same local key for all four apps. A self-built APK cannot update an official APK signed with a different key. **Prerequisite:** a trusted API 35 `android.jar` at `$HOME/android-sdk/platforms/android-35/android.jar` (or set `ANDROID_JAR`). Building Shadowboard first also provisions this SDK using its existing dependency workflow.

```bash
bash -ec '
pkg install -y git openjdk-21 aapt d8 apksigner curl unzip zip coreutils
test -w /sdcard/Download || { echo "Run termux-setup-storage and grant access first."; exit 1; }
W=$(mktemp -d "$HOME/i2p-build.XXXXXXXX")
D="$HOME/.local/share/i2p-suite/signing"
if [ ! -e "$D/suite.p12" ] && [ ! -e "$D/certificate.sha256" ]; then
    git clone --branch v0.2.5 --single-branch --depth 1 https://github.com/0x44616D69616E/Umbra.git "$W/signing"
    printf "%s  %s\n" "aa72f82df6639051f82709ee6a3781075850e74ad1eed5f5770fae6d14842722" "$W/signing/scripts/init-signing.sh" | sha256sum -c -
    bash "$W/signing/scripts/init-signing.sh"
fi
test -s "$D/suite.p12" && test -s "$D/certificate.sha256" || { echo "Incomplete signing identity; recover it before building."; exit 1; }
unset SUITE_KEY_PASSWORD
git clone --branch v0.3.0 --single-branch --depth 1 https://github.com/0x44616D69616E/Hush.git "$W/Hush"
cd "$W/Hush"
bash build-termux.sh
cp "dist/Hush-v0.3.0.apk" /sdcard/Download/
'
```

Expected APK: `/sdcard/Download/Hush-v0.3.0.apk` (also in the checkout’s `dist/`). Verify its signing certificate against the independently trusted suite fingerprint. See [build documentation](docs/BUILD.md) for signing and migration guidance.

## Part of i2p-android

[Umbra](https://github.com/0x44616D69616E/Umbra) · [Veil](https://github.com/0x44616D69616E/Veil) · [Shadowboard](https://github.com/0x44616D69616E/Shadowboard) · [i2p-android](https://github.com/0x44616D69616E/i2p-android)

[Third-party components and notices](THIRD_PARTY.md)
