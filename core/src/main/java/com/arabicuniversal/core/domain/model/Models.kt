package com.arabicuniversal.core.domain.model

enum class Category { ARABIC, INTERNATIONAL, SPORTS, NEWS, MOVIES, SERIES, KIDS, DOCUMENTARY }

enum class AccessType { FREE, SUBSCRIPTION }

/** EXTERNAL = content is opened in the provider's official app or website, never played in-app. */
enum class StreamType { HLS, DASH, PROGRESSIVE, EXTERNAL }

/** DRM is only for streams you are licensed to distribute (e.g. your own Widevine license server). */
data class DrmConfig(val scheme: String, val licenseUrl: String)

data class Channel(
    val id: String,
    val name: String,
    val nameAr: String = "",
    val description: String = "",
    val descriptionAr: String = "",
    val categories: Set<Category>,
    val country: String = "",
    val language: String = "",
    val providerId: String? = null,
    val access: AccessType = AccessType.FREE,
    val streamType: StreamType,
    val streamUrl: String? = null,
    val externalUrl: String? = null,
    val logoUrl: String? = null,
    val drm: DrmConfig? = null,
    val isLive: Boolean = true,
    val epgId: String? = null,
    val featured: Boolean = false,
    val tags: List<String> = emptyList(),
) {
    val isPlayableInApp: Boolean
        get() = streamType != StreamType.EXTERNAL && !streamUrl.isNullOrBlank()

    val guideKey: String get() = epgId ?: id

    fun title(arabic: Boolean) = if (arabic && nameAr.isNotBlank()) nameAr else name
    fun summary(arabic: Boolean) = if (arabic && descriptionAr.isNotBlank()) descriptionAr else description

    /** Up to two initials, used for generated tiles when no logo is configured. */
    fun monogram(arabic: Boolean): String =
        title(arabic).split(' ', '-', '_').filter { it.isNotBlank() }.take(2)
            .joinToString("") { it.first().uppercase() }
}

data class Provider(
    val id: String,
    val name: String,
    val nameAr: String = "",
    val description: String = "",
    val descriptionAr: String = "",
    val webUrl: String,
    val androidPackage: String? = null,
    val tvPackage: String? = null,
    val access: AccessType = AccessType.SUBSCRIPTION,
) {
    fun title(arabic: Boolean) = if (arabic && nameAr.isNotBlank()) nameAr else name
    fun summary(arabic: Boolean) = if (arabic && descriptionAr.isNotBlank()) descriptionAr else description
}

data class SportEvent(
    val id: String,
    val title: String,
    val titleAr: String = "",
    val competition: String = "",
    val competitionAr: String = "",
    val startMillis: Long,
    val channelId: String? = null,
    val providerId: String? = null,
) {
    fun title(arabic: Boolean) = if (arabic && titleAr.isNotBlank()) titleAr else title
    fun competition(arabic: Boolean) = if (arabic && competitionAr.isNotBlank()) competitionAr else competition
}

data class Program(
    val guideKey: String,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val description: String = "",
) {
    fun isOnAt(now: Long) = now in startMillis until endMillis
    fun progress(now: Long): Float =
        ((now - startMillis).toFloat() / (endMillis - startMillis).coerceAtLeast(1)).coerceIn(0f, 1f)
}

data class Catalog(
    val version: Int = 1,
    val channels: List<Channel> = emptyList(),
    val providers: List<Provider> = emptyList(),
    val events: List<SportEvent> = emptyList(),
) {
    private val channelIndex by lazy { channels.associateBy { it.id } }
    private val providerIndex by lazy { providers.associateBy { it.id } }

    fun channel(id: String?): Channel? = id?.let { channelIndex[it] }
    fun provider(id: String?): Provider? = id?.let { providerIndex[it] }

    companion object {
        val EMPTY = Catalog()
    }
}

data class RecentItem(val channelId: String, val lastWatchedAt: Long, val watchCount: Int)

data class ChannelFilter(
    val query: String = "",
    val category: Category? = null,
    val country: String? = null,
    val language: String? = null,
    val providerId: String? = null,
    val access: AccessType? = null,
) {
    val hasFacets: Boolean
        get() = category != null || country != null || language != null || providerId != null || access != null
}
