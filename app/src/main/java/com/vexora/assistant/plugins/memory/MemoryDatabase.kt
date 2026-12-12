package com.vexora.assistant.plugins.memory

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "memory_entries",
    indices = [Index("userId"), Index("updatedAt"), Index(value = ["userId", "id"], unique = true)]
)
data class MemoryEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val content: String,
    val category: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val synced: Boolean = false
)

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memory_entries WHERE userId = :userId AND deletedAt IS NULL ORDER BY createdAt DESC")
    fun observe(userId: String): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memory_entries WHERE userId = :userId AND deletedAt IS NULL ORDER BY createdAt DESC")
    suspend fun all(userId: String): List<MemoryEntity>

    @Query("SELECT * FROM memory_entries WHERE userId = :userId")
    suspend fun allForSync(userId: String): List<MemoryEntity>

    @Query("SELECT * FROM memory_entries WHERE synced = 0 AND userId = :userId")
    suspend fun pending(userId: String): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: MemoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<MemoryEntity>)

    @Query("UPDATE memory_entries SET synced = 1 WHERE id = :id AND userId = :userId AND updatedAt = :expectedUpdatedAt")
    suspend fun markSynced(id: String, userId: String, expectedUpdatedAt: Long)

    @Query("SELECT * FROM memory_entries WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun find(id: String, userId: String): MemoryEntity?

    @Query("DELETE FROM memory_entries")
    suspend fun clearLocal()
}

@Database(entities = [MemoryEntity::class], version = 1, exportSchema = false)
abstract class MemoryDatabase : RoomDatabase() {
    abstract fun memoryDao(): MemoryDao

    companion object {
        @Volatile private var INSTANCE: MemoryDatabase? = null
        fun get(context: Context): MemoryDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                MemoryDatabase::class.java,
                "vexora_memory.db"
            ).build().also { INSTANCE = it }
        }
    }
}
