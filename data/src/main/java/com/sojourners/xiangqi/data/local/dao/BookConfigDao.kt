package com.sojourners.xiangqi.data.local.dao

import androidx.room.*
import com.sojourners.xiangqi.data.local.entity.BookConfigEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookConfigDao {
    @Query("SELECT * FROM book_configs ORDER BY sortOrder ASC")
    fun getAll(): Flow<List<BookConfigEntity>>

    @Query("SELECT * FROM book_configs ORDER BY sortOrder ASC")
    suspend fun getAllOnce(): List<BookConfigEntity>

    @Query("SELECT * FROM book_configs WHERE path = :path LIMIT 1")
    suspend fun getByPath(path: String): BookConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(book: BookConfigEntity): Long

    @Update
    suspend fun update(book: BookConfigEntity)

    @Delete
    suspend fun delete(book: BookConfigEntity)
}