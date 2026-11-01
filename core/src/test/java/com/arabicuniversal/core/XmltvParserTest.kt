package com.arabicuniversal.core

import com.arabicuniversal.core.data.epg.DemoEpg
import com.arabicuniversal.core.data.epg.XmltvParser
import com.arabicuniversal.core.domain.model.Category
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.StreamType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XmltvParserTest {

    private val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <tv>
          <channel id="aj.qa"><display-name>Al Jazeera</display-name></channel>
          <programme channel="aj.qa" start="20261101200000 +0300" stop="20261101203000 +0300">
            <title lang="en">News Hour</title>
            <title lang="ar">حصاد اليوم</title>
            <desc lang="ar">ملخص الأخبار</desc>
          </programme>
          <programme channel="aj.qa" start="20261101190000 +0300" stop="20261101200000 +0300">
            <title lang="en">Inside Story</title>
          </programme>
        </tv>
    """.trimIndent()

    @Test
    fun parsesAndSortsProgrammesPreferringArabic() {
        val guide = XmltvParser.parse(xml.byteInputStream())
        val list = guide.getValue("aj.qa")
        assertEquals(2, list.size)
        assertEquals("Inside Story", list[0].title) // sorted by start time, falls back to English
        assertEquals("حصاد اليوم", list[1].title)
        assertEquals("ملخص الأخبار", list[1].description)
        assertEquals(30 * 60 * 1000L, list[1].endMillis - list[1].startMillis)
    }

    @Test
    fun timeWithoutOffsetIsUtc() {
        assertEquals(XmltvParser.parseTime("20261101170000 +0000"), XmltvParser.parseTime("20261101170000"))
    }

    @Test
    fun demoGuideCoversNowWithoutGaps() {
        val now = System.currentTimeMillis()
        val ch = Channel(id = "c", name = "C", categories = setOf(Category.NEWS), streamType = StreamType.HLS, streamUrl = "u")
        val list = DemoEpg.generate(listOf(ch), now).getValue("c")
        assertTrue(list.any { it.isOnAt(now) })
        list.zipWithNext().forEach { (a, b) -> assertEquals(a.endMillis, b.startMillis) }
    }
}
