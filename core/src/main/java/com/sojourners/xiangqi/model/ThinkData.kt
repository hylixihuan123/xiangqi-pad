package com.sojourners.xiangqi.model

data class ThinkData(
    val depth: Int = 0,
    val score: Int = 0,
    val isMate: Boolean = false,
    val timeMs: Long = 0,
    val nodes: Long = 0,
    val nps: Long = 0,
    val pv: String = "",
    val multipv: Int = 1,
    val generation: Int = 0
) {
    val scoreText: String
        get() = if (isMate) {
            val mateIn = kotlin.math.abs(score)
            if (score > 0) "+M$mateIn" else "-M$mateIn"
        } else {
            val cp = score
            if (cp > 0) "+$cp" else "$cp"
        }

    val pvMoves: List<String>
        get() = pv.split(" ").filter { it.isNotBlank() }

    fun pvChineseMoves(boardState: BoardState): List<String> {
        val result = mutableListOf<String>()
        var board = boardState
        for (ucci in pvMoves) {
            val move = Move.fromUcci(ucci) ?: break
            val piece = board.board[move.from.row][move.from.col]
            if (piece == Piece.EMPTY) break
            val captured = board.board[move.to.row][move.to.col]
            val fullMove = move.copy(piece = piece, captured = captured)
            result.add(fullMove.toChineseNotation(board))
            board = board.makeMove(fullMove)
        }
        return result
    }
}
