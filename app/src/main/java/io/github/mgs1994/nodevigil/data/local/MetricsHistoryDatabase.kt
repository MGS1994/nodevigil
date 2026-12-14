package io.github.mgs1994.nodevigil.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(
    tableName = "metrics_history",
    primaryKeys = ["serverKey", "timestampMs"]
)
data class MetricsHistoryEntity(
    val serverKey: String,
    val timestampMs: Long,
    val cpuPercent: Float,
    val memoryPercent: Float,
    val diskPercent: Float,
    val networkInMbps: Float,
    val networkOutMbps: Float
)

@Entity(tableName = "incidents")
data class IncidentEntity(
    @androidx.room.PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val serverKey: String,
    val timestampMs: Long,
    val title: String,
    val summary: String,
    val serviceName: String = "",
    val exitCode: Int = 0,
    val oomKilled: Boolean = false,
    val cpuPercent: Float = 0f,
    val memoryPercent: Float = 0f,
    val diskPercent: Float = 0f,
    val logSnippet: String = ""
)

@Dao
interface MetricsHistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(samples: List<MetricsHistoryEntity>)

    @Query(
        "SELECT * FROM metrics_history WHERE serverKey = :serverKey AND timestampMs >= :sinceMs ORDER BY timestampMs ASC"
    )
    suspend fun getSamplesSince(serverKey: String, sinceMs: Long): List<MetricsHistoryEntity>

    @Query("DELETE FROM metrics_history WHERE timestampMs < :cutoffMs")
    suspend fun pruneOlderThan(cutoffMs: Long)
}

@Dao
interface IncidentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(incident: IncidentEntity)

    @Query("SELECT * FROM incidents ORDER BY timestampMs DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 50): List<IncidentEntity>

    @Query("DELETE FROM incidents")
    suspend fun clearAll()
}

@Database(
    entities = [MetricsHistoryEntity::class, IncidentEntity::class],
    version = 2,
    exportSchema = true
)
abstract class MetricsHistoryDatabase : RoomDatabase() {
    abstract fun metricsHistoryDao(): MetricsHistoryDao
    abstract fun incidentDao(): IncidentDao

    companion object {
        @Volatile
        private var instance: MetricsHistoryDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `incidents` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `serverKey` TEXT NOT NULL,
                        `timestampMs` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `serviceName` TEXT NOT NULL,
                        `exitCode` INTEGER NOT NULL,
                        `oomKilled` INTEGER NOT NULL,
                        `cpuPercent` REAL NOT NULL,
                        `memoryPercent` REAL NOT NULL,
                        `diskPercent` REAL NOT NULL,
                        `logSnippet` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): MetricsHistoryDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MetricsHistoryDatabase::class.java,
                    "server_monitor_metrics.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
