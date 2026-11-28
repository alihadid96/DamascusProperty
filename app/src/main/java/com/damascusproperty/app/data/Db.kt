package com.damascusproperty.app.data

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
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** Offline cache of the feed plus the user's own data, all on this phone. */
@Entity(tableName = "cards")
data class CardEntity(@PrimaryKey val id: String, val json: String, val sortTime: Long)

@Entity(tableName = "details")
data class DetailEntity(@PrimaryKey val id: String, val json: String, val fetchedAt: Long)

@Entity(tableName = "blobs")
data class BlobEntity(@PrimaryKey val key: String, val json: String, val fetchedAt: Long)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val id: String,
    val addedAt: Long,
    val lastUsd: Double? = null,
    val lastAds: Int = 0,
    val lastUpdated: String? = null,
    val lastMin: Double? = null,
    val lastMax: Double? = null,
)

@Entity(tableName = "saved_searches")
data class SavedSearchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val spec: String,          // SearchSpec as JSON
    val alert: Boolean,
    val createdAt: Long,
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val spec: String,
    val at: Long,
)

@Entity(tableName = "alerts")
data class AlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val kind: String,          // price_drop | new_ad | other_price | updated | similar | saved_search
    val title: String,
    val body: String,
    val propertyId: String? = null,
)

@Entity(tableName = "compare")
data class CompareEntity(@PrimaryKey val id: String, val addedAt: Long)

@Dao
interface Dao1 {
    @Query("SELECT * FROM cards ORDER BY sortTime DESC") fun observeCards(): Flow<List<CardEntity>>
    @Query("SELECT * FROM cards ORDER BY sortTime DESC") suspend fun cards(): List<CardEntity>
    @Query("SELECT id FROM cards") suspend fun cardIds(): List<String>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCards(items: List<CardEntity>)
    @Query("DELETE FROM cards") suspend fun clearCards()

    @Transaction
    suspend fun replaceCards(items: List<CardEntity>) {
        clearCards()
        items.chunked(400).forEach { insertCards(it) }
    }

    @Query("SELECT * FROM details WHERE id = :id") suspend fun detail(id: String): DetailEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putDetail(d: DetailEntity)
    @Query("DELETE FROM details WHERE id NOT IN (SELECT id FROM cards) AND id NOT IN (SELECT id FROM favorites)") suspend fun pruneDetails()
    @Query("DELETE FROM details") suspend fun clearDetails()

    @Query("SELECT * FROM blobs WHERE `key` = :key") suspend fun blob(key: String): BlobEntity?
    @Query("SELECT * FROM blobs WHERE `key` = :key") fun observeBlob(key: String): Flow<BlobEntity?>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putBlob(b: BlobEntity)

    @Query("SELECT * FROM favorites ORDER BY addedAt DESC") fun observeFavorites(): Flow<List<FavoriteEntity>>
    @Query("SELECT * FROM favorites") suspend fun favorites(): List<FavoriteEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putFavorite(f: FavoriteEntity)
    @Query("DELETE FROM favorites WHERE id = :id") suspend fun deleteFavorite(id: String)

    @Query("SELECT * FROM saved_searches ORDER BY createdAt DESC") fun observeSaved(): Flow<List<SavedSearchEntity>>
    @Query("SELECT * FROM saved_searches") suspend fun saved(): List<SavedSearchEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSaved(s: SavedSearchEntity): Long
    @Query("DELETE FROM saved_searches WHERE id = :id") suspend fun deleteSaved(id: Long)

    @Query("SELECT * FROM history ORDER BY at DESC LIMIT 100") fun observeHistory(): Flow<List<HistoryEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putHistory(h: HistoryEntity)
    @Query("DELETE FROM history WHERE spec = :spec") suspend fun deleteHistorySpec(spec: String)
    @Query("DELETE FROM history") suspend fun clearHistory()

    @Query("SELECT * FROM alerts ORDER BY at DESC LIMIT 200") fun observeAlerts(): Flow<List<AlertEntity>>
    @Insert suspend fun putAlerts(a: List<AlertEntity>)
    @Query("DELETE FROM alerts") suspend fun clearAlerts()

    @Query("SELECT * FROM compare ORDER BY addedAt") fun observeCompare(): Flow<List<CompareEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putCompare(c: CompareEntity)
    @Query("DELETE FROM compare WHERE id = :id") suspend fun deleteCompare(id: String)
    @Query("DELETE FROM compare") suspend fun clearCompare()
}

@Database(
    entities = [CardEntity::class, DetailEntity::class, BlobEntity::class, FavoriteEntity::class, SavedSearchEntity::class,
        HistoryEntity::class, AlertEntity::class, CompareEntity::class],
    version = 1, exportSchema = true,
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): Dao1

    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(ctx: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "dpi.db")
                .fallbackToDestructiveMigration()
                .build().also { inst = it }
        }
    }
}
