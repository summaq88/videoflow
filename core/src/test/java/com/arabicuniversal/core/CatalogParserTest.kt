package com.arabicuniversal.core

import com.arabicuniversal.core.data.remote.CatalogParser
import com.arabicuniversal.core.domain.model.AccessType
import com.arabicuniversal.core.domain.model.StreamType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CatalogParserTest {

    /** Unit tests run with the module directory as working dir. */
    private val bundled = File("src/main/assets/catalog.json").readText()

    @Test
    fun bundledCatalogIsValid() {
        val catalog = CatalogParser.parse(bundled)
        assertTrue("catalog has channels", catalog.channels.size >= 10)
        assertEquals("ids are unique", catalog.channels.size, catalog.channels.map { it.id }.toSet().size)
        catalog.channels.forEach { ch ->
            assertTrue("${ch.id} has a category", ch.categories.isNotEmpty())
            if (ch.streamType != StreamType.EXTERNAL) assertTrue("${ch.id} has a URL", !ch.streamUrl.isNullOrBlank())
            ch.providerId?.let { assertNotNull("${ch.id} references unknown provider $it", catalog.provider(it)) }
            // Policy: in-app playback only for free streams or ones with a configured licence/DRM.
            if (ch.isPlayableInApp && ch.access == AccessType.SUBSCRIPTION) assertNotNull(ch.drm)
        }
        catalog.events.forEach { e ->
            assertTrue("${e.id} points somewhere", catalog.channel(e.channelId) != null || catalog.provider(e.providerId) != null)
        }
    }

    @Test
    fun invalidEntriesAreDroppedAndUnknownFieldsIgnored() {
        val json = """
            {"futureField": 1,
             "channels": [
               {"id":"ok","name":"OK","categories":["news","nonsense"],"type":"hls","url":"https://x/y.m3u8"},
               {"id":"nourl","name":"Bad","categories":["news"],"type":"dash"},
               {"id":"ok","name":"Duplicate","categories":["news"],"type":"hls","url":"https://x/z.m3u8"}
             ],
             "events": [{"id":"e","title":"T","start":"2026-11-05T21:00:00+02:00"}]}
        """.trimIndent()
        val catalog = CatalogParser.parse(json)
        assertEquals(listOf("ok"), catalog.channels.map { it.id })
        assertEquals("OK", catalog.channels.single().name)
        assertEquals(1, catalog.channels.single().categories.size)
        assertEquals(1_793_905_200_000L, catalog.events.single().startMillis)
    }
}
