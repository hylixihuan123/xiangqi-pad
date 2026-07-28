package com.sojourners.xiangqi.model

/**
 * 棋盘坐标 (row, col) = (行, 列)
 * row: 0-9 (黑方底线到红方底线)
 * col: 0-8 (左到右)
 */
data class Position(val row: Int, val col: Int) {
    companion object {
        val INVALID = Position(-1, -1)
    }

    fun isValid(): Boolean = row in 0..9 && col in 0..8

    operator fun plus(other: Position) = Position(row + other.row, col + other.col)
    operator fun minus(other: Position) = Position(row - other.row, col - other.col)
}
