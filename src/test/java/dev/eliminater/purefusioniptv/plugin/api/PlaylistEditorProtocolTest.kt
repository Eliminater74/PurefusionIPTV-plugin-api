package dev.eliminater.purefusioniptv.plugin.api

import dev.eliminater.purefusioniptv.plugin.api.playlist.*
import org.junit.Assert.*
import org.junit.Test

class PlaylistEditorProtocolTest {
    @Test fun duplicateKeysDeepNestingAndStringCoercionAreRefused() {
        assertNull(PlaylistEditorCodec.request("{\"operation\":\"playlists\",\"operation\":\"channels\"}".toByteArray()))
        assertNull(PlaylistEditorCodec.request(("[".repeat(1000)+"0"+"]".repeat(1000)).toByteArray()))
        assertNull(PlaylistEditorCodec.request("{\"operation\":123}".toByteArray()))
    }
    @Test fun requestRoundTripsAndContainsNoPlatformObjects() {
        val request = PlaylistEditorRequest(operation = "channels", playlist = "playlist:opaque", limit = 200)
        assertEquals(request, PlaylistEditorCodec.request(PlaylistEditorCodec.encode(request)))
    }
    @Test fun rejectsUnknownFieldsAndMalformedTypes() {
        assertNull(PlaylistEditorCodec.request("{\"operation\":\"channels\",\"sql\":\"SELECT *\"}".toByteArray()))
        assertNull(PlaylistEditorCodec.request("{\"operation\":\"channels\",\"limit\":\"200\"}".toByteArray()))
    }
    @Test fun refusesOversizedPagesAndBatches() {
        assertNull(PlaylistEditorCodec.request(PlaylistEditorCodec.encode(PlaylistEditorRequest(operation = "channels", playlist = "p", limit = 201))))
        assertNull(PlaylistEditorCodec.request(PlaylistEditorCodec.encode(PlaylistEditorRequest(operation = "apply", playlist = "p", revision = "r", requestId = "id", edits = List(129) { PlaylistEdit("hide", "key$it", rowHint = it.toLong()+1) }))))
    }
    @Test fun mutationRequiresIdentityRevisionAndIdempotencyKey() {
        for (request in listOf(PlaylistEditorRequest(operation = "apply"), PlaylistEditorRequest(operation = "apply", playlist = "p", revision = "r", edits = listOf(PlaylistEdit("hide", "c"))))) {
            assertNull(PlaylistEditorCodec.request(PlaylistEditorCodec.encode(request)))
        }
    }
    @Test fun rejectsInvalidNamesDirectionsAndSchemas() {
        for (edit in listOf(PlaylistEdit("rename", "c", value = "a\nsecret"), PlaylistEdit("move", "c", direction = "sideways"))) {
            assertNull(PlaylistEditorCodec.request(PlaylistEditorCodec.encode(PlaylistEditorRequest(operation = "apply", playlist = "p", revision = "r", requestId = "id", edits = listOf(edit)))))
        }
        assertNull(PlaylistEditorCodec.request(PlaylistEditorCodec.encode(PlaylistEditorRequest(schema = "pf.catalog.v1", operation = "playlists"))))
    }
    @Test fun compatibilityKeepsExistingApiThreeAndFour() {
        assertTrue(PluginApiCompatibilityCheck.evaluate(3).isCompatible)
        assertTrue(PluginApiCompatibilityCheck.evaluate(4).isCompatible)
        assertTrue(PluginApiCompatibilityCheck.evaluate(5).isCompatible)
        assertFalse(PluginApiCompatibilityCheck.evaluate(5, hostCurrent = 4).isCompatible)
    }
}
