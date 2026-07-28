package com.sojourners.xiangqi.recognition

import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.MoveGenerator
import com.sojourners.xiangqi.model.Position

/**
 * 棋盘增量差异检测器。
 *
 * 比较连续两帧识别出的棋盘，推断对手走了哪步棋。
 * 包含多帧确认机制，防止识别噪声导致误判。
 */
class BoardDiffDetector {

    /** 多帧确认：连续多少帧识别到同一着法才采纳（1=立即确认，配合2秒截图间隔） */
    private val confirmFrames = 1

    private var pendingMove: Move? = null
    private var pendingCount = 0

    /**
     * 比较两个棋盘，检测着法（带多帧确认）。
     *
     * @param prevBoard 上一帧棋盘
     * @param curBoard 当前帧棋盘
     * @return 确认的着法，null 表示无变化或尚未确认
     */
    fun detectMove(prevBoard: Array<CharArray>, curBoard: Array<CharArray>): Move? {
        val move = findSingleMove(prevBoard, curBoard)

        if (move == null) {
            pendingMove = null
            pendingCount = 0
            return null
        }

        // 多帧确认：同一着法连续出现 confirmFrames 次才采纳
        if (move == pendingMove) {
            pendingCount++
            if (pendingCount >= confirmFrames) {
                pendingMove = null
                pendingCount = 0
                return move
            }
        } else {
            pendingMove = move
            pendingCount = 1
        }
        return null
    }

    /** 重置多帧确认状态 */
    fun reset() {
        pendingMove = null
        pendingCount = 0
    }

    /**
     * 单帧着法检测 —— 从两帧棋盘差异中推断一步棋。
     *
     * 算法：
     * 1. 遍历 90 个格子，找到所有变化的位置
     * 2. 正常走子（含吃子）：恰好 2 个格子变化 — from 位棋子消失，to 位出现棋子
     * 3. 用着法生成器验证合法性
     */
    private fun findSingleMove(prevBoard: Array<CharArray>, curBoard: Array<CharArray>): Move? {
        val diffs = mutableListOf<BoardDiff>()

        for (r in 0 until 10) {
            for (c in 0 until 9) {
                val before = prevBoard[r][c]
                val after = curBoard[r][c]
                if (before != after) {
                    diffs.add(BoardDiff(Position(r, c), before, after))
                }
            }
        }

        // 无变化或变化太多 → 无法判断
        if (diffs.isEmpty() || diffs.size > 4) return null

        // 分类：消失的格子和出现的格子
        val disappeared = diffs.filter { it.before != ' ' && it.after == ' ' }
        val appeared = diffs.filter { it.before == ' ' && it.after != ' ' }

        // 正常走子：1个消失 + 1个出现
        if (disappeared.size == 1 && appeared.size == 1) {
            val fromDiff = disappeared[0]
            val toDiff = appeared[0]
            val movedPiece = toDiff.after
            val capturedPiece = fromDiff.before

            val move = Move(
                from = fromDiff.pos,
                to = toDiff.pos,
                piece = movedPiece,
                captured = if (capturedPiece != movedPiece) capturedPiece else ' '
            )

            // 用着法生成器验证合法性
            val isRed = movedPiece.isUpperCase()
            val legalMoves = MoveGenerator.generateLegalMoves(prevBoard, isRed)
            val simplified = Move(move.from, move.to, ' ', ' ')

            return if (legalMoves.any { it.from == simplified.from && it.to == simplified.to }) {
                move
            } else {
                null // 不合法着法 → 识别噪声
            }
        }

        // 特殊：2个消失 + 2个出现（可能是连续的吃子或识别噪声）
        // 暂不处理，直接当作不可靠帧
        return null
    }

    private data class BoardDiff(
        val pos: Position,
        val before: Char,
        val after: Char
    )
}
