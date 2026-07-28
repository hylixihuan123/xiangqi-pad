package com.sojourners.xiangqi.model

import com.sojourners.xiangqi.board.FenParser
import com.sojourners.xiangqi.board.MoveValidator

/**
 * 不可变棋盘状态
 * board[row][col], row 0-9 (上到下), col 0-8 (左到右)
 * 大写=红方, 小写=黑方, 空格=空
 */
data class BoardState(
    val board: Array<CharArray>,
    val redGo: Boolean = true,
    val fullMoveNum: Int = 1
) {
    /** 当前行棋方颜色 */
    val sideToMove: Char get() = if (redGo) 'w' else 'b'

    /** 当前行棋方是否为红方 */
    val isRedTurn: Boolean get() = redGo

    /** 生成 FEN 字符串 */
    fun toFen(): String = FenParser.boardToFen(this)

    /** 走一步棋后返回新状态, 不修改当前状态 */
    fun makeMove(move: Move): BoardState {
        val newBoard = Array(10) { board[it].copyOf() }
        newBoard[move.to.row][move.to.col] = newBoard[move.from.row][move.from.col]
        newBoard[move.from.row][move.from.col] = Piece.EMPTY
        return copy(board = newBoard, redGo = !redGo, fullMoveNum = fullMoveNum + 1)
    }

    /** 获取指定位置的棋子 */
    operator fun get(row: Int, col: Int): Char = board[row][col]
    operator fun get(pos: Position): Char = board[pos.row][pos.col]

    /** 克隆棋盘数组 */
    fun cloneBoard(): Array<CharArray> = Array(10) { board[it].copyOf() }

    /** 判断是否被将军 */
    fun isInCheck(): Boolean = MoveValidator.isInCheck(board, redGo)

    /** 判断是否被将死 */
    fun isCheckmate(): Boolean = MoveValidator.isCheckmate(board, redGo)

    /** 生成当前行棋方的所有合法着法 */
    fun generateMoves(): List<Move> = MoveGenerator.generateLegalMoves(board, redGo)

    companion object {
        /** 初始局面 FEN */
        const val INITIAL_FEN = "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w"

        /** 创建初始棋盘 */
        fun initial(): BoardState = fromFen(INITIAL_FEN)

        /** 从 FEN 创建棋盘 */
        fun fromFen(fen: String): BoardState = FenParser.parseFen(fen)

        /** 从二维字符数组创建 */
        fun fromArray(board: Array<CharArray>, redGo: Boolean = true): BoardState {
            val copy = Array(10) { board[it].copyOf() }
            return BoardState(copy, redGo)
        }
    }
}
