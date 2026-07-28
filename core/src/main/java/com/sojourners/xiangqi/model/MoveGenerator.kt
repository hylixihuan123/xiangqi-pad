package com.sojourners.xiangqi.model

import com.sojourners.xiangqi.board.MoveValidator

/**
 * 着法生成器, 委托给 MoveValidator
 */
object MoveGenerator {
    fun generateLegalMoves(board: Array<CharArray>, isRed: Boolean): List<Move> {
        return MoveValidator.generateLegalMoves(board, isRed)
    }
}
