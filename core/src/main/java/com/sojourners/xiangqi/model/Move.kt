package com.sojourners.xiangqi.model

/**
 * 一步棋
 */
data class Move(
    val from: Position,
    val to: Position,
    val piece: Char,
    val captured: Char = Piece.EMPTY
) {
    /** UCCI 格式字符串, 如 "b0c2" */
    fun toUcci(): String {
        val sb = StringBuilder()
        sb.append('a' + from.col)
        sb.append('0' + (9 - from.row))
        sb.append('a' + to.col)
        sb.append('0' + (9 - to.row))
        return sb.toString()
    }

    /** 中文记谱表示 */
    fun toChineseNotation(board: BoardState): String {
        return MoveNotation.toChinese(board, this)
    }

    companion object {
        /** 从 UCCI 字符串解析, 如 "b0c2" */
        fun fromUcci(ucci: String): Move? {
            if (ucci.length < 4) return null
            val fromCol = ucci[0] - 'a'
            val fromRow = 9 - (ucci[1] - '0')
            val toCol = ucci[2] - 'a'
            val toRow = 9 - (ucci[3] - '0')
            if (fromCol !in 0..8 || fromRow !in 0..9 || toCol !in 0..8 || toRow !in 0..9) return null
            return Move(Position(fromRow, fromCol), Position(toRow, toCol), Piece.EMPTY)
        }
    }
}
