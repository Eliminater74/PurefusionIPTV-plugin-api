package dev.eliminater.purefusioniptv.plugin.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SandboxArtworkV1Test {
    private val key = "a1:" + "0123456789abcdef".repeat(2)
    private val channel = ArtworkChannel(key, epgId = "BBCOne.uk", tvgName = "BBC One", names = listOf("BBC One HD"))

    @Test fun level8PublishesTheArtworkContractWithoutRaisingTheFloor() {
        assertEquals(8, PluginApi.CURRENT)
        assertEquals(3, PluginApi.MIN_SUPPORTED)
        assertEquals(PluginApi.CURRENT, ArtworkProtocol.API_LEVEL)
        assertTrue(PluginApiCompatibilityCheck.evaluate(7).isCompatible)
        assertEquals(PluginApiCompatibility.TOO_NEW, PluginApiCompatibilityCheck.evaluate(8, hostCurrent = 7))
    }

    @Test fun typedRequestsAndResponsesRoundTrip() {
        val resolve = ArtworkRequest(ArtworkOp.RESOLVE, listOf(channel))
        val response = ArtworkResponse(
            ArtworkStatus.OK,
            generation = 4,
            matches = listOf(ArtworkMatch(key, "https://i.imgur.com/abc.png", ArtworkPlacement.FALLBACK, "iptv-org")),
        )
        assertEquals(resolve, ArtworkProtocol.decodeRequest(ArtworkProtocol.encode(resolve)))
        assertEquals(response, ArtworkProtocol.decodeResponse(ArtworkProtocol.encode(response)))
        assertTrue(ArtworkProtocol.isValidResponse(resolve, response))

        val migrate = ArtworkRequest(
            ArtworkOp.MIGRATE,
            migration = ArtworkMigration("ab".repeat(32), "external_first", true, mapOf(key to "https://example.org/a.png")),
        )
        assertEquals(migrate, ArtworkProtocol.decodeRequest(ArtworkProtocol.encode(migrate)))
    }

    @Test fun requestsAreShapedByOperation() {
        assertTrue(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.DESCRIBE)))
        assertTrue(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.REFRESH, force = true)))
        assertFalse(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.RESOLVE)))
        assertFalse(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.CHOICES, listOf(channel, channel.copy(key = "a1:other")))))
        assertTrue(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.SELECT, listOf(channel))))
        assertTrue(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.SELECT, listOf(channel), "https://example.org/x.png")))
        assertFalse(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.SELECT, listOf(channel), "http://example.org/x.png")))
        assertFalse(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.RESOLVE, listOf(channel, channel))))
        assertFalse(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.RESOLVE, List(201) { channel.copy(key = "a1:k$it") })))
        assertFalse(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.RESOLVE, listOf(channel.copy(key = "A1:UPPER")))))
        assertFalse(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.RESOLVE, listOf(channel.copy(names = List(5) { "n$it" })))))
        assertFalse(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.RESOLVE, listOf(channel.copy(tvgName = "x".repeat(161))))))
        assertFalse(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.MIGRATE, migration = ArtworkMigration("zz"))))
        assertFalse(ArtworkProtocol.isValidRequest(ArtworkRequest(ArtworkOp.MIGRATE, migration = ArtworkMigration("ab".repeat(8), "sometimes"))))
    }

    @Test fun responsesCannotNameChannelsTheHostDidNotAskFor() {
        val request = ArtworkRequest(ArtworkOp.RESOLVE, listOf(channel))
        fun ok(match: ArtworkMatch) = ArtworkProtocol.isValidResponse(request, ArtworkResponse(ArtworkStatus.OK, matches = listOf(match)))
        assertFalse(ok(ArtworkMatch("a1:someoneelse", "https://example.org/a.png", ArtworkPlacement.PREFERRED, "x")))
        assertFalse(ok(ArtworkMatch(key, "file:///data/a.png", ArtworkPlacement.PREFERRED, "x")))
        assertFalse(ok(ArtworkMatch(key, "https://example.org/a b.png", ArtworkPlacement.PREFERRED, "x")))
        assertFalse(ArtworkProtocol.isValidResponse(request, ArtworkResponse(ArtworkStatus.UNAVAILABLE, matches = listOf(ArtworkMatch(key, "https://e.org/a.png", ArtworkPlacement.OVERRIDE, "x")))))
        assertFalse(ArtworkProtocol.isValidResponse(request, ArtworkResponse(ArtworkStatus.OK, choices = listOf(ArtworkChoice("https://e.org/a.png", "A", "x")))))
        assertTrue(ArtworkProtocol.isValidResponse(ArtworkRequest(ArtworkOp.CHOICES, listOf(channel)), ArtworkResponse(ArtworkStatus.OK, choices = listOf(ArtworkChoice("https://e.org/a.png", "A", "x")))))
    }

    @Test fun malformedOrOversizedMessagesAreNotDecoded() {
        assertNull(ArtworkProtocol.decodeRequest(ByteArray(ArtworkProtocol.MAX_REQUEST_BYTES + 1)))
        assertNull(ArtworkProtocol.decodeResponse(byteArrayOf(0xff.toByte())))
        assertNull(ArtworkProtocol.decodeRequest("""{"schema":"pf.artwork.v2","request":{"op":"DESCRIBE"}}""".encodeToByteArray()))
        assertNull(ArtworkProtocol.decodeRequest("""{"schema":"pf.artwork.v1","request":{"op":"DELETE_ALL"}}""".encodeToByteArray()))
        assertNull(ArtworkProtocol.decodeRequest("""{"schema":"pf.artwork.v1","request":{"op":"RESOLVE"}}""".encodeToByteArray()))
    }

    @Test fun cacheNamesCannotEscapeTheReleaseDirectory() {
        assertTrue(ArtworkProtocol.validCacheName("iptv-org.channels.json"))
        assertFalse(ArtworkProtocol.validCacheName("../index"))
        assertFalse(ArtworkProtocol.validCacheName("a/b"))
        assertFalse(ArtworkProtocol.validCacheName(".hidden"))
        assertFalse(ArtworkProtocol.validCacheName("a..b"))
        assertFalse(ArtworkProtocol.validCacheName("x".repeat(49)))
    }
}
