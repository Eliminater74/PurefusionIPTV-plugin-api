package dev.eliminater.purefusioniptv.plugin.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** API 7. The release must declare ON_DEMAND_CATALOG_READ and the owner must consent. */
interface SandboxOnDemandCatalogV1 {
    fun searchOnDemand(request: OnDemandSearchRequest): OnDemandSearchResponse
}

@Serializable
enum class OnDemandKind { MOVIE, SHOW }

@Serializable
data class OnDemandSearchRequest(
    val kind: OnDemandKind,
    val query: String,
    val playlistId: Long? = null,
    val category: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val favoritesOnly: Boolean = false,
    val alphabetical: Boolean = false,
    val continuation: String? = null,
    val pageSize: Int = OnDemandCatalogProtocol.MAX_ROWS,
)

/** Use handle as `onDemandHandle` on a native surface card to request opening Core details. */
@Serializable
data class OnDemandSearchHit(
    val handle: String,
    val title: String,
    val category: String?,
    val playlist: String,
    val genres: List<String> = emptyList(),
    val year: Int? = null,
    val favorite: Boolean = false,
    /** Non-actionable, session-scoped display identity for focus restoration. */
    val focusKey: String = handle,
)

@Serializable
enum class OnDemandSearchStatus {
    OK, DENIED, INVALID_REQUEST, STALE, BUSY, TIMEOUT, UNAVAILABLE,
}

@Serializable
data class OnDemandSearchResponse(
    val status: OnDemandSearchStatus,
    val hits: List<OnDemandSearchHit> = emptyList(),
    val continuation: String? = null,
)

/** Typed, size-limited wire format. Surface v1 and the API 3–6 capability interfaces are unchanged. */
object OnDemandCatalogProtocol {
    const val SCHEMA = "pf.ondemand.v1"
    const val CAPABILITY = "ON_DEMAND_CATALOG_READ"
    const val MAX_ROWS = 40
    const val MAX_QUERY_CHARS = 80
    const val MAX_FILTER_CHARS = 80
    const val MAX_REQUEST_BYTES = 2_048
    const val MAX_RESPONSE_BYTES = 65_536
    const val HANDLE_LENGTH = 32

    @Serializable
    private data class RequestEnvelope(val schema: String, val request: OnDemandSearchRequest)

    @Serializable
    private data class ResponseEnvelope(val schema: String, val response: OnDemandSearchResponse)

    fun validHandle(value: String) = value.length == HANDLE_LENGTH && value.all { it in '0'..'9' || it in 'a'..'f' }

    fun encode(request: OnDemandSearchRequest): ByteArray =
        Json.encodeToString(RequestEnvelope(SCHEMA, request)).encodeToByteArray()

    fun encode(response: OnDemandSearchResponse): ByteArray =
        Json.encodeToString(ResponseEnvelope(SCHEMA, response)).encodeToByteArray()

    fun decodeRequest(bytes: ByteArray): OnDemandSearchRequest? =
        decode<RequestEnvelope>(bytes, MAX_REQUEST_BYTES)?.takeIf { it.schema == SCHEMA }?.request

    fun decodeResponse(bytes: ByteArray): OnDemandSearchResponse? =
        decode<ResponseEnvelope>(bytes, MAX_RESPONSE_BYTES)?.takeIf { it.schema == SCHEMA }?.response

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
