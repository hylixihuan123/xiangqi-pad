package com.sojourners.xiangqi.model

/**
 * 棋子表示: 大写字母=红方, 小写字母=黑方
 * r=车 n=马 b=象 a=士 k=将 c=炮 p=卒
 */
object Piece {
    const val EMPTY = ' '

    // 黑方棋子
    const val BLACK_ROOK = 'r'
    const val BLACK_KNIGHT = 'n'
    const val BLACK_ELEPHANT = 'b'
    const val BLACK_ADVISOR = 'a'
    const val BLACK_KING = 'k'
    const val BLACK_CANNON = 'c'
    const val BLACK_PAWN = 'p'

    // 红方棋子
    const val RED_ROOK = 'R'
    const val RED_KNIGHT = 'N'
    const val RED_ELEPHANT = 'B'
    const val RED_ADVISOR = 'A'
    const val RED_KING = 'K'
    const val RED_CANNON = 'C'
    const val RED_PAWN = 'P'

    /** 棋子中文名映射 */
    val CN_NAMES = mapOf(
        'r' to "车", 'R' to "车",
        'n' to "马", 'N' to "马",
        'b' to "象", 'B' to "相",
        'a' to "士", 'A' to "仕",
        'k' to "将", 'K' to "帅",
        'c' to "炮", 'C' to "炮",
        'p' to "卒", 'P' to "兵"
    )

    /** 棋子价值(用于评估) */
    val VALUES = mapOf(
        'k' to 10000, 'K' to 10000,
        'r' to 600, 'R' to 600,
        'c' to 300, 'C' to 300,
        'n' to 300, 'N' to 300,
        'b' to 120, 'B' to 120,
        'a' to 120, 'A' to 120,
        'p' to 30, 'P' to 30
    )

    fun isRed(piece: Char): Boolean = piece in 'A'..'Z'
    fun isBlack(piece: Char): Boolean = piece in 'a'..'z'
    fun sameSide(a: Char, b: Char): Boolean = isRed(a) == isRed(b)
    fun cnName(piece: Char): String = CN_NAMES[piece] ?: ""

    /** 棋子转换为 UCCI notation（用于皮肤文件名匹配） */
    fun toUcci(piece: Char): String {
        val prefix = if (isRed(piece)) "w" else "b"
        val suffix = when (piece.lowercaseChar()) {
            'k' -> "k"  // 将/帅
            'a' -> "a"  // 士/仕
            'b' -> "b"  // 象/相
            'r' -> "r"  // 车
            'n' -> "n"  // 马
            'c' -> "c"  // 炮
            'p' -> "p"  // 卒/兵
            else -> ""
        }
        return "$prefix$suffix"
    }
}
