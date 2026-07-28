package com.sojourners.xiangqi.util

/**
 * Zobrist 哈希工具类
 */
object ZobristUtils {

    /**
     * 计算棋盘的 Zobrist 哈希值(简化版)
     * 完整实现需要使用预生成的随机数组
     */
    fun calculateHash(board: Array<CharArray>): Long {
        var hash = 0L
        for (r in 0..9) {
            for (c in 0..8) {
                if (board[r][c] != ' ') {
                    val pieceIdx = pieceIndex(board[r][c])
                    if (pieceIdx in 0 until ZOBRIST_TABLE.size) {
                        val idx = r * 9 + c
                        hash = hash xor ZOBRIST_TABLE[pieceIdx][idx]
                    }
                }
            }
        }
        return hash
    }

    private fun pieceIndex(piece: Char): Int = when (piece) {
        'r' -> 0; 'R' -> 1
        'n' -> 2; 'N' -> 3
        'b' -> 4; 'B' -> 5
        'a' -> 6; 'A' -> 7
        'k' -> 8; 'K' -> 9
        'c' -> 10; 'C' -> 11
        'p' -> 12; 'P' -> 13
        else -> -1
    }

    /**
     * 预生成的 Zobrist 随机数表 (简化版)
     * 完整实现应使用 SecureRandom 生成
     */
    private val ZOBRIST_TABLE: Array<LongArray> = run {
        val table = Array(14) { LongArray(90) }
        val random = java.security.SecureRandom()
        for (i in table.indices) {
            for (j in table[i].indices) {
                table[i][j] = random.nextLong()
            }
        }
        table
    }
}
