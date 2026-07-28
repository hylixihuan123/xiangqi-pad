package com.sojourners.xiangqi.book

/**
 * 象眼 (ElephantEye) 引擎的 Zobrist 哈希算法 (64位)
 * 用于查询 Binghe Wusi 兵河五四 OBK 格式开局库
 *
 * 象眼使用 16×16 坐标系统 (256格)，棋盘有效区域为 row∈[3,12], col∈[3,11]
 * FEN row 0 (黑方底线) → 象眼 row 3
 * FEN row 9 (红方底线) → 象眼 row 12
 *
 * PRNG: RC4 stream cipher with InitZero()
 * 每把密钥生成: dwKey.NextLong() + dwLock0.NextLong() + dwLock1.NextLong()
 * OBK vkey 64位 = (dwLock0 << 32) | dwKey
 *
 * 棋子迭代顺序 (14种): KABNRCP (红) + KABNRCP (黑)
 */
object ElephantEyeHash {

    // ─── RC4 PRNG (象眼标准实现) ───

    private class RC4Zero {
        private val s = IntArray(256) { it }
        private var x = 0
        private var y = 0

        init {
            val key = ByteArray(4) // InitZero: 4字节全零密钥
            var j = 0
            for (i in 0 until 256) {
                j = (j + s[i] + key[i % 4]) and 0xFF
                val tmp = s[i]; s[i] = s[j]; s[j] = tmp
            }
        }

        fun nextLong(): Int {
            x = (x + 1) and 0xFF
            y = (y + s[x]) and 0xFF
            val tmp = s[x]; s[x] = s[y]; s[y] = tmp
            val b0 = s[(s[x] + s[y]) and 0xFF]
            x = (x + 1) and 0xFF
            y = (y + s[x]) and 0xFF
            val tmp2 = s[x]; s[x] = s[y]; s[y] = tmp2
            val b1 = s[(s[x] + s[y]) and 0xFF]
            x = (x + 1) and 0xFF
            y = (y + s[x]) and 0xFF
            val tmp3 = s[x]; s[x] = s[y]; s[y] = tmp3
            val b2 = s[(s[x] + s[y]) and 0xFF]
            x = (x + 1) and 0xFF
            y = (y + s[x]) and 0xFF
            val tmp4 = s[x]; s[x] = s[y]; s[y] = tmp4
            val b3 = s[(s[x] + s[y]) and 0xFF]
            return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        }
    }

    /** 调试: 获取 RC4 前 N 个 NextLong 值 (用于与 Python 对比) */
    fun debugRc4FirstValues(count: Int = 10): String {
        val sb = StringBuilder()
        val rc4 = RC4Zero()
        sb.appendLine("RC4前${count}个NextLong:")
        for (i in 0 until count) {
            val v = rc4.nextLong()
            sb.appendLine("  [$i] 0x${v.toUInt().toString(16).padStart(8, '0').uppercase()} (signed: $v)")
        }
        return sb.toString()
    }

    /** 调试: 获取 SIDE_KEY 和 Zobrist 表的前几个值 */
    fun debugZobristSample(): String {
        val sb = StringBuilder()
        val rc4 = RC4Zero()
        val sk0 = rc4.nextLong(); val sk1 = rc4.nextLong(); val sk2 = rc4.nextLong()
        sb.appendLine("SIDE_KEY: dwKey=0x${sk0.toUInt().toString(16).padStart(8,'0')} dwLock0=0x${sk1.toUInt().toString(16).padStart(8,'0')} dwLock1=0x${sk2.toUInt().toString(16).padStart(8,'0')}")
        sb.appendLine("Zobrist[0][0..3]:")
        for (sq in 0..3) {
            val k = rc4.nextLong(); val l0 = rc4.nextLong(); val l1 = rc4.nextLong()
            sb.appendLine("  sq=$sq: dwKey=0x${k.toUInt().toString(16).padStart(8,'0')} dwLock0=0x${l0.toUInt().toString(16).padStart(8,'0')} dwLock1=0x${l1.toUInt().toString(16).padStart(8,'0')}")
        }
        return sb.toString()
    }

    /**
     * Zobrist 表: psqFields[14][256] (14种棋子 × 256个16×16格)
     * 保留三个独立32位字段, 支持多种 vkey 组合
     */
    private val psqFields: Array<Array<ZobristFields>> by lazy { tableFieldData }
    private var tableFieldData: Array<Array<ZobristFields>> = arrayOf()

    /** 行棋方密钥的三个字段 */
    private val sideFields: ZobristFields by lazy { sideFieldData }
    private var sideFieldData: ZobristFields = ZobristFields(0, 0, 0)

    // 从同一个 RC4 实例生成全部密钥 (象眼: SIDE_KEY 先, 再棋子密钥)
    init {
        val rc4 = RC4Zero()

        // 1. SIDE_KEY (zobrPlayer.InitRC4)
        val skDwKey = rc4.nextLong()
        val skDwLock0 = rc4.nextLong()
        val skDwLock1 = rc4.nextLong()
        sideFieldData = ZobristFields(skDwKey, skDwLock0, skDwLock1)

        // 2. 棋子/位置密钥 (zobrTable[14][256])
        val table = Array(14) { Array(256) { ZobristFields(0, 0, 0) } }
        for (i in 0 until 14) {
            for (j in 0 until 256) {
                table[i][j] = ZobristFields(rc4.nextLong(), rc4.nextLong(), rc4.nextLong())
            }
        }
        tableFieldData = table
    }

    // ─── 棋盘坐标映射 ───

    /** 象眼 16×16 坐标: sq16 = ((fenRow + 3) << 4) | (fenCol + 3) */
    private fun boardToSq16(fenRow: Int, fenCol: Int): Int {
        return ((fenRow + 3) shl 4) or (fenCol + 3)
    }

    /** 象眼棋子表索引: 红方 0-6 (KABNRCP), 黑方 7-13 (KABNRCP) */
    private fun eeTableIndex(piece: Char): Int = when (piece) {
        'K' -> 0;  'k' -> 7
        'A' -> 1;  'a' -> 8
        'B' -> 2;  'b' -> 9
        'N' -> 3;  'n' -> 10
        'R' -> 4;  'r' -> 11
        'C' -> 5;  'c' -> 12
        'P' -> 6;  'p' -> 13
        else -> -1
    }

    /** 返回 hash 的三个32位原始字段 (用于尝试不同vkey组合) */
    data class ZobristFields(val dwKey: Int, val dwLock0: Int, val dwLock1: Int)

    // ─── 公开 API ───

    /**
     * 计算局面 Zobrist 哈希值 (64位)
     * board: 10×9 数组, 大写=红方, 小写=黑方, 空格=空
     * 象眼行 = fenRow + 3 (FEN row 0 黑方底线 → 象眼 row 3)
     */
    fun calculateHash(board: Array<CharArray>, redGo: Boolean): Long {
        return calculateHashImpl(board, redGo, reverseRow = false).toLong()
    }

    /** 返回三个32位原始Zobrist字段，便于尝试不同vkey组合 */
    fun calculateFields(board: Array<CharArray>, redGo: Boolean): ZobristFields {
        return calculateHashImpl(board, redGo, reverseRow = false)
    }

    /** 返回三个32位原始Zobrist字段 (反向行映射) */
    fun calculateFieldsReversed(board: Array<CharArray>, redGo: Boolean): ZobristFields {
        return calculateHashImpl(board, redGo, reverseRow = true)
    }

    private fun combine(dwHigh: Int, dwLow: Int): Long {
        return ((dwHigh.toLong() and 0xFFFFFFFFL) shl 32) or (dwLow.toLong() and 0xFFFFFFFFL)
    }

    /** 从Zobrist字段组合64位key的多种可能方式 */
    fun makeVkeys(fields: ZobristFields): List<Pair<String, Long>> {
        val k = fields.dwKey.toLong() and 0xFFFFFFFFL
        val l0 = fields.dwLock0.toLong() and 0xFFFFFFFFL
        val l1 = fields.dwLock1.toLong() and 0xFFFFFFFFL
        return listOf(
            "dwLock1|dwLock0" to combine(fields.dwLock1, fields.dwLock0),
            "dwLock0|dwLock1" to combine(fields.dwLock0, fields.dwLock1),
            "dwLock1|dwKey" to combine(fields.dwLock1, fields.dwKey),
            "dwKey|dwLock1" to combine(fields.dwKey, fields.dwLock1),
            "dwLock0|dwKey" to combine(fields.dwLock0, fields.dwKey),
            "dwKey|dwLock0" to combine(fields.dwKey, fields.dwLock0),
        )
    }

    /**
     * 反向行映射备选: 象眼行 = 12 - fenRow (FEN row 0 黑方底线 → 象眼 row 12)
     */
    fun calculateHashReversed(board: Array<CharArray>, redGo: Boolean): Long {
        return calculateHashImpl(board, redGo, reverseRow = true).toLong()
    }

    private fun ZobristFields.toLong(): Long = combine(dwLock1, dwLock0)

    private fun calculateHashImpl(board: Array<CharArray>, redGo: Boolean, reverseRow: Boolean): ZobristFields {
        var dwKey = 0
        var dwLock0 = 0
        var dwLock1 = 0
        for (fenRow in 0..9) {
            for (fenCol in 0..8) {
                val piece = board[fenRow][fenCol]
                if (piece != ' ') {
                    val idx = eeTableIndex(piece)
                    if (idx >= 0) {
                        val eeRow = if (reverseRow) 12 - fenRow else fenRow + 3
                        val sq16 = (eeRow shl 4) or (fenCol + 3)
                        val key = psqFields[idx][sq16]
                        dwKey = dwKey xor key.dwKey
                        dwLock0 = dwLock0 xor key.dwLock0
                        dwLock1 = dwLock1 xor key.dwLock1
                    }
                }
            }
        }
        if (!redGo) {
            dwKey = dwKey xor sideFields.dwKey
            dwLock0 = dwLock0 xor sideFields.dwLock0
            dwLock1 = dwLock1 xor sideFields.dwLock1
        }
        return ZobristFields(dwKey, dwLock0, dwLock1)
    }

    /**
     * 解码 OBK vmove → UCCI 着法
     * vmove 编码: (from_sq16 << 8) | to_sq16
     */
    fun decodeMove(vmove: Int): String? {
        val from16sq = (vmove shr 8) and 0xFF
        val to16sq = vmove and 0xFF

        val fromRow = from16sq shr 4
        val fromCol = from16sq and 0xF
        val toRow = to16sq shr 4
        val toCol = to16sq and 0xF

        if (fromRow !in 3..12 || fromCol !in 3..11 ||
            toRow !in 3..12 || toCol !in 3..11) return null

        // UCCI: 文件用 a-i, 行号 = 9 - (象眼行 - 3) = 12 - 象眼行
        val ucciFrom = "${'a' + (fromCol - 3)}${12 - fromRow}"
        val ucciTo = "${'a' + (toCol - 3)}${12 - toRow}"

        return ucciFrom + ucciTo
    }

    /**
     * 反向行映射解码: 象眼行 = 12 - fenRow 时, UCCI行 = 象眼行 - 3
     */
    fun decodeMoveReversed(vmove: Int): String? {
        val from16sq = (vmove shr 8) and 0xFF
        val to16sq = vmove and 0xFF

        val fromRow = from16sq shr 4
        val fromCol = from16sq and 0xF
        val toRow = to16sq shr 4
        val toCol = to16sq and 0xF

        if (fromRow !in 3..12 || fromCol !in 3..11 ||
            toRow !in 3..12 || toCol !in 3..11) return null

        val ucciFrom = "${'a' + (fromCol - 3)}${fromRow - 3}"
        val ucciTo = "${'a' + (toCol - 3)}${toRow - 3}"

        return ucciFrom + ucciTo
    }
}
