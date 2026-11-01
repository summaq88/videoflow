package com.arabicuniversal.core.data.epg

import android.util.Log
import com.arabicuniversal.core.domain.model.Category
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.Program
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.zip.GZIPInputStream

interface EpgRepository {
    /** guideKey -> programs sorted by start time */
    val programs: StateFlow<Map<String, List<Program>>>
    suspend fun refresh(channels: List<Channel>)
    fun nowNext(guideKey: String, now: Long = System.currentTimeMillis()): Pair<Program?, Program?>
}

class EpgRepositoryImpl(
    private val http: OkHttpClient,
    private val xmltvUrl: String,
) : EpgRepository {

    private val _programs = MutableStateFlow<Map<String, List<Program>>>(emptyMap())
    override val programs: StateFlow<Map<String, List<Program>>> = _programs.asStateFlow()

    override suspend fun refresh(channels: List<Channel>) = withContext(Dispatchers.IO) {
        val remote = if (xmltvUrl.isNotBlank()) {
            runCatching {
                http.newCall(Request.Builder().url(xmltvUrl).build()).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    val stream = resp.body?.byteStream() ?: throw IOException("Empty EPG")
                    val input = if (xmltvUrl.endsWith(".gz")) GZIPInputStream(stream) else stream
                    XmltvParser.parse(input)
                }
            }.onFailure { Log.w("EpgRepository", "XMLTV load failed, using demo guide", it) }.getOrNull()
        } else null
        // Remote guide wins; demo guide fills any channel the remote feed doesn't cover.
        val demo = DemoEpg.generate(channels.filter { it.isLive })
        _programs.value = demo + (remote ?: emptyMap())
    }

    override fun nowNext(guideKey: String, now: Long): Pair<Program?, Program?> {
        val list = _programs.value[guideKey] ?: return null to null
        val index = list.indexOfFirst { it.isOnAt(now) }
        if (index == -1) return null to list.firstOrNull { it.startMillis > now }
        return list[index] to list.getOrNull(index + 1)
    }
}

/** Deterministic placeholder schedule so the guide UI works before a real XMLTV feed is configured. */
object DemoEpg {
    private const val HOUR = 60 * 60 * 1000L

    private val titles = mapOf(
        Category.NEWS to listOf("News Bulletin" to "نشرة الأخبار", "Business Today" to "اقتصاد اليوم", "World Report" to "تقرير العالم", "Debate" to "حوار مفتوح"),
        Category.SPORTS to listOf("Match Day Live" to "يوم المباراة", "Goals Review" to "ملخص الأهداف", "Sports Talk" to "حديث الرياضة", "Classic Matches" to "مباريات خالدة"),
        Category.KIDS to listOf("Cartoon Time" to "وقت الرسوم", "Learn & Play" to "تعلم والعب", "Story Hour" to "ساعة الحكايات"),
        Category.DOCUMENTARY to listOf("Planet Wild" to "الكوكب البري", "Ancient Cities" to "مدن قديمة", "Science Now" to "العلم الآن"),
        Category.MOVIES to listOf("Feature Film" to "فيلم السهرة", "Cinema Classics" to "كلاسيكيات السينما"),
    )
    private val fallback = listOf("Prime Time" to "السهرة", "Morning Show" to "برنامج الصباح", "Weekly Magazine" to "المجلة الأسبوعية")

    fun generate(channels: List<Channel>, now: Long = System.currentTimeMillis()): Map<String, List<Program>> {
        val start = now - (now % HOUR) - 2 * HOUR
        return channels.associate { channel ->
            val pool = channel.categories.firstNotNullOfOrNull { titles[it] } ?: fallback
            val seed = channel.id.hashCode().let { if (it < 0) -it else it }
            var cursor = start
            val list = mutableListOf<Program>()
            var i = 0
            while (cursor < start + 26 * HOUR) {
                val length = if ((seed + i) % 3 == 0) HOUR / 2 else HOUR
                val (en, ar) = pool[(seed + i) % pool.size]
                list += Program(channel.guideKey, "$en · $ar", cursor, cursor + length)
                cursor += length
                i++
            }
            channel.guideKey to list
        }
    }
}
