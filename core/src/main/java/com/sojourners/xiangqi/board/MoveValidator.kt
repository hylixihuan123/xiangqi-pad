package com.sojourners.xiangqi.board

import com.sojourners.xiangqi.model.Piece
import kotlin.math.abs

/**
 * 着法合法性验证
 * board[row][col], row 0-9 (上到下), col 0-8 (左到右)
 */
object MoveValidator {

    /** 检查从 (r1,c1) 走到 (r2,c2) 是否合法(不考虑将军) */
    fun isValidMove(board: Array<CharArray>, r1: Int, c1: Int, r2: Int, c2: Int): Boolean {
        val piece = board[r1][c1]
        if (piece == Piece.EMPTY) return false
        // 目标位置不能是同色棋子
        if (board[r2][c2] != Piece.EMPTY && Piece.sameSide(piece, board[r2][c2])) return false

        return when (piece.lowercaseChar()) {
            'r' -> isValidRook(board, r1, c1, r2, c2)
            'n' -> isValidKnight(board, r1, c1, r2, c2)
            'b' -> isValidElephant(board, r1, c1, r2, c2, Piece.isRed(piece))
            'a' -> isValidAdvisor(r1, c1, r2, c2, Piece.isRed(piece))
            'k' -> isValidKing(r1, c1, r2, c2)
            'c' -> isValidCannon(board, r1, c1, r2, c2)
            'p' -> isValidPawn(r1, c1, r2, c2, Piece.isRed(piece))
            else -> false
        }
    }

    // ─── 各棋子规则 ───

    private fun isValidRook(board: Array<CharArray>, r1: Int, c1: Int, r2: Int, c2: Int): Boolean {
        if (r1 != r2 && c1 != c2) return false
        return isLineClear(board, r1, c1, r2, c2)
    }

    private fun isValidKnight(board: Array<CharArray>, r1: Int, c1: Int, r2: Int, c2: Int): Boolean {
        val dr = abs(r1 - r2)
        val dc = abs(c1 - c2)
        if (!(dr == 1 && dc == 2 || dr == 2 && dc == 1)) return false
        // 检查别马脚
        val blockR = if (dr == 2) (r1 + r2) / 2 else r1
        val blockC = if (dc == 2) (c1 + c2) / 2 else c1
        return board[blockR][blockC] == Piece.EMPTY
    }

    private fun isValidElephant(board: Array<CharArray>, r1: Int, c1: Int, r2: Int, c2: Int, isRed: Boolean): Boolean {
        // 不能过河
        if (isRed && r2 < 5 || !isRed && r2 > 4) return false
        if (abs(r1 - r2) != 2 || abs(c1 - c2) != 2) return false
        // 检查塞象眼
        val eyeR = (r1 + r2) / 2
        val eyeC = (c1 + c2) / 2
        return board[eyeR][eyeC] == Piece.EMPTY
    }

    private fun isValidAdvisor(r1: Int, c1: Int, r2: Int, c2: Int, isRed: Boolean): Boolean {
        if (c2 !in 3..5) return false
        if (isRed && r2 !in 7..9 || !isRed && r2 !in 0..2) return false
        return abs(r1 - r2) == 1 && abs(c1 - c2) == 1
    }

    private fun isValidKing(r1: Int, c1: Int, r2: Int, c2: Int): Boolean {
        if (c2 !in 3..5) return false
        if (r2 !in 0..2 && r2 !in 7..9) return false
        return (abs(r1 - r2) == 1 && c1 == c2) || (r1 == r2 && abs(c1 - c2) == 1)
    }

    private fun isValidCannon(board: Array<CharArray>, r1: Int, c1: Int, r2: Int, c2: Int): Boolean {
        if (r1 != r2 && c1 != c2) return false
        val piecesBetween = countPiecesBetween(board, r1, c1, r2, c2)
        return if (board[r2][c2] == Piece.EMPTY) piecesBetween == 0 else piecesBetween == 1
    }

    private fun isValidPawn(r1: Int, c1: Int, r2: Int, c2: Int, isRed: Boolean): Boolean {
        if (isRed) {
            // 红兵: 未过河只能前进(向上row减小), 过河可以左右
            if (r1 >= 5) {
                return c1 == c2 && r1 - r2 == 1
            } else {
                return (c1 == c2 && r1 - r2 == 1) || (r1 == r2 && abs(c1 - c2) == 1)
            }
        } else {
            // 黑卒: 未过河只能前进(向下row增大), 过河可以左右
            if (r1 <= 4) {
                return c1 == c2 && r2 - r1 == 1
            } else {
                return (c1 == c2 && r2 - r1 == 1) || (r1 == r2 && abs(c1 - c2) == 1)
            }
        }
    }

    // ─── 辅助 ───

    private fun isLineClear(board: Array<CharArray>, r1: Int, c1: Int, r2: Int, c2: Int): Boolean {
        return countPiecesBetween(board, r1, c1, r2, c2) == 0
    }

    private fun countPiecesBetween(board: Array<CharArray>, r1: Int, c1: Int, r2: Int, c2: Int): Int {
        var count = 0
        if (r1 == r2) {
            val from = minOf(c1, c2) + 1
            val to = maxOf(c1, c2) - 1
            for (c in from..to) {
                if (board[r1][c] != Piece.EMPTY) count++
            }
        } else if (c1 == c2) {
            val from = minOf(r1, r2) + 1
            val to = maxOf(r1, r2) - 1
            for (r in from..to) {
                if (board[r][c1] != Piece.EMPTY) count++
            }
        }
        return count
    }

    // ─── 将军检测 ───

    /** 判断某一方是否被将军 */
    fun isInCheck(board: Array<CharArray>, isRed: Boolean): Boolean {
        // 找王的位置
        val king = if (isRed) 'K' else 'k'
        var kr = -1; var kc = -1
        for (r in 0..9) {
            for (c in 0..8) {
                if (board[r][c] == king) { kr = r; kc = c; break }
            }
            if (kr != -1) break
        }
        if (kr == -1) return false

        // 检查对方所有棋子是否能攻击到王
        return isSquareAttacked(board, kr, kc, !isRed)
    }

    /** 判断位置(r,c)是否被 colorSide 方攻击 */
    fun isSquareAttacked(board: Array<CharArray>, r: Int, c: Int, byRed: Boolean): Boolean {
        // 车/将 (直线上)
        val rookLike = if (byRed) charArrayOf('R', 'K') else charArrayOf('r', 'k')
        // 炮
        val cannon = if (byRed) 'C' else 'c'
        // 马
        val knight = if (byRed) 'N' else 'n'
        // 兵
        val pawn = if (byRed) 'P' else 'p'

        // 检查四个方向的直线攻击(车、将、炮)
        // 上
        var foundPiece = false
        for (i in r - 1 downTo 0) {
            val p = board[i][c]
            if (!foundPiece) {
                if (p in rookLike) return true
                if (p != Piece.EMPTY) foundPiece = true
            } else {
                if (p == cannon) return true
                if (p != Piece.EMPTY) break
            }
        }
        // 下
        foundPiece = false
        for (i in r + 1..9) {
            val p = board[i][c]
            if (!foundPiece) {
                if (p in rookLike) return true
                if (p != Piece.EMPTY) foundPiece = true
            } else {
                if (p == cannon) return true
                if (p != Piece.EMPTY) break
            }
        }
        // 左
        foundPiece = false
        for (j in c - 1 downTo 0) {
            val p = board[r][j]
            if (!foundPiece) {
                if (p in rookLike) return true
                if (p != Piece.EMPTY) foundPiece = true
            } else {
                if (p == cannon) return true
                if (p != Piece.EMPTY) break
            }
        }
        // 右
        foundPiece = false
        for (j in c + 1..8) {
            val p = board[r][j]
            if (!foundPiece) {
                if (p in rookLike) return true
                if (p != Piece.EMPTY) foundPiece = true
            } else {
                if (p == cannon) return true
                if (p != Piece.EMPTY) break
            }
        }

        // 检查马
        val knightMoves = arrayOf(-2 to -1, -2 to 1, -1 to -2, 1 to -2, 2 to -1, 2 to 1, -1 to 2, 1 to 2)
        // 马腿位置相对于马（攻击者）的位置，而不是相对于被攻击位置
        val legBlocks = arrayOf(1 to 0, 1 to 0, 0 to 1, 0 to 1, -1 to 0, -1 to 0, 0 to -1, 0 to -1)
        for (k in knightMoves.indices) {
            val nr = r + knightMoves[k].first
            val nc = c + knightMoves[k].second
            if (nr in 0..9 && nc in 0..8 && board[nr][nc] == knight) {
                val lr = nr + legBlocks[k].first
                val lc = nc + legBlocks[k].second
                if (board[lr][lc] == Piece.EMPTY) return true
            }
        }

        // 检查兵
        if (byRed) {
            if (r + 1 <= 9 && board[r + 1][c] == pawn) return true  // 红兵向上攻击
            if (r <= 4 && c - 1 >= 0 && board[r][c - 1] == pawn) return true
            if (r <= 4 && c + 1 <= 8 && board[r][c + 1] == pawn) return true
        } else {
            if (r - 1 >= 0 && board[r - 1][c] == pawn) return true  // 黑卒向下攻击
            if (r >= 5 && c - 1 >= 0 && board[r][c - 1] == pawn) return true
            if (r >= 5 && c + 1 <= 8 && board[r][c + 1] == pawn) return true
        }

        // 检查对面将(飞将)
        val enemyKing = if (byRed) 'K' else 'k'
        for (i in r - 1 downTo 0) {
            if (board[i][c] == enemyKing) return true
            if (board[i][c] != Piece.EMPTY) break
        }
        for (i in r + 1..9) {
            if (board[i][c] == enemyKing) return true
            if (board[i][c] != Piece.EMPTY) break
        }

        return false
    }

    /** 走某步棋后是否仍然被将军 */
    fun wouldBeInCheck(board: Array<CharArray>, r1: Int, c1: Int, r2: Int, c2: Int, isRed: Boolean): Boolean {
        val captured = board[r2][c2]
        board[r2][c2] = board[r1][c1]
        board[r1][c1] = Piece.EMPTY
        val inCheck = isInCheck(board, isRed)
        board[r1][c1] = board[r2][c2]
        board[r2][c2] = captured
        return inCheck
    }

    /** 判断是否被将死(无合法着法) */
    fun isCheckmate(board: Array<CharArray>, isRed: Boolean): Boolean {
        return generateLegalMoves(board, isRed).isEmpty()
    }

    /** 生成所有合法着法(排除走后自己被将军的着法) */
    fun generateLegalMoves(board: Array<CharArray>, isRed: Boolean): List<com.sojourners.xiangqi.model.Move> {
        val moves = mutableListOf<com.sojourners.xiangqi.model.Move>()
        for (r in 0..9) {
            for (c in 0..8) {
                val piece = board[r][c]
                if (piece == Piece.EMPTY) continue
                if (Piece.isRed(piece) != isRed) continue

                // 生成该棋子的所有可能目标
                val targets = getPossibleMoves(board, r, c, piece)
                for ((tr, tc) in targets) {
                    if (isValidMove(board, r, c, tr, tc) && !wouldBeInCheck(board, r, c, tr, tc, isRed)) {
                        moves.add(com.sojourners.xiangqi.model.Move(
                            com.sojourners.xiangqi.model.Position(r, c),
                            com.sojourners.xiangqi.model.Position(tr, tc),
                            piece,
                            board[tr][tc]
                        ))
                    }
                }
            }
        }
        return moves
    }

    private fun getPossibleMoves(board: Array<CharArray>, r: Int, c: Int, piece: Char): List<Pair<Int, Int>> {
        val targets = mutableListOf<Pair<Int, Int>>()
        val isRed = Piece.isRed(piece)

        when (piece.lowercaseChar()) {
            'r' -> {
                for (i in r - 1 downTo 0) { targets.add(i to c); if (board[i][c] != Piece.EMPTY) break }
                for (i in r + 1..9) { targets.add(i to c); if (board[i][c] != Piece.EMPTY) break }
                for (j in c - 1 downTo 0) { targets.add(r to j); if (board[r][j] != Piece.EMPTY) break }
                for (j in c + 1..8) { targets.add(r to j); if (board[r][j] != Piece.EMPTY) break }
            }
            'n' -> {
                val knightMoves = arrayOf(-2 to -1, -2 to 1, -1 to -2, 1 to -2, 2 to -1, 2 to 1, -1 to 2, 1 to 2)
                for ((dr, dc) in knightMoves) {
                    val nr = r + dr; val nc = c + dc
                    if (nr in 0..9 && nc in 0..8) targets.add(nr to nc)
                }
            }
            'b' -> {
                val dirs = arrayOf(-2 to -2, -2 to 2, 2 to -2, 2 to 2)
                for ((dr, dc) in dirs) {
                    val nr = r + dr; val nc = c + dc
                    if (nr in 0..9 && nc in 0..8) targets.add(nr to nc)
                }
            }
            'a' -> {
                val dirs = arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
                for ((dr, dc) in dirs) {
                    val nr = r + dr; val nc = c + dc
                    if (nr in 0..9 && nc in 0..8) targets.add(nr to nc)
                }
            }
            'k' -> {
                val dirs = arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
                for ((dr, dc) in dirs) {
                    val nr = r + dr; val nc = c + dc
                    if (nr in 0..9 && nc in 0..8) targets.add(nr to nc)
                }
            }
            'c' -> {
                // 炮的着法与车类似, 但不吃子时不能跳过棋子
                for (i in r - 1 downTo 0) { targets.add(i to c) }
                for (i in r + 1..9) { targets.add(i to c) }
                for (j in c - 1 downTo 0) { targets.add(r to j) }
                for (j in c + 1..8) { targets.add(r to j) }
            }
            'p' -> {
                if (isRed) {
                    if (r - 1 >= 0) targets.add(r - 1 to c)
                    if (r < 5) { if (c - 1 >= 0) targets.add(r to c - 1); if (c + 1 <= 8) targets.add(r to c + 1) }
                } else {
                    if (r + 1 <= 9) targets.add(r + 1 to c)
                    if (r > 4) { if (c - 1 >= 0) targets.add(r to c - 1); if (c + 1 <= 8) targets.add(r to c + 1) }
                }
            }
        }
        return targets
    }
}
