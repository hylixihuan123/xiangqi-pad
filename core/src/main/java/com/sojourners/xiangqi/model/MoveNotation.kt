package com.sojourners.xiangqi.model

/**
 * 中文记谱法转换
 */
object MoveNotation {

    // 红方用中文数字，黑方用阿拉伯数字
    private val CN_NUM = mapOf(
        '0' to "零", '1' to "一", '2' to "二", '3' to "三",
        '4' to "四", '5' to "五", '6' to "六", '7' to "七", '8' to "八", '9' to "九"
    )
    private val AR_NUM = mapOf(
        '0' to "0", '1' to "1", '2' to "2", '3' to "3",
        '4' to "4", '5' to "5", '6' to "6", '7' to "7", '8' to "8", '9' to "9"
    )

    /** 中文序数：用于 4/5 个兵同列时的"一二三四五" */
    private val CN_ORDINAL = listOf("一", "二", "三", "四", "五")

    private fun numChar(c: Char, isRed: Boolean) = if (isRed) CN_NUM[c] ?: c.toString() else AR_NUM[c] ?: c.toString()

    /** 生成简单的 UCCI 格式记谱 */
    fun toUcci(board: BoardState, move: Move): String = move.toUcci()

    /** 生成中文记谱(红方用中文数字，黑方用阿拉伯数字) */
    fun toChinese(board: BoardState, move: Move): String {
        // 优先用 move.piece；若为空则从棋盘推断
        var piece = move.piece
        if (piece == Piece.EMPTY) {
            piece = board.board[move.from.row][move.from.col]
        }
        val isRed = Piece.isRed(piece)
        val name = Piece.cnName(piece)
        val fromCol = move.from.col
        val toCol = move.to.col
        val fromRow = move.from.row
        val toRow = move.to.row

        val sb = StringBuilder()

        // 同列同色同种棋子检测，决定是否需要前缀（前/后/中/一/二...）
        val prefix = computeAmbiguityPrefix(board, move.from.row, fromCol, piece, isRed)
        sb.append(prefix)
        sb.append(name)

        if (prefix.isEmpty()) {
            // 起始列号(红方从右数: 九…一, 黑方从左数: 1…9)
            val fromColNum = if (isRed) 9 - fromCol else fromCol + 1
            sb.append(numChar('0' + fromColNum, isRed))
        }

        // 动作: 进/退/平
        if (fromRow == toRow) {
            sb.append("平")
            val toColNum = if (isRed) 9 - toCol else toCol + 1
            sb.append(numChar('0' + toColNum, isRed))
        } else {
            val forward = if (isRed) fromRow > toRow else fromRow < toRow
            sb.append(if (forward) "进" else "退")
            if (fromCol == toCol) {
                // 直线前进/后退, 显示格数
                val dist = kotlin.math.abs(fromRow - toRow)
                sb.append(numChar('0' + dist, isRed))
            } else {
                // 斜走, 显示目标列
                val toColNum = if (isRed) 9 - toCol else toCol + 1
                sb.append(numChar('0' + toColNum, isRed))
            }
        }

        return sb.toString()
    }

    /**
     * 计算同列同色同种棋子歧义前缀。
     * - 1 个: 空字符串
     * - 2 个: "前"/"后"
     * - 3 个: "前"/"中"/"后"
     * - 4-5 个: "一"/"二"/"三"/"四"/"五"（仅兵/卒会出现）
     *
     * 红方在下方（row 大为"前"/"一"），黑方在上方（row 小为"前"/"一"）
     */
    private fun computeAmbiguityPrefix(
        board: BoardState,
        fromRow: Int,
        fromCol: Int,
        piece: Char,
        isRed: Boolean
    ): String {
        val samePieces = mutableListOf<Int>()  // 同列同色同种棋子的 row 列表
        for (r in 0..9) {
            val p = board.board[r][fromCol]
            if (p == Piece.EMPTY) continue
            if (p != piece) continue  // 同色同种（大小写一致）
            samePieces.add(r)
        }
        if (samePieces.size <= 1) return ""

        // 排序：红方 row 小→大（row 小=靠近对方=前），黑方 row 大→小（row 大=靠近对方=前）
        // 统一规则：sorted 第一个 = "前"（靠近对方），sorted 最后一个 = "后"（远离对方）
        val sorted = if (isRed) {
            samePieces.sorted()
        } else {
            samePieces.sortedDescending()
        }
        val idx = sorted.indexOf(fromRow)
        if (idx < 0) return ""

        // "前"/"一" = sorted 第一个（靠近对方），"后"/"五" = sorted 最后一个（远离对方）
        return when (sorted.size) {
            2 -> if (idx == 0) "前" else "后"
            3 -> when (idx) {
                0 -> "前"
                1 -> "中"
                else -> "后"
            }
            else -> {
                // 4-5 个：靠近对方为"一"，远离对方为"五"
                // idx=0 → "一"，idx=1 → "二"...
                CN_ORDINAL.getOrElse(idx) { "" }
            }
        }
    }
}
