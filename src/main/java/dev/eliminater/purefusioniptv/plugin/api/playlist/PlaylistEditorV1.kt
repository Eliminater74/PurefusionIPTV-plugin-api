package dev.eliminater.purefusioniptv.plugin.api.playlist

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.*
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken

/** API 5, isolated and session-scoped. A null reply is UNKNOWN; reconcile the original request ID. */
interface SandboxPlaylistEditorV1 {
    fun exchangePlaylistEditor(request: ByteArray): ByteArray?
}

object PlaylistEditorProtocol {
    const val SCHEMA = "pf.playlist.v1"
    const val CAPABILITY = "PLAYLIST_CUSTOMIZATION_EDIT"
    const val API_LEVEL = 5
    const val MAX_REQUEST_BYTES = 64 * 1024
    const val MAX_RESPONSE_BYTES = 512 * 1024
    const val MAX_PAGE = 200
    const val MAX_EDITS = 128
    const val CALL_TIMEOUT_MS = 15_000L
}

@Serializable data class PlaylistEditorRequest(
    val schema: String = PlaylistEditorProtocol.SCHEMA,
    val version: Int = 1,
    val operation: String,
    val requestId: String = "",
    val playlist: String? = null,
    val group: String? = null,
    val cursor: String? = null,
    val limit: Int = 200,
    val hiddenOnly: Boolean = false,
    val search: String = "",
    val revision: String? = null,
    val edits: List<PlaylistEdit> = emptyList(),
)

/** Row hints accelerate lookup; the host MUST independently verify the stable logical target. */
@Serializable data class PlaylistEdit(
    val kind: String,
    val target: String = "",
    val rowHint: Long = 0,
    val expected: String? = null,
    val value: String? = null,
    val hidden: Boolean = false,
    val direction: String? = null,
)

@Serializable data class EditorRecord(
    val key: String,
    val name: String,
    val rowHint: Long = 0,
    val providerName: String? = null,
    val alias: String? = null,
    val group: String? = null,
    val hidden: Boolean = false,
    val favorite: Boolean = false,
    val expected: String? = null,
)

/** Codes: ok, denied, unavailable, busy, invalid, conflict, not_found, ambiguous, replay_mismatch. */
@Serializable data class PlaylistEditorReply(
    val schema: String = PlaylistEditorProtocol.SCHEMA,
    val version: Int = 1,
    val code: String,
    val requestId: String = "",
    val revision: String? = null,
    val rows: List<EditorRecord> = emptyList(),
    val next: String? = null,
    val message: String? = null,
)

/** Strict structural validation is shared; authorization and transactions are always host-owned. */
object PlaylistEditorCodec {
    private val json = Json { encodeDefaults = true; explicitNulls = true; ignoreUnknownKeys = false }
    fun encode(request: PlaylistEditorRequest): ByteArray = json.encodeToString(request).toByteArray(Charsets.UTF_8)
    fun encode(reply: PlaylistEditorReply): ByteArray = json.encodeToString(reply).toByteArray(Charsets.UTF_8)
    fun request(bytes: ByteArray): PlaylistEditorRequest? = try {
        if (bytes.size > PlaylistEditorProtocol.MAX_REQUEST_BYTES) null else {
            val text = bytes.toString(Charsets.UTF_8)
            if (!boundedJson(text)) return null
            // Serialization can coerce numeric strings. Require primitive wire types as well.
            val tree = json.parseToJsonElement(text).jsonObject
            val limit = tree["limit"]
            if (limit is JsonPrimitive && limit.isString) null
            else json.decodeFromString<PlaylistEditorRequest>(text).takeIf { valid(it) && sameTypes(tree,json.parseToJsonElement(json.encodeToString(it))) }
        }
    } catch (_: Exception) { null }
    fun reply(bytes: ByteArray): PlaylistEditorReply? = try {
        if (bytes.size > PlaylistEditorProtocol.MAX_RESPONSE_BYTES) null
        else json.decodeFromString<PlaylistEditorReply>(bytes.toString(Charsets.UTF_8)).takeIf {
            it.schema == PlaylistEditorProtocol.SCHEMA && it.version == 1 && it.rows.size <= 200 &&
                it.rows.all { row -> key(row.key) && row.name.length <= 1024 && (row.alias?.length ?: 0) <= 512 }
        }
    } catch (_: Exception) { null }

    private fun key(value: String?) = value != null && value.isNotBlank() && value.length <= 512 && value.none(Char::isISOControl)
    private fun sameTypes(sent: JsonElement, canonical: JsonElement): Boolean = when {
        sent is JsonObject && canonical is JsonObject -> sent.all { (k,v)->canonical[k]?.let {sameTypes(v,it)}==true }
        sent is JsonArray && canonical is JsonArray -> sent.size==canonical.size && sent.indices.all {sameTypes(sent[it],canonical[it])}
        sent is JsonPrimitive && canonical is JsonPrimitive -> sent.isString==canonical.isString && (sent===JsonNull)==(canonical===JsonNull)
        else -> false
    }
    private fun boundedJson(text: String): Boolean = try {
        JsonReader(text.reader()).use { reader ->
            reader.strictness=Strictness.STRICT
            fun value(depth:Int) {
                require(depth<=12)
                when(reader.peek()) {
                    JsonToken.BEGIN_OBJECT->{reader.beginObject();val keys=HashSet<String>();while(reader.hasNext()){require(keys.add(reader.nextName()));value(depth+1)};reader.endObject()}
                    JsonToken.BEGIN_ARRAY->{reader.beginArray();while(reader.hasNext())value(depth+1);reader.endArray()}
                    JsonToken.STRING,JsonToken.NUMBER->reader.nextString()
                    JsonToken.BOOLEAN->reader.nextBoolean()
                    JsonToken.NULL->reader.nextNull()
                    else->error("Invalid JSON token")
                }
            }
            value(0);reader.peek()==JsonToken.END_DOCUMENT
        }
    }catch(_:Exception){false}
    private fun valid(r: PlaylistEditorRequest): Boolean {
        if (r.schema != PlaylistEditorProtocol.SCHEMA || r.version != 1 || r.limit !in 1..200 ||
            r.search.length > 80 || r.search.any(Char::isISOControl) || (r.cursor?.length ?: 0) > 2048) return false
        if (r.operation !in setOf("playlists", "groups", "channels", "apply", "result")) return false
        if (r.operation != "playlists" && !key(r.playlist)) return false
        if (r.group != null && !key(r.group)) return false
        if (r.operation == "result") return key(r.requestId) && r.edits.isEmpty()
        if (r.operation != "apply") return r.edits.isEmpty()
        if (!key(r.requestId) || !key(r.revision) || r.edits.size !in 1..128) return false
        if (r.edits.map { it.kind.substringBefore('_') + ":" + it.target }.distinct().size != r.edits.size) return false
        val groupKinds = setOf("group_hidden", "group_move", "groups_hidden", "groups_restore_order")
        if (r.edits.any { it.kind in groupKinds } && r.edits.any { it.kind !in groupKinds }) return false
        if (r.edits.any { it.kind.startsWith("groups_") || it.kind=="group_move" } && r.edits.size!=1) return false
        return r.edits.all { e ->
            e.kind in setOf("rename", "hidden", "move", "restore_order", "group_hidden", "group_move", "groups_hidden", "groups_restore_order") &&
                (e.kind.startsWith("groups_") || key(e.target)) && e.rowHint >= 0 &&
                (e.kind != "rename" || e.value == null || e.value.length <= 512 && e.value.none(Char::isISOControl)) &&
                (!e.kind.endsWith("move") || e.direction in setOf("UP", "DOWN", "TOP", "BOTTOM"))
        }
    }
}
