# Channel artwork providers (API 8, `pf.artwork.v1`)

API 8 lets a signed isolated plugin provide **channel logos**. PureFusionIPTV keeps channel
identity, rendering and image security. The provider decides which public image belongs to which
channel, keeps the owner's manual choices, and maintains its catalogs.

> **Admission in this release.** The host admits exactly one artwork provider: the first-party
> PureFusion Logo Manager (`dev.eliminater.purefusioniptv.logomanager`), signed with the
> first-party key. It must declare exactly `ARTWORK_PROVIDER`, `PLUGIN_SCOPED_STORAGE` and
> `UI_HOME_EXTENSION`, in the `artwork_provider` category, at API 8 with `minSdk` 26 or higher.
> The contract is published so the boundary can be reviewed. Third-party artwork providers are
> not admitted yet.

## Package requirements

| Field | Value |
| --- | --- |
| `apiLevel` (manifest and entry point) | 8 |
| `category` | `artwork_provider` |
| `capabilities` | `ARTWORK_PROVIDER`, `PLUGIN_SCOPED_STORAGE`, `UI_HOME_EXTENSION` (exactly) |
| Execution | isolated `executable_bundle`, one `plugin` entry point |
| Android | `minSdk` 26 or higher |

An API 7 host (for example 3.0.3 / Build 94) refuses API 8 packages. The Marketplace receives
the host's API level with each catalog request and does not list API 8 releases for those hosts.

## Entry point

Implement `SandboxPluginV1` and `SandboxArtworkPluginV1`. The `SandboxCapabilitiesV1` object
passed to `onSandboxLoad` also implements `SandboxArtworkHostV1`. Its calls are refused unless the
release declares `ARTWORK_PROVIDER` and the owner consented.

```kotlin
class MyArtworkPlugin : SandboxPluginV1, SandboxArtworkPluginV1 {
    override fun onSandboxLoad(capabilities: SandboxCapabilitiesV1) {
        val host = capabilities as? SandboxArtworkHostV1 // null on an older host
    }

    override fun handleArtwork(request: ArtworkRequest): ArtworkResponse = when (request.op) {
        ArtworkOp.RESOLVE -> ArtworkResponse(ArtworkStatus.OK, generation, matches = lookUp(request.channels))
        else -> ArtworkResponse(ArtworkStatus.UNAVAILABLE, generation)
    }
}
```

## Operations

| Op | Host sends | Provider answers |
| --- | --- | --- |
| `DESCRIBE` | nothing | `summary`: one line for the host's settings screen |
| `RESOLVE` | up to 200 channels | `matches`: at most one per key. **Answer from memory.** |
| `CHOICES` | exactly one channel | up to 24 `choices` for the manual picker |
| `SELECT` | one channel, `url` or null | stores or clears the owner's manual logo |
| `MIGRATE` | an `ArtworkMigration` | `migrated` = the ID once durably applied |
| `REFRESH` | `force` | starts a refresh when due, or now when forced; returns quickly |

A channel is an opaque `key`, its display `names` (display name first, at most 4), `tvgName` and
`epgId`. Stream URLs, playlist URLs, the playlist's own logo, credentials and account data never
cross the contract.

The key is stable for the same logical playlist and channel on every TV, so manual logos survive
backup restore and LAN Sync. Treat it as an opaque string.

`generation` must change whenever resolved artwork may differ. When the provider's state changes
(a catalog finished loading, the owner edited settings), call `host.artworkChanged()`. The host
coalesces these calls and asks again.

### Placement

| `ArtworkPlacement` | Drawn |
| --- | --- |
| `OVERRIDE` | The owner's manual choice. It comes before the playlist logo in every mode. |
| `PREFERRED` | Before the playlist logo. |
| `FALLBACK` | Only when the playlist has no usable logo, before EPG icons. |

The host never writes provider artwork into the channel's own logo field. It never uses that
artwork for identity, deduplication or merging. If no provider is installed, enabled and
consented, Core shows playlist logos, then EPG icons, then its placeholder.

## Host services

- `fetchCatalog(ArtworkFetchRequest(url, etag, cacheName))` downloads one public HTTPS document
  into a cache file. It is blocking: call it from your own background thread, never while answering
  `handleArtwork`. The host:
  - follows at most 3 redirects, validating each one
  - rejects destinations whose DNS answers are private, loopback or link-local
  - rejects IP-literal hosts and queries
  - sends no cookies or credentials
  - streams to disk within 24 MiB
  - keeps the previous file unless the download completes
  - sends `If-None-Match` when you pass an ETag and returns `NOT_MODIFIED`

  Only one fetch runs at a time, at most one start per second. The blocking call waits for its
  turn (a `304` answers well inside that second), so fetch your documents one after another;
  `BUSY` comes back only if no turn came within the call's 240-second budget.
- `readCache` / `writeCache` / `commitCache` / `deleteCache` / `cacheLength` work on files private
  to the release. File names match `[a-z0-9][a-z0-9_.-]{0,47}`. Chunks are at most 256 KiB. The
  cache holds at most 16 files, 24 MiB per file and 64 MiB in total. It is removed on uninstall and
  never backed up. Writes go to a staging copy, which `commitCache` replaces atomically.
- Settings and the owner's manual choices belong in `PLUGIN_SCOPED_STORAGE`, which travels with
  PureFusionIPTV backups.

## Limits

| Limit | Value |
| --- | --- |
| Call timeout | 8 s (`REFRESH`: 240 s). A missed deadline ends the worker tenancy. |
| Request / response | 1 MiB / 512 KiB after decoding |
| Channels per request | 200 |
| Names per channel / text length | 4 / 160 characters |
| Choices | 24 |
| Migration overrides | 400 per call |
| URLs | HTTPS, at most 2,048 characters. The host re-checks every image URL with its own policy: public host, PNG/JPEG/WebP/GIF, size and dimension bounds. |

## Legacy hand-over (`MIGRATE`)

When a provider first becomes active, the host sends its pre-plugin channel-logo settings and
manual overrides. It also sends them again after a restore brings back older settings. The `id`
is a digest of that content.

- Apply the migration idempotently by `id`.
- Return `migrated = id` only after everything you accepted is stored.
- With `replaceExisting = false`, entries you already hold win.

The host keeps its legacy copy until it receives the matching acknowledgement.
