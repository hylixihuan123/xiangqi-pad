package com.sojourners.xiangqi.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.sojourners.xiangqi.data.local.entity.GameRecordEntity
import com.sojourners.xiangqi.data.repository.GameRepository
import com.sojourners.xiangqi.pgn.CblParser
import com.sojourners.xiangqi.pgn.PgnMetadata
import com.sojourners.xiangqi.pgn.PgnParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * CBL/CBR 文件导入器。
 * - CBL: 整库导入到数据库，以文件名作为顶层分类。
 * - CBR: 单谱文件导入到数据库，分类为 "CBR"。
 */
object CblImporter {

    private const val TAG = "CblImporter"
    private const val BATCH_SIZE = 500

    suspend fun importCblFile(file: File, context: Context, repository: GameRepository): Int =
        withContext(Dispatchers.IO) {
            var count = 0
            val batch = mutableListOf<GameRecordEntity>()

            suspend fun flushBatch() {
                if (batch.isNotEmpty()) {
                    repository.saveRecords(batch.toList())
                    batch.clear()
                }
            }

            try {
                val bytes = file.readBytes()
                val cblFile = CblParser.parseCblFile(bytes)
                if (cblFile == null) {
                    Log.w(TAG, "CBL 解析失败: ${file.name}")
                    return@withContext 0
                }

                val category = file.nameWithoutExtension

                for ((index, game) in cblFile.games.withIndex()) {
                    try {
                        val entity = gameToEntity(game, category, index, "cbl")
                        batch.add(entity)
                        count++
                        if (batch.size >= BATCH_SIZE) flushBatch()
                    } catch (e: Exception) {
                        Log.w(TAG, "导入第 ${index + 1} 条失败: ${e.message}")
                    }
                }
                flushBatch()
            } catch (e: Exception) {
                Log.e(TAG, "CBL 导入异常: ${e.message}", e)
                flushBatch()
            }
            count
        }

    /** 从 SAF Uri 导入 CBR 文件 */
    suspend fun importCbrFromUri(uri: Uri, fileName: String, context: Context, repository: GameRepository): Long =
        withContext(Dispatchers.IO) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: run {
                        Log.w(TAG, "CBR 读取失败: $fileName")
                        return@withContext -1L
                    }
                val game = CblParser.parseCbrFile(bytes)
                if (game == null) {
                    Log.w(TAG, "CBR 解析失败: $fileName")
                    return@withContext -1L
                }
                val entity = gameToEntity(game, "CBR", 0, "cbr")
                val id = repository.saveRecord(entity)
                id
            } catch (e: Exception) {
                Log.e(TAG, "CBR 导入异常: ${e.message}", e)
                -1L
            }
        }

    suspend fun importCbrFile(file: File, repository: GameRepository): Long =
        withContext(Dispatchers.IO) {
            try {
                val bytes = file.readBytes()
                val game = CblParser.parseCbrFile(bytes)
                if (game == null) {
                    Log.w(TAG, "CBR 解析失败: ${file.name}")
                    return@withContext -1L
                }
                val entity = gameToEntity(game, "CBR", 0, "cbr")
                val id = repository.saveRecord(entity)
                id
            } catch (e: Exception) {
                Log.e(TAG, "CBR 导入异常: ${e.message}", e)
                -1L
            }
        }

    private fun gameToEntity(game: CblParser.CblGame, category: String, index: Int, source: String): GameRecordEntity {
        val meta = game.metadata
        val title = meta.title.ifEmpty { "未命名 #${index + 1}" }
        val red = meta.red.ifEmpty { "红方" }
        val black = meta.black.ifEmpty { "黑方" }

        val metadata = PgnMetadata(
            event = "CBL",
            red = red,
            black = black,
            result = meta.result,
            fen = game.board.toFen()
        )
        val pgnText = PgnParser.export(game.root, metadata)

        return GameRecordEntity(
            title = title,
            fen = game.board.toFen(),
            moves = pgnText,
            result = meta.result,
            redPlayer = red,
            blackPlayer = black,
            source = source,
            category = category,
            comments = game.intro,
            sortOrder = index
        )
    }
}
