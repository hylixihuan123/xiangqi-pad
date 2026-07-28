package com.sojourners.xiangqi.data

import android.content.Context
import android.util.Log
import com.sojourners.xiangqi.data.local.entity.GameRecordEntity
import com.sojourners.xiangqi.data.repository.GameRepository
import com.sojourners.xiangqi.pgn.PgnMetadata
import com.sojourners.xiangqi.pgn.PgnParser
import com.sojourners.xiangqi.pgn.XqfParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object XqfImporter {

    private const val TAG = "XqfImporter"
    private const val BATCH_SIZE = 500

    suspend fun importAll(context: Context, repository: GameRepository): Int =
        withContext(Dispatchers.IO) {
            var count = 0
            val batch = mutableListOf<GameRecordEntity>()
            // 每个分类内的排序序号，按文件遍历顺序递增
            val categoryOrder = mutableMapOf<String, Int>()

            suspend fun flushBatch() {
                if (batch.isNotEmpty()) {
                    repository.saveRecords(batch.toList())
                    batch.clear()
                }
            }

            fun nextOrder(category: String): Int {
                val n = categoryOrder[category] ?: 0
                categoryOrder[category] = n + 1
                return n
            }

            try {
                val entries = context.assets.list("XQF") ?: run {
                    Log.w(TAG, "assets.list(XQF) 返回 null")
                    return@withContext 0
                }
                // 递归导入函数，parentPath 为已拼接的路径
                suspend fun importDir(dirAssetPath: String, parentPath: String, dirName: String) {
                    val currentPath = if (parentPath.isEmpty()) dirName else "$parentPath/$dirName"
                    val items = try {
                        context.assets.list(dirAssetPath)
                    } catch (e: Exception) { null } ?: return

                    for (item in items) {
                        val itemPath = "$dirAssetPath/$item"
                        val isDir = !item.lowercase().endsWith(".xqf")

                        if (isDir) {
                            // 嵌套子目录，递归进入，拼接路径
                            importDir(itemPath, currentPath, item)
                        } else {
                            try {
                                val entity = parseXqfAsset(context, itemPath) ?: continue
                                val withCat = entity.copy(
                                    category = currentPath,
                                    sortOrder = nextOrder(currentPath)
                                )
                                batch.add(withCat)
                                count++
                                if (batch.size >= BATCH_SIZE) flushBatch()
                            } catch (e: Exception) {
                                Log.w(TAG, "导入失败: $itemPath — ${e.message}")
                            }
                        }
                    }
                }

                for (entry in entries) {
                    val entryPath = "XQF/$entry"
                    val isDir = !entry.lowercase().endsWith(".xqf")

                    if (!isDir) {
                        // 根目录下的单独 .xqf 文件
                        if (!entry.lowercase().endsWith(".xqf")) continue
                        try {
                            val entity = parseXqfAsset(context, entryPath) ?: continue
                            val cat = "其他"
                            val withCat = entity.copy(
                                category = cat,
                                sortOrder = nextOrder(cat)
                            )
                            batch.add(withCat)
                            count++
                            if (batch.size >= BATCH_SIZE) flushBatch()
                        } catch (e: Exception) {
                            Log.w(TAG, "导入失败: $entryPath — ${e.message}")
                        }
                    } else {
                        // 目录，递归导入（保持原始目录名含数字前缀）
                        importDir(entryPath, "", entry)
                    }

                    if (count % 1000 == 0 && count > 0) {
                    }
                }
                flushBatch() // 最后一批
            } catch (e: Exception) {
                Log.e(TAG, "XQF 导入异常: ${e.message}", e)
                flushBatch() // 尽量保存已解析的
            }
            count
        }

    private fun parseXqfAsset(context: Context, path: String): GameRecordEntity? {
        val bytes = context.assets.open(path).use { it.readBytes() }
        val xqf = XqfParser.parse(bytes) ?: return null

        val title = xqf.title.ifEmpty {
            path.substringAfterLast("/").removeSuffix(".XQF")
        }

        // 用 PGN 文本保存完整棋谱（含分支），加载时用 PgnParser 解析
        val metadata = PgnMetadata(
            event = xqf.event.ifEmpty { "Casual Game" },
            red = xqf.red.ifEmpty { "红方" },
            black = xqf.black.ifEmpty { "黑方" },
            result = xqf.result,
            fen = xqf.board.toFen()
        )
        val pgnText = PgnParser.export(xqf.root, metadata)

        return GameRecordEntity(
            title = title,
            fen = xqf.board.toFen(),
            moves = pgnText,
            result = xqf.result,
            date = xqf.date,
            redPlayer = xqf.red,
            blackPlayer = xqf.black,
            source = "xqf",
            comments = ""
        )
    }
}
