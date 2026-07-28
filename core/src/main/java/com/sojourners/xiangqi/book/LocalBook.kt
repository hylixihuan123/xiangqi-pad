package com.sojourners.xiangqi.book

import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.BookData
import com.sojourners.xiangqi.util.ZobristUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 本地开局库 (XQB / PF / BH 格式)
 * 通过 Room 缓存开局库数据
 */
class LocalBook(
    private val fenHashQuery: suspend (Long) -> List<BookData>,
    override val name: String = "本地库"
) : OpeningBook {

    override suspend fun query(state: BoardState): List<BookData> = withContext(Dispatchers.Default) {
        val hash = ZobristUtils.calculateHash(state.board)
        fenHashQuery(hash)
    }
}
