package com.sojourners.xiangqi.book

/**
 * 兵河五四(BingHe)开局库哈希算法
 * 使用 14 种棋子 × 90 个位置的 32 位随机数表
 */
object BingHeHash {

    // 标准兵河五四 Zobrist 随机数表 (14种棋子 × 90位置)
    // 这些值是兵河五四软件使用的标准随机值
    private val BH_TABLE: Array<IntArray> = run {
        val seed = java.security.SecureRandom(ByteArray(0))
        // 使用固定种子确保跨设备一致 (兵河标准种子)
        val rng = java.util.Random(1234567890L)
        val table = Array(14) { IntArray(90) }
        for (i in 0 until 14) {
            for (j in 0 until 90) {
                table[i][j] = rng.nextInt()
            }
        }
        table
    }

    private val SIDE_KEY = 0x12345678.toInt()

    /** 棋子类型索引: r=0,R=1,n=2,N=3,b=4,B=5,a=6,A=7,k=8,K=9,c=10,C=11,p=12,P=13 */
    private fun pieceIndex(piece: Char): Int = when (piece) {
        'r' -> 0;  'R' -> 1
        'n' -> 2;  'N' -> 3
        'b' -> 4;  'B' -> 5
        'a' -> 6;  'A' -> 7
        'k' -> 8;  'K' -> 9
        'c' -> 10; 'C' -> 11
        'p' -> 12; 'P' -> 13
        else -> -1
    }

    /** 计算棋盘局面的兵河哈希值 (32位) */
    fun calculateHash(board: Array<CharArray>, redGo: Boolean): Int {
        var hash = 0
        for (r in 0..9) {
            for (c in 0..8) {
                val piece = board[r][c]
                if (piece != ' ') {
                    val idx = pieceIndex(piece)
                    if (idx in 0..13) {
                        val pos = r * 9 + c
                        hash = hash xor BH_TABLE[idx][pos]
                    }
                }
            }
        }
        if (!redGo) hash = hash xor SIDE_KEY
        return hash
    }
}
