package com.socialosint.tool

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
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "saved_scans")
data class SavedScanEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val targetLabel: String,
    val savedAtTimestamp: Long,
    val savedAtDisplay: String,
    val summary: String,
    val profilesFoundCount: Int,
    val reportJson: String
)

@Dao
interface SavedScanDao {
    @Query("SELECT * FROM saved_scans ORDER BY savedAtTimestamp DESC, id DESC")
    fun observeAllScans(): Flow<List<SavedScanEntity>>

    @Query("SELECT * FROM saved_scans ORDER BY savedAtTimestamp DESC, id DESC")
    suspend fun getAllScans(): List<SavedScanEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScan(scan: SavedScanEntity): Long

    @Query("DELETE FROM saved_scans WHERE id = :scanId")
    suspend fun deleteScanById(scanId: Long)

    @Query("DELETE FROM saved_scans")
    suspend fun clearAllScans()
}

@Database(entities = [SavedScanEntity::class], version = 1, exportSchema = false)
abstract class OsintDatabase : RoomDatabase() {
    abstract fun savedScanDao(): SavedScanDao

    companion object {
        @Volatile
        private var INSTANCE: OsintDatabase? = null

        fun getInstance(context: Context): OsintDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    OsintDatabase::class.java,
                    "social_osint_history.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
