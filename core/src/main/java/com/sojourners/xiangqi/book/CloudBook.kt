package com.sojourners.xiangqi.book

import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.BookData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 云库查询 - 中国象棋云库 (chessdb.cn)
 *
 * API: GET chessdb.php?action=queryall&board=FEN
 * 返回格式: move:MOVE,score:SCORE,rank:RANK,note:NOTE,winrate:WINRATE|...
 * 错误返回: "unknown" / "invalid board" / "checkmate" / "stalemate"
 */
class CloudBook(
    private val serverUrl: String = DEFAULT_CLOUD_URL,
    private val timeoutMs: Int = 5000,
    override val name: String = "云库"
) : OpeningBook {

    companion object {
        const val DEFAULT_CLOUD_URL = "https://www.chessdb.cn/chessdb.php"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
        .build()

    override suspend fun query(state: BoardState): List<BookData> = withContext(Dispatchers.IO) {
        try {
            val fen = state.toFen()
            val encodedFen = URLEncoder.encode(fen, "UTF-8")
            val url = "$serverUrl?action=queryall&board=$encodedFen"
            val request = Request.Builder().url(url).build()

            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: return@withContext emptyList()


            parseResponse(body)
        } catch (e: Exception) {
            android.util.Log.e("CloudBook", "查询失败: ${e.message}", e)
            emptyList()
        }
    }

    private fun parseResponse(body: String): List<BookData> {
        val trimmed = body.trim()

        if (trimmed.isEmpty() || trimmed in setOf("unknown", "invalid board", "checkmate", "stalemate", "nobestmove")) {
            return emptyList()
        }

        // 格式: move:MOVE,score:SCORE,rank:RANK,note:NOTE,winrate:WINRATE|...
        return trimmed.split("|").mapNotNull { entry ->
            val fields = entry.trim().split(",").mapNotNull { field ->
                val parts = field.trim().split(":", limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }.toMap()

            val move = fields["move"] ?: return@mapNotNull null
            BookData(
                move = move,
                score = fields["score"]?.toIntOrNull() ?: 0,
                winRate = (fields["winrate"]?.toFloatOrNull() ?: 0f) / 100f,
                rank = fields["rank"]?.toIntOrNull() ?: 0,
                note = fields["note"] ?: "",
                source = "cloud"
            )
        }
    }
}
