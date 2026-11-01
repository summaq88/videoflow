package com.arabicuniversal.core.data.repository

import com.arabicuniversal.core.data.local.FavoriteEntity
import com.arabicuniversal.core.data.local.LibraryDao
import com.arabicuniversal.core.data.local.RecentEntity
import com.arabicuniversal.core.data.local.ReminderEntity
import com.arabicuniversal.core.domain.model.RecentItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface LibraryRepository {
    val favoriteIds: Flow<Set<String>>
    val recents: Flow<List<RecentItem>>
    val reminderIds: Flow<Set<String>>

    /** @return true if the channel is a favorite after the call. */
    suspend fun toggleFavorite(channelId: String): Boolean
    suspend fun markWatched(channelId: String)
    suspend fun clearHistory()
    suspend fun saveReminder(eventId: String, triggerAt: Long)
    suspend fun deleteReminder(eventId: String)
}

class LibraryRepositoryImpl(private val dao: LibraryDao) : LibraryRepository {

    override val favoriteIds: Flow<Set<String>> = dao.favoriteIds().map { it.toCollection(LinkedHashSet()) }

    override val recents: Flow<List<RecentItem>> = dao.recents().map { list ->
        list.map { RecentItem(it.channelId, it.lastWatchedAt, it.watchCount) }
    }

    override val reminderIds: Flow<Set<String>> = dao.reminderIds().map { it.toSet() }

    override suspend fun toggleFavorite(channelId: String): Boolean =
        if (dao.isFavorite(channelId)) {
            dao.removeFavorite(channelId); false
        } else {
            dao.addFavorite(FavoriteEntity(channelId, System.currentTimeMillis())); true
        }

    override suspend fun markWatched(channelId: String) {
        val count = dao.recent(channelId)?.watchCount ?: 0
        dao.upsertRecent(RecentEntity(channelId, System.currentTimeMillis(), count + 1))
    }

    override suspend fun clearHistory() = dao.clearRecents()

    override suspend fun saveReminder(eventId: String, triggerAt: Long) =
        dao.upsertReminder(ReminderEntity(eventId, triggerAt))

    override suspend fun deleteReminder(eventId: String) = dao.deleteReminder(eventId)
}
