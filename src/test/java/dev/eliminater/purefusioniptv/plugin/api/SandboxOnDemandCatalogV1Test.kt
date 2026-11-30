package dev.eliminater.purefusioniptv.plugin.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SandboxOnDemandCatalogV1Test {
    @Test fun typedQueriesAndResultsRoundTrip() {
        val request = OnDemandSearchRequest(OnDemandKind.SHOW, "Harbor mysteries", playlistId = 2, year = 2025)
        val response = OnDemandSearchResponse(
            OnDemandSearchStatus.OK,
            listOf(OnDemandSearchHit("a".repeat(32), "Harbor Mysteries", null, "Fixture", year = 2025)),
        )
        assertEquals(request, OnDemandCatalogProtocol.decodeRequest(OnDemandCatalogProtocol.encode(request)))
        assertEquals(response, OnDemandCatalogProtocol.decodeResponse(OnDemandCatalogProtocol.encode(response)))
        assertTrue(OnDemandCatalogProtocol.validHandle("a".repeat(32)))
        assertFalse(OnDemandCatalogProtocol.validHandle("A".repeat(32)))
    }

    @Test fun malformedOrOversizedMessagesAreNotDecoded() {
        assertNull(OnDemandCatalogProtocol.decodeRequest(ByteArray(2_049)))
        assertNull(OnDemandCatalogProtocol.decodeResponse(byteArrayOf(0xff.toByte())))
        assertNull(OnDemandCatalogProtocol.decodeRequest("""{"schema":"pf.ondemand.v2","request":{"kind":"MOVIE","query":"A title"}}""".encodeToByteArray()))
        assertNull(OnDemandCatalogProtocol.decodeRequest("""{"schema":"pf.ondemand.v1","request":{"kind":"BAD","query":"A title"}}""".encodeToByteArray()))
        assertNull(OnDemandCatalogProtocol.decodeRequest("""{"schema":"pf.ondemand.v1","request":{"kind":"SHOW","query":"A title","playlistId":[]}}""".encodeToByteArray()))
    }
}
