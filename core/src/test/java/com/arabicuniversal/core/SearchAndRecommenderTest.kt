package com.arabicuniversal.core

import com.arabicuniversal.core.domain.model.AccessType
import com.arabicuniversal.core.domain.model.Category
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.ChannelFilter
import com.arabicuniversal.core.domain.model.RecentItem
import com.arabicuniversal.core.domain.model.StreamType
import com.arabicuniversal.core.domain.usecase.ArabicText
import com.arabicuniversal.core.domain.usecase.Recommender
import com.arabicuniversal.core.domain.usecase.applyFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchAndRecommenderTest {

    private fun ch(id: String, ar: String, vararg cats: Category, country: String = "AE", lang: String = "ar", access: AccessType = AccessType.FREE) =
        Channel(id = id, name = id, nameAr = ar, categories = cats.toSet(), country = country, language = lang,
            access = access, streamType = StreamType.HLS, streamUrl = "https://x/$id.m3u8")

    private val channels = listOf(
        ch("jazeera", "الجزيرة", Category.NEWS, country = "QA"),
        ch("sports1", "الرياضية", Category.SPORTS, access = AccessType.SUBSCRIPTION),
        ch("kids", "سبيستون", Category.KIDS),
        ch("docs", "وثائقية", Category.DOCUMENTARY, lang = "en", country = "GB"),
        ch("news2", "أخبار", Category.NEWS),
    )

    @Test
    fun arabicNormalisationMatchesSpellingVariants() {
        assertTrue(ArabicText.matches("الجزيره", "الجزيرة"))
        assertTrue(ArabicText.matches("الْجَزِيرَة", "الجزيرة"))
        assertTrue(ArabicText.matches("اخبار", "أخبار"))
        assertFalse(ArabicText.matches("رياضة", "الجزيرة"))
    }

    @Test
    fun facetsCombineWithQuery() {
        assertEquals(listOf("jazeera", "news2"), channels.applyFilter(ChannelFilter(category = Category.NEWS)).map { it.id })
        assertEquals(listOf("jazeera"), channels.applyFilter(ChannelFilter(category = Category.NEWS, country = "qa")).map { it.id })
        assertEquals(listOf("sports1"), channels.applyFilter(ChannelFilter(access = AccessType.SUBSCRIPTION)).map { it.id })
        assertEquals(listOf("docs"), channels.applyFilter(ChannelFilter(language = "en")).map { it.id })
        assertEquals(listOf("jazeera"), channels.applyFilter(ChannelFilter(query = "جزيره")).map { it.id })
    }

    @Test
    fun recommendsSimilarCategoriesAndSkipsJustWatched() {
        val now = 1_800_000_000_000L
        val recs = Recommender.recommend(channels, listOf(RecentItem("jazeera", now, 5)), emptySet(), now)
        assertEquals("news2", recs.first().id)
        assertFalse(recs.any { it.id == "jazeera" })
    }

    @Test
    fun coldStartFallsBackToCatalogOrder() {
        assertEquals(channels.size, Recommender.recommend(channels, emptyList(), emptySet()).size)
    }
}
