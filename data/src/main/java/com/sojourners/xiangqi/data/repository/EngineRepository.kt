package com.sojourners.xiangqi.data.repository

import com.sojourners.xiangqi.data.local.dao.EngineDao
import com.sojourners.xiangqi.data.local.entity.EngineEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EngineRepository @Inject constructor(
    private val engineDao: EngineDao
) {
    fun getAllEngines(): Flow<List<EngineEntity>> = engineDao.getAll()

    suspend fun getEngine(id: Long): EngineEntity? = engineDao.getById(id)

    suspend fun getEngineByKey(key: String): EngineEntity? = engineDao.getByKey(key)

    suspend fun addEngine(engine: EngineEntity): Long = engineDao.insert(engine)

    suspend fun updateEngine(engine: EngineEntity) = engineDao.update(engine)

    suspend fun deleteEngine(engine: EngineEntity) = engineDao.delete(engine)
}
