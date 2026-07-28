package com.sojourners.xiangqi.data.repository

import com.sojourners.xiangqi.data.local.dao.BookConfigDao
import com.sojourners.xiangqi.data.local.entity.BookConfigEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BookConfigRepository @Inject constructor(
    private val bookConfigDao: BookConfigDao
) {
    fun getAllBooks(): Flow<List<BookConfigEntity>> = bookConfigDao.getAll()

    suspend fun getAllBooksOnce(): List<BookConfigEntity> = bookConfigDao.getAllOnce()

    suspend fun getBookByPath(path: String): BookConfigEntity? = bookConfigDao.getByPath(path)

    suspend fun addBook(book: BookConfigEntity): Long = bookConfigDao.insert(book)

    suspend fun updateBook(book: BookConfigEntity) = bookConfigDao.update(book)

    suspend fun deleteBook(book: BookConfigEntity) = bookConfigDao.delete(book)
}