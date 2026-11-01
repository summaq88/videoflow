package com.arabicuniversal.core.domain.usecase

import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.ChannelFilter
import com.arabicuniversal.core.domain.model.Provider
import com.arabicuniversal.core.domain.model.SportEvent

/** Arabic-aware text normalisation so "الجزيره", "الجزيرة" and "الْجَزِيرَة" all match. */
object ArabicText {
    private val diacritics = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")

    fun normalize(input: String): String = input
        .lowercase()
        .replace(diacritics, "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ٱ', 'ا')
        .replace('ة', 'ه')
        .replace('ى', 'ي')
        .replace('ؤ', 'و').replace('ئ', 'ي')
        .trim()

    fun matches(query: String, vararg fields: String): Boolean {
        val tokens = normalize(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return true
        val haystack = fields.joinToString(" ") { normalize(it) }
        return tokens.all { haystack.contains(it) }
    }
}

fun Channel.matches(filter: ChannelFilter, providerName: (String) -> String = { "" }): Boolean {
    if (filter.category != null && filter.category !in categories) return false
    if (filter.country != null && !country.equals(filter.country, ignoreCase = true)) return false
    if (filter.language != null && !language.equals(filter.language, ignoreCase = true)) return false
    if (filter.providerId != null && providerId != filter.providerId) return false
    if (filter.access != null && access != filter.access) return false
    return ArabicText.matches(
        filter.query, name, nameAr, description, descriptionAr, tags.joinToString(" "),
        providerId?.let(providerName).orEmpty(),
    )
}

fun List<Channel>.applyFilter(filter: ChannelFilter, providers: List<Provider> = emptyList()): List<Channel> {
    val names = providers.associate { it.id to "${it.name} ${it.nameAr}" }
    return filter { it.matches(filter) { id -> names[id].orEmpty() } }
}

@JvmName("searchProviders")
fun List<Provider>.search(query: String): List<Provider> =
    if (query.isBlank()) emptyList()
    else filter { ArabicText.matches(query, it.name, it.nameAr, it.description, it.descriptionAr) }

@JvmName("searchEvents")
fun List<SportEvent>.search(query: String): List<SportEvent> =
    if (query.isBlank()) emptyList()
    else filter { ArabicText.matches(query, it.title, it.titleAr, it.competition, it.competitionAr) }
