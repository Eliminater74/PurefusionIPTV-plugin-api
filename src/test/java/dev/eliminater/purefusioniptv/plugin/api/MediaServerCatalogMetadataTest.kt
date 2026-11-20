package dev.eliminater.purefusioniptv.plugin.api

import org.junit.Assert.*
import org.junit.Test

class MediaServerCatalogMetadataTest {
    @Test fun optionalMetadataDoesNotChangeLegacyConstructionAndCopy() {
        val movie = MediaServerMovie("s:m", "Film", null, null, 0, null, null, listOf("Drama"), null, null)
        val type = movie.javaClass
        type.getMethod("setLibraryId", String::class.java).invoke(movie, "s:lib")
        type.getMethod("setLibraryName", String::class.java).invoke(movie, "Movies")
        type.getMethod("setCast", List::class.java).invoke(movie, listOf("Actor"))
        assertEquals("s:lib", type.getMethod("getLibraryId").invoke(movie))
        assertEquals(listOf("Drama"), movie.genres)
        assertEquals("s:m", movie.copy(title = "Renamed").id)
        val show = MediaServerTVShow("s:t", "Show", null, null, null, null, emptyList(), null, 1, 2)
        assertNull(show.javaClass.getMethod("getLibraryId").invoke(show))
        assertEquals(emptyList<String>(), show.javaClass.getMethod("getCast").invoke(show))
        assertEquals(2, show.copy(title = "Renamed").episodeCount)
    }

    @Test fun oldPluginsRemainCompatibleAndCatalogPluginRequiresNewHost() {
        assertEquals(PluginApiCompatibility.COMPATIBLE, PluginApiCompatibilityCheck.evaluate(6, 6, 3))
        listOf(3, 4, 5).forEach { old ->
            assertEquals(PluginApiCompatibility.COMPATIBLE, PluginApiCompatibilityCheck.evaluate(old, 6, 3))
            assertEquals(PluginApiCompatibility.TOO_NEW, PluginApiCompatibilityCheck.evaluate(6, old, 3))
        }
    }
}
