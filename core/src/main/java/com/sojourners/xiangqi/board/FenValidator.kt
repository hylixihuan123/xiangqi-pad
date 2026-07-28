package com.sojourners.xiangqi.board

/**
 * FEN 盘面合法性校验
 * 只校验棋子位置是否合理，不限制棋子总数（兼容残局）
 */
object FenValidator {

    // ── 红方九宫位置（行7-9, 列3-5） ──
    private val redPalace: Set<Long> = buildSet {
        for (r in 7..9) for (c in 3..5) add(pack(r, c))
    }

    // ── 黑方九宫位置（行0-2, 列3-5） ──
    private val blackPalace: Set<Long> = buildSet {
        for (r in 0..2) for (c in 3..5) add(pack(r, c))
    }

    // ── 红相位置（己方半场 7 个固定点） ──
    private val redElephantPos: Set<Long> = setOf(
        pack(5, 2), pack(5, 6),
        pack(7, 0), pack(7, 4), pack(7, 8),
        pack(9, 2), pack(9, 6)
    )

    // ── 黑象位置（己方半场 7 个固定点） ──
    private val blackElephantPos: Set<Long> = setOf(
        pack(0, 2), pack(0, 6),
        pack(2, 0), pack(2, 4), pack(2, 8),
        pack(4, 2), pack(4, 6)
    )

    /** 每方各棋子数量上限 */
    private data class PieceLimits(
        var k: Int = 0, var a: Int = 0, var b: Int = 0,
        var r: Int = 0, var n: Int = 0, var c: Int = 0, var p: Int = 0
    )

    /**
     * 校验棋盘合法性
     * @return null 表示合法，非 null 为错误描述
     */
    fun validate(board: Array<CharArray>): String? {
        val red = PieceLimits()
        val black = PieceLimits()

        for (r in 0 until 10) {
            for (c in 0 until 9) {
                val piece = board[r][c]
                if (piece == ' ') continue
                val pos = pack(r, c)

                when (piece) {
                    'K' -> {
                        red.k++
                        if (pos !in redPalace) return "红帅位置错误 (${r},${c})"
                    }
                    'k' -> {
                        black.k++
                        if (pos !in blackPalace) return "黑将位置错误 (${r},${c})"
                    }
                    'A' -> {
                        red.a++
                        if (pos !in redPalace) return "红仕位置错误 (${r},${c})"
                    }
                    'a' -> {
                        black.a++
                        if (pos !in blackPalace) return "黑士位置错误 (${r},${c})"
                    }
                    'B' -> {
                        red.b++
                        if (pos !in redElephantPos) return "红相位置错误 (${r},${c})"
                    }
                    'b' -> {
                        black.b++
                        if (pos !in blackElephantPos) return "黑象位置错误 (${r},${c})"
                    }
                    'R' -> red.r++
                    'r' -> black.r++
                    'N' -> red.n++
                    'n' -> black.n++
                    'C' -> red.c++
                    'c' -> black.c++
                    'P' -> red.p++
                    'p' -> black.p++
                    else -> return "非法棋子字符: $piece"
                }
            }
        }

        // 每方有且仅有一个帅/将
        if (red.k == 0) return "缺少红帅"
        if (red.k > 1) return "红帅重复(${red.k}个)"
        if (black.k == 0) return "缺少黑将"
        if (black.k > 1) return "黑将重复(${black.k}个)"

        // 各棋子数量上限
        if (red.a > 2) return "红仕超限(${red.a})"
        if (black.a > 2) return "黑士超限(${black.a})"
        if (red.b > 2) return "红相超限(${red.b})"
        if (black.b > 2) return "黑象超限(${black.b})"
        if (red.r > 2) return "红车超限(${red.r})"
        if (black.r > 2) return "黑车超限(${black.r})"
        if (red.n > 2) return "红马超限(${red.n})"
        if (black.n > 2) return "黑马超限(${black.n})"
        if (red.c > 2) return "红炮超限(${red.c})"
        if (black.c > 2) return "黑炮超限(${black.c})"
        if (red.p > 5) return "红兵超限(${red.p})"
        if (black.p > 5) return "黑卒超限(${black.p})"

        return null // 合法
    }

    /** (row, col) 压缩为单个 Long */
    private fun pack(row: Int, col: Int): Long = (row.toLong() shl 32) or col.toLong()
}
