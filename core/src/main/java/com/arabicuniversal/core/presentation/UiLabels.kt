package com.arabicuniversal.core.presentation

import com.arabicuniversal.core.R
import com.arabicuniversal.core.domain.model.Category
import java.util.Locale

/** Shared, toolkit-agnostic UI metadata so mobile (Material3) and TV (tv-material) stay consistent. */
object UiLabels {

    fun category(category: Category): Int = when (category) {
        Category.ARABIC -> R.string.cat_arabic
        Category.INTERNATIONAL -> R.string.cat_international
        Category.SPORTS -> R.string.cat_sports
        Category.NEWS -> R.string.cat_news
        Category.MOVIES -> R.string.cat_movies
        Category.SERIES -> R.string.cat_series
        Category.KIDS -> R.string.cat_kids
        Category.DOCUMENTARY -> R.string.cat_documentary
    }

    /** ARGB gradient (start, end) used for generated channel tiles. */
    fun gradient(categories: Set<Category>): Pair<Long, Long> = when (categories.firstOrNull()) {
        Category.SPORTS -> 0xFF0F5132 to 0xFF1FAA59
        Category.NEWS -> 0xFF5B0E14 to 0xFFC0392B
        Category.MOVIES -> 0xFF2C1A4D to 0xFF7B3FE4
        Category.SERIES -> 0xFF3A1C32 to 0xFFD9467C
        Category.KIDS -> 0xFF7A4A00 to 0xFFF2A922
        Category.DOCUMENTARY -> 0xFF0B3C49 to 0xFF1A9EB5
        Category.INTERNATIONAL -> 0xFF1B2A4A to 0xFF3E6AE1
        Category.ARABIC, null -> 0xFF3B2A0F to 0xFFC8902E
    }

    fun country(code: String, locale: Locale): String =
        if (code.isBlank()) "" else Locale("", code).getDisplayCountry(locale).ifBlank { code }

    fun language(code: String, locale: Locale): String =
        if (code.isBlank()) "" else Locale.forLanguageTag(code).getDisplayLanguage(locale).ifBlank { code }
}
