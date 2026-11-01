package com.arabicuniversal.core.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arabicuniversal.core.data.epg.EpgRepository
import com.arabicuniversal.core.data.repository.CatalogRepository
import com.arabicuniversal.core.data.repository.LibraryRepository
import com.arabicuniversal.core.domain.model.AccessType
import com.arabicuniversal.core.domain.model.Catalog
import com.arabicuniversal.core.domain.model.Category
import com.arabicuniversal.core.domain.model.Channel
import com.arabicuniversal.core.domain.model.ChannelFilter
import com.arabicuniversal.core.domain.model.Program
import com.arabicuniversal.core.domain.model.Provider
import com.arabicuniversal.core.domain.model.SportEvent
import com.arabicuniversal.core.domain.usecase.Recommender
import com.arabicuniversal.core.domain.usecase.applyFilter
import com.arabicuniversal.core.domain.usecase.search
import com.arabicuniversal.core.reminders.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val CATEGORY_ORDER = listOf(
    Category.ARABIC, Category.SPORTS, Category.NEWS, Category.MOVIES,
    Category.SERIES, Category.KIDS, Category.DOCUMENTARY, Category.INTERNATIONAL,
)

private fun <T> kotlinx.coroutines.flow.Flow<T>.stateInVm(vm: ViewModel, initial: T): StateFlow<T> =
    stateIn(vm.viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

// ---------------------------------------------------------------- Home

data class HomeUiState(
    val loading: Boolean = true,
    val hero: List<Channel> = emptyList(),
    val continueWatching: List<Channel> = emptyList(),
    val recommended: List<Channel> = emptyList(),
    val rows: List<Pair<Category, List<Channel>>> = emptyList(),
    val providers: List<Provider> = emptyList(),
    val upcoming: List<SportEvent> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val catalog: Catalog = Catalog.EMPTY,
)

class HomeViewModel(
    private val catalogRepository: CatalogRepository,
    library: LibraryRepository,
    private val epg: EpgRepository,
) : ViewModel() {

    val state: StateFlow<HomeUiState> = combine(
        catalogRepository.catalog, catalogRepository.status, library.favoriteIds, library.recents,
    ) { catalog, status, favorites, recents ->
        val now = System.currentTimeMillis()
        HomeUiState(
            loading = status.loading && catalog.channels.isEmpty(),
            hero = catalog.channels.filter { it.featured }.ifEmpty { catalog.channels.take(3) },
            continueWatching = recents.mapNotNull { catalog.channel(it.channelId) }.take(15),
            recommended = Recommender.recommend(catalog.channels, recents, favorites, now),
            rows = CATEGORY_ORDER.mapNotNull { cat ->
                catalog.channels.filter { cat in it.categories }.takeIf { it.isNotEmpty() }?.let { cat to it }
            },
            providers = catalog.providers,
            upcoming = catalog.events.filter { it.startMillis > now - 2 * 60 * 60 * 1000L }.take(10),
            favorites = favorites,
            catalog = catalog,
        )
    }.flowOn(Dispatchers.Default).stateInVm(this, HomeUiState())

    init {
        refresh(force = false)
    }

    fun refresh(force: Boolean = true) {
        viewModelScope.launch {
            catalogRepository.refresh(force)
            epg.refresh(catalogRepository.catalog.value.channels)
        }
    }
}

// ---------------------------------------------------------------- Search

data class SearchUiState(
    val filter: ChannelFilter = ChannelFilter(),
    val results: List<Channel> = emptyList(),
    val providers: List<Provider> = emptyList(),
    val events: List<SportEvent> = emptyList(),
    val countries: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    val allProviders: List<Provider> = emptyList(),
)

class SearchViewModel(catalogRepository: CatalogRepository) : ViewModel() {
    private val filter = MutableStateFlow(ChannelFilter())

    val state: StateFlow<SearchUiState> = combine(catalogRepository.catalog, filter) { catalog, f ->
        val idle = f.query.isBlank() && !f.hasFacets
        SearchUiState(
            filter = f,
            results = if (idle) catalog.channels else catalog.channels.applyFilter(f, catalog.providers),
            providers = catalog.providers.search(f.query),
            events = catalog.events.search(f.query),
            countries = catalog.channels.map { it.country }.filter { it.isNotBlank() }.distinct().sorted(),
            languages = catalog.channels.map { it.language }.filter { it.isNotBlank() }.distinct().sorted(),
            allProviders = catalog.providers,
        )
    }.flowOn(Dispatchers.Default).stateInVm(this, SearchUiState())

    fun setQuery(q: String) = filter.update { it.copy(query = q) }
    fun setCategory(c: Category?) = filter.update { it.copy(category = c) }
    fun setCountry(c: String?) = filter.update { it.copy(country = c) }
    fun setLanguage(l: String?) = filter.update { it.copy(language = l) }
    fun setProvider(p: String?) = filter.update { it.copy(providerId = p) }
    fun setAccess(a: AccessType?) = filter.update { it.copy(access = a) }
    fun clear() = filter.update { ChannelFilter() }
}

// ---------------------------------------------------------------- Library

data class LibraryUiState(
    val favorites: List<Channel> = emptyList(),
    val recents: List<Channel> = emptyList(),
)

class LibraryViewModel(
    catalogRepository: CatalogRepository,
    private val library: LibraryRepository,
) : ViewModel() {
    val state: StateFlow<LibraryUiState> = combine(
        catalogRepository.catalog, library.favoriteIds, library.recents,
    ) { catalog, favorites, recents ->
        LibraryUiState(
            favorites = favorites.mapNotNull { catalog.channel(it) },
            recents = recents.mapNotNull { catalog.channel(it.channelId) },
        )
    }.stateInVm(this, LibraryUiState())

    fun toggleFavorite(id: String) = viewModelScope.launch { library.toggleFavorite(id) }
    fun clearHistory() = viewModelScope.launch { library.clearHistory() }
}

// ---------------------------------------------------------------- Sports

data class EventItem(
    val event: SportEvent,
    val channel: Channel?,
    val provider: Provider?,
    val reminderSet: Boolean,
    val isLiveNow: Boolean,
)

data class SportsUiState(val events: List<EventItem> = emptyList(), val sportsChannels: List<Channel> = emptyList())

class SportsViewModel(
    catalogRepository: CatalogRepository,
    private val library: LibraryRepository,
    private val scheduler: ReminderScheduler,
) : ViewModel() {
    val state: StateFlow<SportsUiState> = combine(catalogRepository.catalog, library.reminderIds) { catalog, reminders ->
        val now = System.currentTimeMillis()
        SportsUiState(
            events = catalog.events
                .filter { it.startMillis > now - MATCH_LENGTH }
                .map { e ->
                    val channel = catalog.channel(e.channelId)
                    EventItem(
                        event = e,
                        channel = channel,
                        provider = catalog.provider(e.providerId ?: channel?.providerId),
                        reminderSet = e.id in reminders,
                        isLiveNow = now in e.startMillis until e.startMillis + MATCH_LENGTH,
                    )
                },
            sportsChannels = catalog.channels.filter { Category.SPORTS in it.categories },
        )
    }.stateInVm(this, SportsUiState())

    /** @param title localized notification text */
    fun toggleReminder(item: EventItem, title: String) = viewModelScope.launch {
        if (item.reminderSet) {
            scheduler.cancel(item.event.id)
            library.deleteReminder(item.event.id)
        } else {
            scheduler.schedule(item.event, title)?.let { library.saveReminder(item.event.id, it) }
        }
    }

    private companion object {
        const val MATCH_LENGTH = 2 * 60 * 60 * 1000L
    }
}

// ---------------------------------------------------------------- Guide (EPG)

data class GuideRow(val channel: Channel, val programs: List<Program>)
data class GuideUiState(val rows: List<GuideRow> = emptyList(), val windowStart: Long = 0L)

class GuideViewModel(catalogRepository: CatalogRepository, epg: EpgRepository) : ViewModel() {
    val state: StateFlow<GuideUiState> = combine(catalogRepository.catalog, epg.programs) { catalog, programs ->
        val now = System.currentTimeMillis()
        val windowStart = now - 30 * 60 * 1000L
        val windowEnd = now + 8 * 60 * 60 * 1000L
        GuideUiState(
            rows = catalog.channels.filter { it.isLive }.map { ch ->
                GuideRow(ch, programs[ch.guideKey].orEmpty().filter { it.endMillis > windowStart && it.startMillis < windowEnd })
            },
            windowStart = windowStart,
        )
    }.flowOn(Dispatchers.Default).stateInVm(this, GuideUiState())
}
