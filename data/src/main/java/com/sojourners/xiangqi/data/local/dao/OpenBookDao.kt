package com.sojourners.xiangqi.data.local.dao

import androidx.room.*
import com.sojourners.xiangqi.data.local.entity.OpenBookEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface OpenBookDao {
    @Query("SELECT * FROM open_book WHERE fenHash = :fenHash ORDER BY score DESC")
    suspend fun getByFenHash(fenHash: Long): List<OpenBookEntity>

    @Query("SELECT * FROM open_book ORDER BY score DESC")
    fun getAll(): Flow<List<OpenBookEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<OpenBookEntity>)

    @Query("DELETE FROM open_book WHERE source = :source")
    suspend fun deleteBySource(source: String)

    @Query("SELECT COUNT(*) FROM open_book")
    suspend fun count(): Int
}
