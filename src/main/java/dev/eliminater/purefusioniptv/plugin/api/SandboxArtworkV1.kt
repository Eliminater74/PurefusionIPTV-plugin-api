package dev.eliminater.purefusioniptv.plugin.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * API 8. Channel artwork from a signed isolated `artwork_provider` release (`pf.artwork.v1`).
 *
 * Implement alongside [SandboxPluginV1]. Only the isolated UID lane calls this interface, and only
 * after the TV owner consented to the release's declared `ARTWORK_PROVIDER` capability.
 *
 * The host owns identity, rendering and image security:
 *
 * * A channel crosses this contract as an opaque host [ArtworkChannel.key] plus display names and
 *   the EPG ID. Stream URLs, playlist URLs, provider credentials and account data never do.
 * * A provider answers with HTTPS image URLs and a [ArtworkPlacement]. The host validates every
 *   URL with its own image policy and loads it through its own bounded, DNS-checked image loader.
 *   A provider URL never replaces the playlist's logo field and is never used as channel identity.
 * * The host decides when to ask. Resolve calls are batched and must answer from memory; a
 *   provider that is still loading answers [ArtworkStatus.UNAVAILABLE] and later calls
 *   [SandboxArtworkHostV1.artworkChanged].
 *
 * Calls are bounded by [ArtworkProtocol.CALL_TIMEOUT_MS] ([ArtworkProtocol.REFRESH_TIMEOUT_MS]
 * for [ArtworkOp.REFRESH]). A missed deadline ends the worker tenancy.
 */
interface SandboxArtworkPluginV1 {
    fun handleArtwork(request: ArtworkRequest): ArtworkResponse
}

/**
 * API 8 host services for an artwork provider. The [SandboxCapabilitiesV1] object passed to
 * [SandboxPluginV1.onSandboxLoad] also implements this interface; calls are refused unless the
 * release declares `ARTWORK_PROVIDER` and the owner consented.
 *
 * Cache files live in a host-owned directory private to this release, are bounded by
 * [ArtworkProtocol.MAX_CACHE_FILES] / [ArtworkProtocol.MAX_CACHE_BYTES], are removed when the
 * plugin is uninstalled, and are never included in backups.
 */
interface SandboxArtworkHostV1 {
    /**
     * Downloads one public HTTPS document into cache file [ArtworkFetchRequest.cacheName]. The host
     * streams to disk, follows at most three validated redirects, rejects private, loopback and
     * link-local destinations, sends no cookies or credentials, and enforces
     * [ArtworkProtocol.MAX_FETCH_BYTES]. The previous file stays intact unless the download
     * completes. Blocking; never call it while answering [SandboxArtworkPluginV1.handleArtwork].
     */
    fun fetchCatalog(request: ArtworkFetchRequest): ArtworkFetchResult

    /** Up to [maxBytes] (at most [ArtworkProtocol.MAX_CHUNK_BYTES]) of committed [name] from [offset]; empty at end, null if absent or refused. */
    fun readCache(name: String, offset: Long, maxBytes: Int): ByteArray?

    /** Appends to the staging copy of [name]. [offset] 0 starts a new staging copy; otherwise it must equal the staged length. */
    fun writeCache(name: String, offset: Long, bytes: ByteArray): Boolean

    /** Atomically replaces committed [name] with its staging copy. */
    fun commitCache(name: String): Boolean

    fun deleteCache(name: String): Boolean

    /** Length of committed [name], or -1 when absent or refused. */
    fun cacheLength(name: String): Long

    /** Resolved artwork may have changed (settings, overrides or a refreshed catalog). Coalesced by the host. */
    fun artworkChanged()
}

data class ArtworkFetchRequest(
    val url: String,
    /** The ETag of the cached copy; the host sends `If-None-Match` and reports [ArtworkFetchStatus.NOT_MODIFIED]. */
    val etag: String? = null,
    val cacheName: String,
)

enum class ArtworkFetchStatus { OK, NOT_MODIFIED, DENIED, BUSY, FAILED, TOO_LARGE, INVALID_REQUEST, QUOTA_EXCEEDED }

data class ArtworkFetchResult(
    val status: ArtworkFetchStatus,
    val httpStatus: Int = 0,
    val etag: String? = null,
    val bytes: Long = 0,
)

@Serializable
enum class ArtworkOp {
    /** Provider status for host settings; no channels. */
    DESCRIBE,

    /** Artwork for up to [ArtworkProtocol.MAX_CHANNELS] channels. Answer from memory. */
    RESOLVE,

    /** Manual-selection candidates for exactly one channel. */
    CHOICES,

    /** Sets ([ArtworkRequest.url]) or clears (null) the owner's manual override for exactly one channel. */
    SELECT,

    /** Imports legacy host settings and overrides. Idempotent by [ArtworkMigration.id]. */
    MIGRATE,

    /** Refreshes catalogs when due, or now when [ArtworkRequest.force]. */
    REFRESH,
}

/** Host-owned channel descriptor. [key] is stable for the same logical playlist and channel on every TV. */
@Serializable
data class ArtworkChannel(
    val key: String,
    val epgId: String? = null,
    val tvgName: String? = null,
    /** Display name first, then other names the playlist uses, at most [ArtworkProtocol.MAX_NAMES]. */
    val names: List<String> = emptyList(),
)

@Serializable
data class ArtworkMigration(
    /** Lowercase hex digest of the migrated content, at most 64 characters. */
    val id: String,
    /** `playlist_first`, `external_first` or `playlist_only`; null keeps the provider's setting. */
    val priority: String? = null,
    val externalEnabled: Boolean? = null,
    /** Channel key to manual override URL. */
    val overrides: Map<String, String> = emptyMap(),
    /** False: entries the provider already holds win (backup restore into a configured provider). */
    val replaceExisting: Boolean = false,
)

@Serializable
data class ArtworkRequest(
    val op: ArtworkOp,
    val channels: List<ArtworkChannel> = emptyList(),
    val url: String? = null,
    val migration: ArtworkMigration? = null,
    val force: Boolean = false,
)

@Serializable
enum class ArtworkPlacement {
    /** The owner's manual choice; drawn before the playlist logo in every mode. */
    OVERRIDE,

    /** Drawn before the playlist logo. */
    PREFERRED,

    /** Drawn only when the playlist has no usable logo, before EPG icons. */
    FALLBACK,
}

@Serializable
data class ArtworkMatch(
    val key: String,
    val url: String,
    val placement: ArtworkPlacement,
    /** Short provider identifier for diagnostics, for example `iptv-org`. */
    val source: String,
)

@Serializable
data class ArtworkChoice(
    val url: String,
    /** Display text, for example "IPTV-org · 512×512". */
    val label: String,
    val source: String,
)

@Serializable
enum class ArtworkStatus { OK, DENIED, INVALID_REQUEST, BUSY, UNAVAILABLE, ERROR }

@Serializable
data class ArtworkResponse(
    val status: ArtworkStatus,
    /** Changes whenever resolved artwork may differ. The host drops cached results from another generation. */
    val generation: Long = 0,
    val matches: List<ArtworkMatch> = emptyList(),
    val choices: List<ArtworkChoice> = emptyList(),
    /** One-line status for host settings (DESCRIBE, REFRESH). */
    val summary: String? = null,
    /** The [ArtworkMigration.id] that is now durably applied (MIGRATE). */
    val migrated: String? = null,
)

/** Typed, size-limited `pf.artwork.v1` wire format. API 3–7 contracts are unchanged. */
object ArtworkProtocol {
    const val SCHEMA = "pf.artwork.v1"
    const val CAPABILITY = "ARTWORK_PROVIDER"
    const val CATEGORY = "artwork_provider"
    const val API_LEVEL = 8

    const val MAX_CHANNELS = 200
    const val MAX_NAMES = 4
    const val MAX_TEXT_CHARS = 160
    const val MAX_KEY_CHARS = 64
    const val MAX_URL_CHARS = 2_048
    const val MAX_SOURCE_CHARS = 40
    const val MAX_SUMMARY_CHARS = 200
    const val MAX_CHOICES = 24
    const val MAX_MIGRATION_OVERRIDES = 400
    const val MAX_REQUEST_BYTES = 1_048_576
    const val MAX_RESPONSE_BYTES = 524_288

    const val CALL_TIMEOUT_MS = 8_000L
    const val REFRESH_TIMEOUT_MS = 240_000L

    const val MAX_CACHE_FILES = 16
    const val MAX_CACHE_FILE_BYTES = 24L * 1024 * 1024
    const val MAX_CACHE_BYTES = 64L * 1024 * 1024
    const val MAX_CHUNK_BYTES = 256 * 1024
    const val MAX_FETCH_BYTES = 24L * 1024 * 1024

    private val KEY = Regex("[a-z0-9][a-z0-9:_-]{2,63}")
    private val CACHE_NAME = Regex("[a-z0-9][a-z0-9_.-]{0,47}")
    private val DIGEST = Regex("[0-9a-f]{16,64}")
    private val PRIORITIES = setOf("playlist_first", "external_first", "playlist_only")

    @Serializable
    private data class RequestEnvelope(val schema: String, val request: ArtworkRequest)

    @Serializable
    private data class ResponseEnvelope(val schema: String, val response: ArtworkResponse)

    fun validKey(value: String): Boolean = KEY.matches(value)

    fun validCacheName(value: String): Boolean = CACHE_NAME.matches(value) && value != "." && !value.contains("..")

    /** Shape check only. The host still applies its full image-URL policy before loading anything. */
    fun plausibleHttpsUrl(value: String): Boolean =
        value.length in 9..MAX_URL_CHARS && value.startsWith("https://") && value.none { it.isWhitespace() || it.isISOControl() }

    fun isValidRequest(request: ArtworkRequest): Boolean {
        if (request.channels.size > MAX_CHANNELS) return false
        if (request.channels.map { it.key }.toSet().size != request.channels.size) return false
        if (!request.channels.all(::validChannel)) return false
        if (request.url != null && !plausibleHttpsUrl(request.url)) return false
        return when (request.op) {
            ArtworkOp.DESCRIBE, ArtworkOp.REFRESH -> request.channels.isEmpty() && request.url == null && request.migration == null
            ArtworkOp.RESOLVE -> request.channels.isNotEmpty() && request.url == null && request.migration == null
            ArtworkOp.CHOICES -> request.channels.size == 1 && request.url == null && request.migration == null
            ArtworkOp.SELECT -> request.channels.size == 1 && request.migration == null
            ArtworkOp.MIGRATE -> request.channels.isEmpty() && request.url == null && request.migration?.let(::validMigration) == true
        }
    }

    /** A response is valid only for the request it answers: matches must name requested channels. */
    fun isValidResponse(request: ArtworkRequest, response: ArtworkResponse): Boolean {
        if (response.summary != null && response.summary.length > MAX_SUMMARY_CHARS) return false
        if (response.choices.size > MAX_CHOICES || response.matches.size > MAX_CHANNELS) return false
        if (response.migrated != null && !DIGEST.matches(response.migrated)) return false
        val keys = request.channels.mapTo(HashSet()) { it.key }
        val seen = HashSet<String>()
        for (match in response.matches) {
            if (match.key !in keys || !seen.add(match.key)) return false
            if (!plausibleHttpsUrl(match.url) || !validText(match.source, MAX_SOURCE_CHARS)) return false
        }
        for (choice in response.choices) {
            if (!plausibleHttpsUrl(choice.url) || !validText(choice.label, MAX_TEXT_CHARS) || !validText(choice.source, MAX_SOURCE_CHARS)) return false
        }
        if (response.status != ArtworkStatus.OK && (response.matches.isNotEmpty() || response.choices.isNotEmpty())) return false
        return when (request.op) {
            ArtworkOp.RESOLVE -> response.choices.isEmpty()
            ArtworkOp.CHOICES -> response.matches.isEmpty()
            else -> response.matches.isEmpty() && response.choices.isEmpty()
        }
    }

    fun encode(request: ArtworkRequest): ByteArray =
        Json.encodeToString(RequestEnvelope(SCHEMA, request)).encodeToByteArray()

    fun encode(response: ArtworkResponse): ByteArray =
        Json.encodeToString(ResponseEnvelope(SCHEMA, response)).encodeToByteArray()

    fun decodeRequest(bytes: ByteArray): ArtworkRequest? =
        decode<RequestEnvelope>(bytes, MAX_REQUEST_BYTES)?.takeIf { it.schema == SCHEMA }?.request?.takeIf(::isValidRequest)

    fun decodeResponse(bytes: ByteArray): ArtworkResponse? =
        decode<ResponseEnvelope>(bytes, MAX_RESPONSE_BYTES)?.takeIf { it.schema == SCHEMA }?.response

    private fun validChannel(channel: ArtworkChannel): Boolean =
        validKey(channel.key) &&
            channel.names.size <= MAX_NAMES &&
            channel.names.all { validText(it, MAX_TEXT_CHARS) } &&
            (channel.epgId == null || validText(channel.epgId, MAX_TEXT_CHARS)) &&
            (channel.tvgName == null || validText(channel.tvgName, MAX_TEXT_CHARS))

    private fun validMigration(migration: ArtworkMigration): Boolean =
        DIGEST.matches(migration.id) &&
            (migration.priority == null || migration.priority in PRIORITIES) &&
            migration.overrides.size <= MAX_MIGRATION_OVERRIDES &&
            migration.overrides.all { (key, url) -> validKey(key) && plausibleHttpsUrl(url) }

    private fun validText(value: String, limit: Int): Boolean =
        value.isNotBlank() && value.length <= limit && value.none { it.isISOControl() }

    private inline fun <reified T> decode(bytes: ByteArray, limit: Int): T? {
        if (bytes.size !in 1..limit) return null
        return try {
            Json.decodeFromString<T>(bytes.decodeToString(throwOnInvalidSequence = true))
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: java.nio.charset.CharacterCodingException) {
            null
        }
    }
}
