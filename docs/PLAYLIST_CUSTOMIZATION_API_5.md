# Playlist Customization — SDK 1.2.0 / API 5

`SandboxPlaylistEditorV1.exchangePlaylistEditor(ByteArray): ByteArray?` is an optional extension
of the isolated capability facade. Cast the facade supplied by `onSandboxLoad`; fail closed if
absent. Declare signed `PLAYLIST_CUSTOMIZATION_EDIT` and `UI_HOME_EXTENSION`. Neither API 3/4,
read-only EPG catalog, DVR, scoped storage nor network permission grants editing authority.
Use `compileOnly` SDK classes in executable DEX; do not bundle or reflect into host classes.

Public DTOs and strict codec live in `api.playlist.PlaylistEditorV1.kt`. Schema `pf.playlist.v1`,
version 1. Requests <=64 KiB, replies <=512 KiB, pages <=200 rows, atomic batches <=128 edits,
15-second host timeout. An active surface may make at most 32 editor exchanges, one at a time.
Unknown fields, duplicate keys, invalid primitive types/depth, control characters, unsupported
operations and mixed channel/category batches are rejected.

Read operations: `playlists`, `groups`, `channels`. Rows expose logical keys, display/provider
names, alias, visibility, favorite presentation, checked row hints and target fingerprints.
No provider credentials, source URLs or SQL handles are exposed. Channel reads support bounded
search, group and hidden-only filters. Page cursors bind to the current revision.

Write operation `apply` includes a unique requestId, logical playlist, expected revision and edits:
`rename` (null resets), `hidden`, `move` (UP/DOWN/TOP/BOTTOM), `restore_order`, `group_hidden`,
`group_move`, `groups_hidden`, `groups_restore_order`. Channel edits include logical target and
rowHint; host verifies both. Global channel-order reset uses a current row as an authenticated
scope anchor. Moves/order resets and playlist-wide group operations are single-edit batches.
`result` queries an existing operation receipt under the same authorized namespace.

The host independently checks installed signed identity/version, current account/runtime,
isolated calling UID, entitlement, capability, explicit user consent and target scope. It checks
authority again inside the atomic canonical transaction. Plugins get no unrestricted database
access. Ordering overlays preserve provider data and use the host's backup/sync owners.

Codes: ok, denied, unavailable, busy, invalid, conflict, not_found, ambiguous, replay_mismatch.
A null reply is UNKNOWN: a commit may have happened. Never generate a new mutation ID to retry.
Persist pending bytes before sending (request plugin-scoped storage if needed), then replay the
exact request. Host durable receipts retain 256 operations per identity namespace; matching
ID/digest returns the original outcome, a changed digest is refused. After eviction a stale
revision prevents reapplication. Cancellation before commit rolls back; cancellation/lost reply
after commit needs reconciliation. The local client/Web adapter may label missing replies unknown.

Existing API 3/4 contracts and provider-role enum values are unchanged. This source version is
not an assertion that SDK binaries or an API 5 Core build have been publicly released.
