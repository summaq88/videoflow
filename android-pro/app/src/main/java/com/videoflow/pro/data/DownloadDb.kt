package com.videoflow.pro.data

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
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

enum class DlState {
    QUEUED, WAITING_NETWORK, DOWNLOADING, PROCESSING, PAUSED, COMPLETED, FAILED;

    val isActive get() = this == QUEUED || this == WAITING_NETWORK || this == DOWNLOADING || this == PROCESSING
}

@Entity(tableName = "downloads")
data class DownloadItem(
    @PrimaryKey val id: String,
    val url: String,
    val platform: String,
    val title: String,
    val uploader: String? = null,
    val durationSec: Long? = null,
    val thumbnailUrl: String? = null,
    val thumbPath: String? = null,
    val format: String,
    val quality: String,
    val subtitles: Boolean = false,
    val state: DlState = DlState.QUEUED,
    val progress: Float = 0f,
    val speedBps: Long = 0,
    val etaSec: Long = -1,
    val totalBytes: Long = 0,
    val fileSize: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    val fileUri: String? = null,
    val fileName: String? = null,
    val mime: String? = null,
    val location: String? = null,
    val extraUris: String? = null,      // subtitles etc., newline-separated
    val error: String? = null,           // ErrorKind name
    val errorDetail: String? = null,
    val attempt: Int = 0,
    val infoMode: String = "fast",
    val infoPath: String? = null,
    val videoId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val finishedAt: Long = 0,
)

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadItem>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    fun observe(id: String): Flow<DownloadItem?>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun get(id: String): DownloadItem?

    @Query("SELECT * FROM downloads")
    suspend fun all(): List<DownloadItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: DownloadItem)

    @Update
    suspend fun update(item: DownloadItem)

    @Query("UPDATE downloads SET state = :state WHERE id = :id")
    suspend fun setState(id: String, state: DlState)

    @Query("UPDATE downloads SET progress = :p, speedBps = :speed, etaSec = :eta, totalBytes = :total, state = :state WHERE id = :id AND state IN ('DOWNLOADING','PROCESSING','QUEUED','WAITING_NETWORK')")
    suspend fun progress(id: String, p: Float, speed: Long, eta: Long, total: Long, state: DlState)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM downloads WHERE state IN ('COMPLETED','FAILED')")
    suspend fun clearHistory()

    @Query("SELECT * FROM downloads WHERE url = :url AND format = :format AND quality = :quality AND state != 'FAILED' LIMIT 1")
    suspend fun findSame(url: String, format: String, quality: String): DownloadItem?
}

@Database(entities = [DownloadItem::class], version = 1, exportSchema = true)
abstract class AppDb : RoomDatabase() {
    abstract fun downloads(): DownloadDao

    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(context: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "videoflow.db").build().also { inst = it }
        }
    }
}
