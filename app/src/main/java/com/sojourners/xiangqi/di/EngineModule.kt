package com.sojourners.xiangqi.di

import android.content.Context
import android.util.Log
import com.sojourners.xiangqi.book.BookManager
import com.sojourners.xiangqi.book.BookStrategy
import com.sojourners.xiangqi.book.CloudBook
import com.sojourners.xiangqi.data.local.entity.BookConfigEntity
import com.sojourners.xiangqi.data.repository.BookConfigRepository
import com.sojourners.xiangqi.data.repository.EngineRepository
import com.sojourners.xiangqi.data.settings.SettingsManager
import com.sojourners.xiangqi.engine.EngineConfig
import com.sojourners.xiangqi.engine.EngineManager
import com.sojourners.xiangqi.engine.EngineMode
import com.sojourners.xiangqi.engine.toEngineConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object EngineModule {

    private const val TAG = "EngineModule"

    @Provides
    @Singleton
    fun provideEngineManager(
        @ApplicationContext context: Context,
        settingsManager: SettingsManager,
        engineRepository: EngineRepository
    ): EngineManager {
        val manager = EngineManager(context)

        try {
            // 根据设置初始化引擎模式
            val engineMode = settingsManager.engineMode
            if (engineMode == "cloud") {
                val url = settingsManager.cloudEngineUrl
                val token = settingsManager.cloudEngineToken
                if (url.isNotEmpty() && token.isNotEmpty()) {
                    manager.engineMode = EngineMode.CLOUD
                    manager.cloudUrl = url
                    manager.cloudToken = token
                }
            } else {
                val engineKey = settingsManager.selectedEngine
                if (engineKey.isNotEmpty()) {
                    // 使用带超时的 runBlocking，避免无限阻塞
                    runBlocking {
                        try {
                            val entity = withTimeout(3000L) {
                                engineRepository.getEngineByKey(engineKey)
                            }
                            if (entity != null) {
                                manager.switchEngine(entity.toEngineConfig())
                                Log.i(TAG, "引擎加载成功: ${entity.name}")
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "引擎加载失败: ${e.message}", e)
                            // 加载失败时清除无效的引擎配置
                            settingsManager.selectedEngine = ""
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "EngineModule初始化异常", e)
        }

        return manager
    }

    @Provides
    @Singleton
    fun provideBookManager(
        @ApplicationContext context: Context,
        settingsManager: SettingsManager,
        bookConfigRepository: BookConfigRepository
    ): BookManager {
        val manager = BookManager(
            cloudBook = CloudBook(),
            preferLocal = true,
            strategy = BookStrategy.HIGHEST_SCORE,
            maxMovesOutOfBook = 20
        )

        try {
            // 从数据库加载开局库配置
            runBlocking {
                try {
                    val books = withTimeout(3000L) {
                        bookConfigRepository.getAllBooksOnce()
                    }

                    // 如果数据库中没有开局库，初始化内置开局库
                    if (books.isEmpty()) {
                        val defaultPath = copyObkFromAssets(context)
                        if (defaultPath != null) {
                            val builtinBook = BookConfigEntity(
                                path = defaultPath,
                                name = "极简开局库",
                                isBuiltin = true,
                                sortOrder = 0
                            )
                            bookConfigRepository.addBook(builtinBook)
                        }
                    }

                    // 重新读取
                    val allBooks = bookConfigRepository.getAllBooksOnce()

                    // 加载到 BookManager
                    val pathNameMap = allBooks.associate { it.path to it.name }
                    manager.reloadBooks(pathNameMap)

                    // 删除不存在的开局库
                    allBooks.forEach { book ->
                        if (!File(book.path).exists() && !book.isBuiltin) {
                            bookConfigRepository.deleteBook(book)
                        }
                    }

                    // 设置当前选中的开局库
                    val selectedPath = settingsManager.selectedBookPath
                    val validBooks = bookConfigRepository.getAllBooksOnce()
                    if (selectedPath.isNotEmpty() && validBooks.any { it.path == selectedPath }) {
                        manager.currentBookPath = selectedPath
                    } else if (validBooks.isNotEmpty()) {
                        manager.currentBookPath = validBooks.first().path
                        settingsManager.selectedBookPath = validBooks.first().path
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "开局库加载失败: ${e.message}", e)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "BookManager初始化异常", e)
        }

        return manager
    }

    /**
     * 从 assets 复制 OBK 文件到内部存储 (SQLite 只能从文件系统打开)
     */
    private fun copyObkFromAssets(context: Context): String? {
        val obkName = "book/极简开局库.obk"
        val targetFile = File(context.filesDir, "book/极简开局库.obk")

        try {
            val assetsSize = context.assets.open(obkName).use { it.available().toLong() }
            if (targetFile.exists() && targetFile.length() == assetsSize) {
                return targetFile.absolutePath
            }
        } catch (e: Exception) {
            return null
        }

        return try {
            targetFile.parentFile?.mkdirs()
            context.assets.open(obkName).use { input ->
                targetFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            targetFile.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "复制开局库文件失败", e)
            null
        }
    }
}
