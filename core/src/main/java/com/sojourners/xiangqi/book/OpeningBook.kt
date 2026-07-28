package com.sojourners.xiangqi.book

import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.BookData

/**
 * 开局库接口
 */
interface OpeningBook {
    /** 查询局面 */
    suspend fun query(state: BoardState): List<BookData>

    /** 库名称 */
    val name: String
}
