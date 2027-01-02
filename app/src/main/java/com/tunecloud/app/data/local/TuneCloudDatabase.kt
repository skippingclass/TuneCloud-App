package com.tunecloud.app.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "recent_searches")
data class RecentSearchEntity(
    @PrimaryKey val key: String,
    val itemId: String,
    val type: String,
    val title: String,
    val subtitle: String = "",
    val coverArtId: String? = null,
    val timestampMs: Long = System.currentTimeMillis(),
)

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM recent_searches ORDER BY timestampMs DESC LIMIT 20")
    fun observeRecent(): Flow<List<RecentSearchEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: RecentSearchEntity)

    @Query("DELETE FROM recent_searches WHERE key = :key")
    suspend fun deleteByKey(key: String)

    @Query("DELETE FROM recent_searches")
    suspend fun clearAll()
}

@Database(
    entities = [RecentSearchEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class TuneCloudDatabase : RoomDatabase() {
    abstract fun searchHistoryDao(): SearchHistoryDao
}
