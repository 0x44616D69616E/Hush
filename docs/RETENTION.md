# Conversation retention

**Secure by default. Configurable by choice.**

Each contact may have multiple independent conversations. A conversation has a random UUID and a fixed retention policy selected at creation. Existing conversations migrate to Off without discarding existing history. New conversations default to 24 hours on send, local device only. Incoming new conversations with no shared policy likewise default to 24-hour local retention. Off, 1 minute, 5 minutes, 30 minutes, 1 hour, 24 hours, 1 week, or 30 days are supported. Create another conversation to select another policy; existing history is never silently changed.

- On send: the message's persisted creation timestamp starts its timer, even if delivery is not confirmed. The recipient uses the earlier of the authenticated sender timestamp and its local receipt time for a shared send timer. Clock synchronization matters.
- On read: opening a conversation marks its incoming messages read. Incoming messages received while the conversation is open count as read. The receiving client sends authenticated read receipts when requested. These receipts reveal read time to the contact. The sending copy starts its timer when the receipt arrives, using the bounded remote read timestamp. If no receipt is delivered, the outgoing copy has not started its read timer. A read receipt is not proof a human actually read a message.
- Apply to both devices: the first authenticated message carries an immutable shared retention policy scoped to that contact and conversation UUID. Both compatible HUSH clients enforce it for messages in that conversation. A peer cannot change retention on an existing unrelated conversation. Local-only choices do not transmit a TTL policy, but an on-read sender still requests a read receipt.
- Local clear: removes message bodies from the current vault only, not a remote delete command. Contact and conversation identity remain. Expired and cleared messages leave encrypted metadata tombstones to suppress replay; limits are 500 live messages, 10,000 stored message records, 512 conversations, subject to vault byte limit. At capacity, further writes are rejected rather than forgetting tombstones silently.

## Deletion boundaries

The app rewrites its encrypted vault atomically, removing expired message bodies before display/retry and using a foreground check and non-exact Android wakeup alarm for best-effort cleanup. Android may defer alarms, and force-stop, reboot before reopening, or device shutdown can delay physical cleanup; on next access overdue content is purged before rendering. Device time changes can alter wall-clock deadlines. No claim of flash secure erasure, copy deletion, screenshot prevention, backups outside the app, forensic irrecoverability, or enforcement against a modified/uncooperative peer. Receipts are queued locally and retried while direct messaging is connected. There is no offline mailbox. Receipt metadata persists even after content expires.

## Upgrade

Both devices must use Hush 0.3.1 or later for peer termination; wire protocol v3 deliberately rejects older message frames instead of silently dropping retention semantics. Verified contacts, keys, addresses and existing encrypted messages are retained; back up wanted data through your own approved process before upgrading. No new signing key.

## Validation

Independent device-level verification remains outstanding. Review the security model and limitations before relying on these controls.

## Kill Chat

Local removal atomically removes the conversation and associated message/receipt records from the vault and retains a hashed peer/conversation termination marker. A terminated ID cannot create a new conversation through replay. Local contact identity and other conversations are retained. Both-device requests require shared retention, explicit recipient-side termination consent, authentication and a compatible connected peer. Global termination is local only. Hush closes its messaging session; it does not stop Umbra. The vault still uses a single key; this is not per-conversation cryptographic erasure.
