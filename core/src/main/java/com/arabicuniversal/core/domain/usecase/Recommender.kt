package com.arabicuniversal.core.domain.usecase

import com.arabicuniversal.core.domain.model.Category
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.RecentItem

/**
 * On-device, privacy-friendly recommendations: scores channels by the categories, countries and
 * languages the user watches most, weighted by watch count and recency. Swap for a server-side
 * recommender later without touching the UI.
 */
object Recommender {
    private const val DAY = 24 * 60 * 60 * 1000L

    fun recommend(
        channels: List<Channel>,
        recents: List<RecentItem>,
        favorites: Set<String>,
        now: Long = System.currentTimeMillis(),
        limit: Int = 12,
    ): List<Channel> {
        val byId = channels.associateBy { it.id }
        val history = recents.mapNotNull { r ->
            byId[r.channelId]?.let { ch ->
                val ageDays = ((now - r.lastWatchedAt) / DAY).coerceAtLeast(0)
                val recency = 1.0 / (1.0 + ageDays / 7.0)
                ch to r.watchCount * recency
            }
        } + favorites.mapNotNull { id -> byId[id]?.let { it to 2.0 } }

        if (history.isEmpty()) {
            return channels.sortedWith(compareByDescending<Channel> { it.featured }.thenBy { it.name }).take(limit)
        }

        val categoryWeight = mutableMapOf<Category, Double>()
        val countryWeight = mutableMapOf<String, Double>()
        val languageWeight = mutableMapOf<String, Double>()
        history.forEach { (ch, w) ->
            ch.categories.forEach { categoryWeight.merge(it, w, Double::plus) }
            if (ch.country.isNotBlank()) countryWeight.merge(ch.country, w * 0.5, Double::plus)
            if (ch.language.isNotBlank()) languageWeight.merge(ch.language, w * 0.5, Double::plus)
        }
        val recentlyWatched = recents.take(5).map { it.channelId }.toSet()

        return channels
            .filter { it.id !in recentlyWatched && it.id !in favorites }
            .map { ch ->
                val score = ch.categories.sumOf { categoryWeight[it] ?: 0.0 } +
                    (countryWeight[ch.country] ?: 0.0) +
                    (languageWeight[ch.language] ?: 0.0) +
                    (if (ch.featured) 0.25 else 0.0)
                ch to score
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .take(limit)
    }
}
