package com.sojourners.xiangqi.board

import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.Piece

/**
 * FEN (Forsyth-Edwards Notation) 解析器
 */
object FenParser {

    /**
     * FEN 格式: "棋盘/.../棋盘 w/b - - 0 1"
     * 例: "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w"
     */
    fun parseFen(fen: String): BoardState {
        val parts = fen.trim().split(" ")
        val boardPart = parts[0]
        val sidePart = parts.getOrElse(1) { "w" }
        val redGo = sidePart == "w" || sidePart == "r"

        val board = Array(10) { CharArray(9) { Piece.EMPTY } }
        val rows = boardPart.split("/")

        // 判断是否需要翻转(红方在上时转为红方在下)
        val needReverse = isFenReversed(fen)

        for (i in 0..9) {
            val row = if (needReverse) rows[9 - i].reversed() else rows[i]
            var col = 0
            for (ch in row) {
                when {
                    ch.isDigit() -> col += ch - '0'
                    else -> board[i][col++] = ch
                }
            }
        }

        return BoardState(board, redGo)
    }

    /** 棋盘数组 → FEN 字符串 */
    fun boardToFen(state: BoardState, reversed: Boolean = false): String {
        val sb = StringBuilder()
        val board = state.board

        for (r in 0..9) {
            if (r > 0) sb.append('/')
            var emptyCount = 0
            val row = if (reversed) board[9 - r] else board[r]
            for (c in 0..8) {
                val piece = row[c]
                if (piece == Piece.EMPTY) {
                    emptyCount++
                } else {
                    if (emptyCount > 0) {
                        sb.append(emptyCount)
                        emptyCount = 0
                    }
                    sb.append(piece)
                }
            }
            if (emptyCount > 0) sb.append(emptyCount)
        }

        sb.append(' ')
        sb.append(if (state.redGo) 'w' else 'b')
        sb.append(" - - 0 1")  // 补充标准FEN的完整格式

        return sb.toString()
    }

    /** 判断FEN是否需要翻转: K在i之前即红方在上(翻转) */
    private fun isFenReversed(fen: String): Boolean {
        val rIdx = fen.indexOf('K')
        val bIdx = fen.indexOf('k')
        // 如果红帅在黑将后面, 需要翻转
        return rIdx >= 0 && bIdx >= 0 && rIdx < bIdx
    }

    /**
     * 计算终局FEN：从初始FEN开始，逐步应用走法，返回终局FEN。
     * 走法无法解析时提前终止，返回当前局面的FEN。
     *
     * @param initialFen 初始局面的FEN
     * @param moves UCCI格式的走法列表
     * @return 应用所有走法后的终局FEN
     */
    fun computeTerminalFen(initialFen: String, moves: List<String>): String {
        var state = parseFen(initialFen)
        for (ucci in moves) {
            val move = Move.fromUcci(ucci) ?: break
            state = state.makeMove(move)
        }
        return state.toFen()
    }

    /**
     * 比较两个FEN是否表示相同的棋盘局面和回合方。
     * 忽略静态部分（如 "- - 0 1"），只比较棋盘布局和走子方。
     *
     * 标准FEN格式: "board side activeColor castlingAvailability halfmoveClock fullmoveNumber"
     * 我们只比较前两个字段（board + side）。
     */
    fun fensEqual(fen1: String, fen2: String): Boolean {
        val parts1 = fen1.trim().split(" ")
        val parts2 = fen2.trim().split(" ")
        if (parts1.size < 2 || parts2.size < 2) {
            // FEN不完整，退化为字符串精确比较
            return fen1.trim() == fen2.trim()
        }
        return parts1[0] == parts2[0] && parts1[1] == parts2[1]
    }
}
