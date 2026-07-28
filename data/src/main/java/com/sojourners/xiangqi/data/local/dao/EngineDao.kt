package com.sojourners.xiangqi.data.local.dao

import androidx.room.*
import com.sojourners.xiangqi.data.local.entity.EngineEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EngineDao {
    @Query("SELECT * FROM engines ORDER BY sortOrder ASC")
    fun getAll(): Flow<List<EngineEntity>>

    @Query("SELECT * FROM engines ORDER BY sortOrder ASC")
    suspend fun getAllOnce(): List<EngineEntity>

    @Query("SELECT * FROM engines WHERE id = :id")
    suspend fun getById(id: Long): EngineEntity?

    @Query("SELECT * FROM engines WHERE key = :key LIMIT 1")
    suspend fun getByKey(key: String): EngineEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(engine: EngineEntity): Long

    @Update
    suspend fun update(engine: EngineEntity)

    @Delete
    suspend fun delete(engine: EngineEntity)
}
