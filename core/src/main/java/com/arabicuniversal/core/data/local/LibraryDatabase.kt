package com.arabicuniversal.core.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "favorites")
data class FavoriteEntity(@PrimaryKey val channelId: String, val addedAt: Long)

@Entity(tableName = "recents")
data class RecentEntity(@PrimaryKey val channelId: String, val lastWatchedAt: Long, val watchCount: Int)

@Entity(tableName = "reminders")
data class ReminderEntity(@PrimaryKey val eventId: String, val triggerAt: Long)

@Dao
interface LibraryDao {
    @Query("SELECT channelId FROM favorites ORDER BY addedAt DESC")
    fun favoriteIds(): Flow<List<String>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE channelId = :id)")
    suspend fun isFavorite(id: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE channelId = :id")
    suspend fun removeFavorite(id: String)

    @Query("SELECT * FROM recents ORDER BY lastWatchedAt DESC LIMIT 50")
    fun recents(): Flow<List<RecentEntity>>

    @Query("SELECT * FROM recents WHERE channelId = :id")
    suspend fun recent(id: String): RecentEntity?

    @Upsert
    suspend fun upsertRecent(entity: RecentEntity)

    @Query("DELETE FROM recents")
    suspend fun clearRecents()

    @Query("SELECT eventId FROM reminders")
    fun reminderIds(): Flow<List<String>>

    @Query("SELECT * FROM reminders")
    suspend fun allReminders(): List<ReminderEntity>

    @Upsert
    suspend fun upsertReminder(entity: ReminderEntity)

    @Query("DELETE FROM reminders WHERE eventId = :id")
    suspend fun deleteReminder(id: String)
}

@Database(
    entities = [FavoriteEntity::class, RecentEntity::class, ReminderEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun dao(): LibraryDao

    companion object {
        fun build(context: Context): LibraryDatabase =
            Room.databaseBuilder(context, LibraryDatabase::class.java, "library.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
