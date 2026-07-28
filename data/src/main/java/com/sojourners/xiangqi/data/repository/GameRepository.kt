package com.sojourners.xiangqi.data.repository

import com.sojourners.xiangqi.data.local.dao.GameRecordDao
import com.sojourners.xiangqi.data.local.dao.OpenBookDao
import com.sojourners.xiangqi.data.local.dao.CategoryCount
import com.sojourners.xiangqi.data.local.entity.GameRecordEntity
import com.sojourners.xiangqi.data.local.entity.OpenBookEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GameRepository @Inject constructor(
    private val gameRecordDao: GameRecordDao,
    private val openBookDao: OpenBookDao
) {
    // ─── 棋谱 ───

    fun getAllRecords(): Flow<List<GameRecordEntity>> = gameRecordDao.getAll()

    fun getRecordsByCategory(category: String): Flow<List<GameRecordEntity>> = gameRecordDao.getByCategory(category)

    suspend fun getRecordsByCategorySync(category: String): List<GameRecordEntity> = gameRecordDao.getByCategorySync(category)

    suspend fun getSubCategories(prefix: String): List<String> = gameRecordDao.getSubCategories(prefix)

    suspend fun getCategoryCounts(prefix: String): List<CategoryCount> = gameRecordDao.getCategoryCounts(prefix)

    suspend fun getAllCategoryCounts(): List<CategoryCount> = gameRecordDao.getAllCategoryCounts()

    suspend fun getRecord(id: Long): GameRecordEntity? = gameRecordDao.getById(id)

    suspend fun saveRecord(record: GameRecordEntity): Long = gameRecordDao.insert(record)

    suspend fun saveRecords(records: List<GameRecordEntity>) = gameRecordDao.insertAll(records)

    suspend fun getRecordCount(): Int = gameRecordDao.count()

    suspend fun deleteRecord(id: Long) = gameRecordDao.deleteById(id)

    suspend fun hasOldPgnRecords(): Boolean = gameRecordDao.countOldPgn() > 0

    suspend fun deleteOldPgnRecords() = gameRecordDao.deleteOldPgn()

    // ─── 开局库 ───

    suspend fun queryBook(fenHash: Long): List<OpenBookEntity> = openBookDao.getByFenHash(fenHash)

    suspend fun importBookEntries(entries: List<OpenBookEntity>) = openBookDao.insertAll(entries)

    suspend fun deleteBookBySource(source: String) = openBookDao.deleteBySource(source)

    suspend fun getBookCount(): Int = openBookDao.count()
}
