package com.sojourners.xiangqi.book

import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.BookData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 库招选择策略
 */
enum class BookStrategy {
    HIGHEST_SCORE,    // 取最高分
    HIGHEST_WIN_RATE, // 取最高胜率
    POSITIVE_RANDOM,  // 正分数随机
    FULL_RANDOM       // 完全随机
}

/**
 * 开局库管理器: 统一管理本地库和云库查询
 */
class BookManager(
    private val cloudBook: CloudBook? = null,
    private val preferLocal: Boolean = true,
    private val strategy: BookStrategy = BookStrategy.HIGHEST_SCORE,
    private val maxMovesOutOfBook: Int = 20
) {
    /** 本地库列表 (可变，支持动态添加/删除) */
    private val localBooks = mutableListOf<OpeningBook>()

    /** 本地库文件路径 → 名称映射 */
    private val bookPathMap = linkedMapOf<String, String>()

    /** 当前选中的开局库路径（单选模式） */
    var currentBookPath: String = ""

    /** 本地库是否启用 (可在运行时切换) */
    var enableLocalBook: Boolean = false

    /** 云库是否启用 (可在运行时切换) */
    var enableCloudBook: Boolean = true

    companion object {
        /** 内置开局库文件名 */
        const val BUILTIN_BOOK_NAME = "极简开局库.obk"

        /** 判断是否是内置开局库 */
        fun isBuiltinBook(path: String): Boolean = path.contains(BUILTIN_BOOK_NAME)
    }

    /**
     * 查询当前局面最好的库招着法(UCCI格式)
     * @param state 棋盘状态
     * @param moveCount 当前棋局步数
     * @param maxMoveCount 脱谱步数阈值，超过此步数不再使用开局库（0=不限制）
     * @return 着法UCCI字符串, 或null表示脱谱
     */
    suspend fun queryBestMove(state: BoardState, moveCount: Int = 0, maxMoveCount: Int = 0): String? {
        // 超过脱谱步数阈值则不使用开局库（0=不限制，只要开局库有就走）
        if (maxMoveCount > 0 && moveCount >= maxMoveCount) return null
        val moves = queryAll(state)
        if (moves.isEmpty()) return null
        return selectMove(moves)
    }

    suspend fun queryAll(state: BoardState): List<BookData> {
        // 单选模式：只查询当前选中的开局库
        if (enableLocalBook && currentBookPath.isNotEmpty()) {
            return queryCurrentLocal(state)
        }

        if (enableCloudBook) {
            val cloudResult = cloudBook?.query(state) ?: emptyList()
            if (cloudResult.isNotEmpty()) return cloudResult
            // 云库无结果时 fallback 到本地库（当前选中的）
            if (currentBookPath.isNotEmpty()) {
                val idx = bookPathMap.keys.indexOf(currentBookPath)
                if (idx >= 0 && idx < localBooks.size) {
                    val r = localBooks[idx].query(state)
                    if (r.isNotEmpty()) return r
                }
            }
            return emptyList()
        }

        return emptyList()
    }

    suspend fun queryCurrentLocal(state: BoardState): List<BookData> {
        if (currentBookPath.isEmpty()) return emptyList()
        val idx = bookPathMap.keys.indexOf(currentBookPath)
        if (idx >= 0 && idx < localBooks.size) {
            return localBooks[idx].query(state)
        }
        return emptyList()
    }

    suspend fun deleteCurrentLocalBranch(state: BoardState, ucciMove: String): Int = withContext(Dispatchers.IO) {
        if (currentBookPath.isEmpty()) throw IllegalStateException("请先选择本地开局库")
        val idx = bookPathMap.keys.indexOf(currentBookPath)
        val book = localBooks.getOrNull(idx) as? ObkBook
            ?: throw IllegalStateException("当前开局库不是可编辑OBK库")
        book.deleteBranch(state, ucciMove)
    }

    suspend fun updateCurrentLocalMove(state: BoardState, data: BookData): Int = withContext(Dispatchers.IO) {
        if (currentBookPath.isEmpty()) throw IllegalStateException("请先选择本地开局库")
        val idx = bookPathMap.keys.indexOf(currentBookPath)
        val book = localBooks.getOrNull(idx) as? ObkBook
            ?: throw IllegalStateException("当前开局库不是可编辑OBK库")
        book.updateMove(state, data)
    }

    suspend fun addCurrentLocalMoves(entries: List<Pair<BoardState, BookData>>): Int = withContext(Dispatchers.IO) {
        if (currentBookPath.isEmpty()) throw IllegalStateException("请先选择本地开局库")
        val idx = bookPathMap.keys.indexOf(currentBookPath)
        val book = localBooks.getOrNull(idx) as? ObkBook
            ?: throw IllegalStateException("当前开局库不是可编辑OBK库")
        book.insertMoves(entries)
    }

    suspend fun upsertCurrentLocalMoves(entries: List<Pair<BoardState, BookData>>): Int = withContext(Dispatchers.IO) {
        if (currentBookPath.isEmpty()) throw IllegalStateException("请先选择本地开局库")
        val idx = bookPathMap.keys.indexOf(currentBookPath)
        val book = localBooks.getOrNull(idx) as? ObkBook
            ?: throw IllegalStateException("当前开局库不是可编辑OBK库")
        book.upsertMoves(entries)
    }

    fun getBookDebugInfo(): String = ""

    fun selectMove(moves: List<BookData>): String? {
        if (moves.isEmpty()) return null

        return when (strategy) {
            BookStrategy.HIGHEST_SCORE -> moves.maxByOrNull { it.score }?.move
            BookStrategy.HIGHEST_WIN_RATE -> moves.maxByOrNull { it.winRate }?.move
            BookStrategy.POSITIVE_RANDOM -> {
                val positive = moves.filter { it.score > 0 }
                val choice = if (positive.isNotEmpty()) positive.random() else moves.random()
                choice.move
            }
            BookStrategy.FULL_RANDOM -> moves.random().move
        }
    }

    // ─── 动态管理本地库 ───

    /** 获取已加载的本地库列表 (名称) */
    fun getBookNames(): List<String> = bookPathMap.values.toList()

    /** 获取已加载的本地库路径列表 */
    fun getBookPaths(): List<String> = bookPathMap.keys.toList()

    /**
     * 添加本地库文件
     * @param path 内部存储中的文件路径
     * @param name 显示名称
     * @return 是否成功
     */
    fun addBook(path: String, name: String): Boolean {
        if (path in bookPathMap) return false
        return try {
            val book = ObkBook(path, name)
            localBooks.add(book)
            bookPathMap[path] = name
            true
        } catch (e: Exception) {
            android.util.Log.e("BookManager", "加载本地库失败: $path", e)
            false
        }
    }

    /**
     * 删除本地库
     * @param path 文件路径
     */
    fun removeBook(path: String) {
        val idx = bookPathMap.keys.indexOf(path)
        if (idx >= 0) {
            val book = localBooks.getOrNull(idx)
            if (book is ObkBook) book.close()
            localBooks.removeAt(idx)
            bookPathMap.remove(path)
        }
    }

    /**
     * 重命名本地库
     */
    fun renameBook(path: String, newName: String) {
        if (path in bookPathMap) {
            bookPathMap[path] = newName
        }
    }

    /** 清空所有本地库并重新加载 */
    fun reloadBooks(paths: Map<String, String>) {
        // 关闭所有现有连接
        localBooks.filterIsInstance<ObkBook>().forEach { it.close() }
        localBooks.clear()
        bookPathMap.clear()

        for ((path, name) in paths) {
            try {
                localBooks.add(ObkBook(path, name))
                bookPathMap[path] = name
            } catch (e: Exception) {
                android.util.Log.e("BookManager", "加载本地库失败: $path", e)
            }
        }
    }
}
