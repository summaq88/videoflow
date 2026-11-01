package com.arabicuniversal.core.data.epg

import com.arabicuniversal.core.domain.model.Program
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import javax.xml.parsers.SAXParserFactory

/**
 * Streaming XMLTV parser (the de-facto EPG format). Memory-friendly for large guides and works on
 * the JVM too, so it is unit-tested without an emulator.
 */
object XmltvParser {

    fun parse(input: InputStream, preferredLanguage: String = "ar"): Map<String, List<Program>> {
        val result = HashMap<String, MutableList<Program>>()

        val handler = object : DefaultHandler() {
            var channelId: String? = null
            var startAt = 0L
            var stopAt = 0L
            var lang = ""
            var description = ""
            val titles = HashMap<String, String>()
            val text = StringBuilder()

            override fun startElement(uri: String?, localName: String?, qName: String, attrs: Attributes) {
                when (qName) {
                    "programme" -> {
                        channelId = attrs.getValue("channel")
                        startAt = parseTime(attrs.getValue("start"))
                        stopAt = parseTime(attrs.getValue("stop"))
                        titles.clear()
                        description = ""
                    }
                    "title", "desc" -> {
                        lang = attrs.getValue("lang").orEmpty()
                        text.setLength(0)
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                text.append(ch, start, length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                when (qName) {
                    "title" -> titles[lang] = text.toString().trim()
                    "desc" -> if (description.isEmpty()) description = text.toString().trim()
                    "programme" -> {
                        val id = channelId ?: return
                        if (stopAt <= startAt) return
                        val title = titles[preferredLanguage] ?: titles["en"] ?: titles.values.firstOrNull().orEmpty()
                        result.getOrPut(id) { mutableListOf() }
                            .add(Program(id, title, startAt, stopAt, description))
                    }
                }
            }
        }

        SAXParserFactory.newInstance().newSAXParser().parse(input, handler)
        return result.mapValues { (_, list) -> list.sortedBy { it.startMillis } }
    }

    /** XMLTV time: "20261101143000 +0400" (offset optional, defaults to UTC). */
    fun parseTime(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        val trimmed = value.trim()
        val normalized = if (trimmed.length <= 14) "${trimmed.padEnd(14, '0')} +0000" else trimmed
        return runCatching {
            SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).parse(normalized)?.time ?: 0L
        }.getOrDefault(0L)
    }
}
