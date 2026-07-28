package com.sojourners.xiangqi.book

/**
 * Pikafish 引擎的 Zobrist 哈希算法 (64位)
 * 用于查询 OBK 格式开局库
 *
 * PRNG: Fairy-Stockfish xorshift, seed=1070372
 * 棋子顺序: 车马相士帅炮兵 (W_ROOK..W_PAWN, B_ROOK..B_PAWN)
 * 位置编号: 从红方底线 SQ_A0=0 到黑方底线 SQ_I9=89 (rank*9+col)
 *
 * JVM 中 Long 乘法截取低64位, 等价于无符号乘法 mod 2^64
 */
object PikafishHash {

    // PieceToChar: " RACPNBK racpnbk"
    // W_ROOK=1,W_ADVISOR=2,W_CANNON=3,W_PAWN=4,W_KNIGHT=5,W_BISHOP=6,W_KING=7
    // B_ROOK=9,B_ADVISOR=10,B_CANNON=11,B_PAWN=12,B_KNIGHT=13,B_BISHOP=14,B_KING=15
    private fun pieceIndex(piece: Char): Int = when (piece) {
        'R' -> 1;  'r' -> 9
        'A' -> 2;  'a' -> 10
        'C' -> 3;  'c' -> 11
        'P' -> 4;  'p' -> 12
        'N' -> 5;  'n' -> 13
        'B' -> 6;  'b' -> 14
        'K' -> 7;  'k' -> 15
        else -> 0
    }

    // Zobrist 表生成时的棋子迭代顺序
    // 必须与 Pikafish position.cpp 中 Pieces[] 的顺序一致:
    // W_ROOK,W_ADVISOR,W_CANNON,W_PAWN,W_KNIGHT,W_BISHOP,W_KING
    // B_ROOK,B_ADVISOR,B_CANNON,B_PAWN,B_KNIGHT,B_BISHOP,B_KING
    private val PIECE_ORDER = intArrayOf(1, 2, 3, 4, 5, 6, 7, 9, 10, 11, 12, 13, 14, 15)

    // PRNG 种子 (Pikafish 使用与 Fairy-Stockfish 相同的种子)
    private const val PRNG_SEED: Long = 1070372L
    private const val PRNG_MUL: Long = 2685821657736338717L

    /** Zobrist 表: psq[16][90] */
    private val psq: Array<LongArray> by lazy { generateTable() }

    /** 行棋方密钥 */
    private val SIDE_KEY: Long by lazy { computeSideKey() }

    private fun generateTable(): Array<LongArray> {
        val table = Array(16) { LongArray(90) }
        var s = PRNG_SEED
        // Pikafish 为全部16种棋子类型生成键 (包括索引0和8的占位)
        for (pc in 0 until 16) {
            for (sq in 0 until 90) {
                val next = prngNext(s)
                table[pc][sq] = next * PRNG_MUL // JVM Long 乘法自动截取低64位
                s = next
            }
        }
        return table
    }

    private fun computeSideKey(): Long {
        var s = PRNG_SEED
        repeat(16 * 90) { s = prngNext(s) }
        val next = prngNext(s)
        return next * PRNG_MUL
    }

    /** PRNG 状态更新 (Fairy-Stockfish xorshift) */
    private fun prngNext(s: Long): Long {
        var v = s
        v = v xor (v ushr 12)
        v = v xor (v shl 25)
        v = v xor (v ushr 27)
        return v
    }

    /**
     * 计算棋盘局面的 64 位 Zobrist 哈希值
     * board: 10x9 数组, 大写=红方, 小写=黑方, 空格=空
     * 行索引 0 对应 FEN 第一行 (黑方底线) → Pikafish RANK_9 → squares 81-89
     * 行索引 9 对应 FEN 最后一行 (红方底线) → Pikafish RANK_0 → squares 0-8
     */
    fun calculateHash(board: Array<CharArray>, redGo: Boolean): Long {
        var hash: Long = 0
        for (fenRank in 0..9) {
            val pkRank = 9 - fenRank
            for (col in 0..8) {
                val piece = board[fenRank][col]
                if (piece != ' ') {
                    val pc = pieceIndex(piece)
                    if (pc in 1..15) {
                        val sq = pkRank * 9 + col
                        hash = hash xor psq[pc][sq]
                    }
                }
            }
        }
        if (!redGo) {
            hash = hash xor SIDE_KEY
        }
        return hash
    }

    /**
     * 将 OBK 的 vmove 值解码为 UCCI 着法字符串 (如 "b0e2")
     * 尝试多种编码方式
     */
    fun decodeMove(vmove: Int): String? {
        // 方式1: (from << 7) | to, 7位每坐标 (Pikafish 内部编码)
        val f1 = (vmove shr 7) and 0x7F
        val t1 = vmove and 0x7F
        if (f1 in 0..89 && t1 in 0..89) {
            return sqToUcci(f1) + sqToUcci(t1)
        }

        // 方式2: (to << 7) | from (反序)
        val t2 = (vmove shr 7) and 0x7F
        val f2 = vmove and 0x7F
        if (f2 in 0..89 && t2 in 0..89) {
            return sqToUcci(f2) + sqToUcci(t2)
        }

        // 方式3: from * 90 + to (兵河五四常见编码)
        val f3 = vmove / 90
        val t3 = vmove % 90
        if (f3 in 0..89 && t3 in 0..89) {
            return sqToUcci(f3) + sqToUcci(t3)
        }

        // 方式4: from * 256 + to
        val f4 = vmove shr 8
        val t4 = vmove and 0xFF
        if (f4 in 0..89 && t4 in 0..89) {
            return sqToUcci(f4) + sqToUcci(t4)
        }

        // 方式5: 4位行+4位列 编码 (fromRow, fromCol, toRow, toCol 各4位)
        val fr = (vmove shr 12) and 0xF
        val fc = (vmove shr 8) and 0xF
        val tr = (vmove shr 4) and 0xF
        val tc = vmove and 0xF
        if (fr in 0..9 && fc in 0..8 && tr in 0..9 && tc in 0..8) {
            val from = fr * 9 + fc
            val to = tr * 9 + tc
            if (from in 0..89 && to in 0..89) {
                return sqToUcci(from) + sqToUcci(to)
            }
        }

        return null
    }

    /** 位置索引 (0-89) → UCCI 坐标 (如 "a0".."i9") */
    fun sqToUcci(sq: Int): String {
        val col = sq % 9
        val row = sq / 9
        return "${'a' + col}$row"
    }
}
