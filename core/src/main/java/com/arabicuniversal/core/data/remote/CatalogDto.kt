package com.arabicuniversal.core.data.remote

import com.arabicuniversal.core.domain.model.AccessType
import com.arabicuniversal.core.domain.model.Catalog
import com.arabicuniversal.core.domain.model.Category
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.DrmConfig
import com.arabicuniversal.core.domain.model.Provider
import com.arabicuniversal.core.domain.model.SportEvent
import com.arabicuniversal.core.domain.model.StreamType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Locale

@Serializable
data class CatalogDto(
    val version: Int = 1,
    val providers: List<ProviderDto> = emptyList(),
    val channels: List<ChannelDto> = emptyList(),
    val events: List<EventDto> = emptyList(),
)

@Serializable
data class ProviderDto(
    val id: String,
    val name: String,
    val nameAr: String = "",
    val description: String = "",
    val descriptionAr: String = "",
    val webUrl: String,
    val androidPackage: String? = null,
    val tvPackage: String? = null,
    val access: String = "subscription",
)

@Serializable
data class DrmDto(val scheme: String = "widevine", val licenseUrl: String)

@Serializable
data class ChannelDto(
    val id: String,
    val name: String,
    val nameAr: String = "",
    val description: String = "",
    val descriptionAr: String = "",
    val categories: List<String> = emptyList(),
    val country: String = "",
    val language: String = "",
    val provider: String? = null,
    val access: String = "free",
    val type: String = "hls",
    val url: String? = null,
    val externalUrl: String? = null,
    val logo: String? = null,
    val drm: DrmDto? = null,
    val live: Boolean = true,
    val epgId: String? = null,
    val featured: Boolean = false,
    val tags: List<String> = emptyList(),
)

@Serializable
data class EventDto(
    val id: String,
    val title: String,
    val titleAr: String = "",
    val competition: String = "",
    val competitionAr: String = "",
    /** ISO-8601 with offset, e.g. 2026-11-05T20:00:00+03:00 */
    val start: String,
    val channel: String? = null,
    val provider: String? = null,
)

object CatalogParser {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    fun parse(text: String): Catalog = json.decodeFromString(CatalogDto.serializer(), text).toDomain()

    private fun access(value: String) =
        if (value.equals("free", ignoreCase = true)) AccessType.FREE else AccessType.SUBSCRIPTION

    private fun streamType(value: String) = when (value.lowercase(Locale.ROOT)) {
        "hls", "m3u8" -> StreamType.HLS
        "dash", "mpd" -> StreamType.DASH
        "mp4", "progressive" -> StreamType.PROGRESSIVE
        else -> StreamType.EXTERNAL
    }

    internal fun parseIsoMillis(value: String): Long? = runCatching {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(value)?.time
    }.getOrNull()

    private fun CatalogDto.toDomain(): Catalog {
        val providerList = providers.map {
            Provider(
                id = it.id, name = it.name, nameAr = it.nameAr,
                description = it.description, descriptionAr = it.descriptionAr,
                webUrl = it.webUrl, androidPackage = it.androidPackage, tvPackage = it.tvPackage,
                access = access(it.access),
            )
        }
        val channelList = channels.mapNotNull { dto ->
            val type = streamType(dto.type)
            // Drop entries that can neither play in-app nor open externally.
            if (type != StreamType.EXTERNAL && dto.url.isNullOrBlank()) return@mapNotNull null
            if (type == StreamType.EXTERNAL && dto.externalUrl.isNullOrBlank() && dto.provider == null) return@mapNotNull null
            Channel(
                id = dto.id, name = dto.name, nameAr = dto.nameAr,
                description = dto.description, descriptionAr = dto.descriptionAr,
                categories = dto.categories.mapNotNull { c ->
                    runCatching { Category.valueOf(c.uppercase(Locale.ROOT)) }.getOrNull()
                }.toSet(),
                country = dto.country.uppercase(Locale.ROOT),
                language = dto.language.lowercase(Locale.ROOT),
                providerId = dto.provider,
                access = access(dto.access),
                streamType = type,
                streamUrl = dto.url,
                externalUrl = dto.externalUrl,
                logoUrl = dto.logo,
                drm = dto.drm?.let { DrmConfig(it.scheme, it.licenseUrl) },
                isLive = dto.live,
                epgId = dto.epgId,
                featured = dto.featured,
                tags = dto.tags,
            )
        }.distinctBy { it.id }
        val eventList = events.mapNotNull { e ->
            val start = parseIsoMillis(e.start) ?: return@mapNotNull null
            SportEvent(
                id = e.id, title = e.title, titleAr = e.titleAr,
                competition = e.competition, competitionAr = e.competitionAr,
                startMillis = start, channelId = e.channel, providerId = e.provider,
            )
        }.sortedBy { it.startMillis }
        return Catalog(version, channelList, providerList, eventList)
    }
}
