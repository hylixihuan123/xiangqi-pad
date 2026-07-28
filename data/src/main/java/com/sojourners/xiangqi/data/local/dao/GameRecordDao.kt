package com.sojourners.xiangqi.data.local.dao

import androidx.room.*
import com.sojourners.xiangqi.data.local.entity.GameRecordEntity
import kotlinx.coroutines.flow.Flow

data class CategoryCount(
    val category: String,
    val cnt: Int
)

@Dao
interface GameRecordDao {
    @Query("SELECT * FROM game_records ORDER BY createdAt DESC")
    fun getAll(): Flow<List<GameRecordEntity>>

    @Query("SELECT * FROM game_records WHERE id = :id")
    suspend fun getById(id: Long): GameRecordEntity?

    @Query("SELECT * FROM game_records WHERE category = :category ORDER BY sortOrder ASC, id ASC")
    fun getByCategory(category: String): Flow<List<GameRecordEntity>>

    @Query("SELECT * FROM game_records WHERE category = :category ORDER BY sortOrder ASC, id ASC")
    suspend fun getByCategorySync(category: String): List<GameRecordEntity>

    @Query("SELECT DISTINCT category FROM game_records WHERE category LIKE :prefix || '%' AND category != :prefix ORDER BY category")
    suspend fun getSubCategories(prefix: String): List<String>

    @Query("SELECT category, COUNT(*) as cnt FROM game_records WHERE category LIKE :prefix || '%' GROUP BY category")
    suspend fun getCategoryCounts(prefix: String): List<CategoryCount>

    @Query("SELECT category, COUNT(*) as cnt FROM game_records GROUP BY category")
    suspend fun getAllCategoryCounts(): List<CategoryCount>

    @Query("SELECT COUNT(*) FROM game_records")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: GameRecordEntity): Long

    @Update
    suspend fun update(record: GameRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(records: List<GameRecordEntity>)

    @Delete
    suspend fun delete(record: GameRecordEntity)

    @Query("DELETE FROM game_records WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT COUNT(*) FROM game_records WHERE moves LIKE '%()%'")
    suspend fun countOldPgn(): Int

    @Query("DELETE FROM game_records WHERE moves LIKE '%()%'")
    suspend fun deleteOldPgn()
}
