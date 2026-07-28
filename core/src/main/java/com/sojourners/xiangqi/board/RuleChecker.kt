package com.sojourners.xiangqi.board

import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.Piece

/**
 * 棋规检测器
 * 参考 Pikafish 源码的长将/长捉检测逻辑
 */
object RuleChecker {

    /**
     * 棋规类型
     */
    enum class RuleType {
        DEFAULT,    // 默认：不检测禁招
        CHINESE,    // 中国棋规：长将/长捉直接禁止
        ASIAN,      // 亚洲棋规：长将/长捉直接禁止
        TIANTIAN    // 天天棋规：长将6轮判负，长捉12轮判负
    }

    /**
     * 禁招检测结果
     */
    data class ForbiddenResult(
        val isForbidden: Boolean,
        val forbiddenType: String = "",  // "长将" / "长捉" / ""
        val cycleCount: Int = 0          // 循环轮数（天天棋规用）
    )

    /**
     * 检测着法是否违反棋规
     */
    fun checkForbidden(
        fenHistory: List<String>,
        currentFen: String,
        move: Move,
        ruleType: RuleType
    ): ForbiddenResult {
        if (ruleType == RuleType.DEFAULT) {
            return ForbiddenResult(false)
        }

        // 执行着法后的局面
        val boardState = BoardState.fromFen(currentFen)
        val newBoardState = boardState.makeMove(move)
        val newFen = newBoardState.toFen()

        // 1. 检测长将
        val longCheckResult = checkLongCheck(fenHistory, currentFen, newFen, newBoardState, ruleType)
        if (longCheckResult.isForbidden) {
            return longCheckResult
        }

        // 2. 检测长捉
        val longChaseResult = checkLongChase(fenHistory, currentFen, move, newBoardState, ruleType)
        if (longChaseResult.isForbidden) {
            return longChaseResult
        }

        return ForbiddenResult(false)
    }

    /**
     * 检测长将
     * 长将：连续将军，形成循环局面
     */
    private fun checkLongCheck(
        fenHistory: List<String>,
        currentFen: String,
        newFen: String,
        newBoardState: BoardState,
        ruleType: RuleType
    ): ForbiddenResult {
        // 走子后对方是否被将军
        val isCheckAfterMove = newBoardState.isInCheck()
        if (!isCheckAfterMove) {
            return ForbiddenResult(false)
        }

        // 检测是否有循环局面（相同FEN出现）
        val fullHistory = fenHistory + currentFen
        var cycleCount = 0
        val newBoardOnly = newFen.split(" ").first()
        for (fen in fullHistory) {
            val boardOnly = fen.split(" ").first()
            if (boardOnly == newBoardOnly) {
                cycleCount++
            }
        }

        if (cycleCount > 0) {
            return when (ruleType) {
                RuleType.CHINESE -> ForbiddenResult(true, "长将", cycleCount)
                RuleType.ASIAN -> ForbiddenResult(true, "长将", cycleCount)
                RuleType.TIANTIAN -> {
                    val actualCycle = cycleCount + 1
                    if (actualCycle >= 6) {
                        ForbiddenResult(true, "长将(>=6轮)", actualCycle)
                    } else {
                        ForbiddenResult(false, "", actualCycle)
                    }
                }
                RuleType.DEFAULT -> ForbiddenResult(false)
            }
        }

        return ForbiddenResult(false)
    }

    /**
     * 检测长捉
     * 参考 Pikafish 的 chased() 逻辑
     *
     * 规则：
     * 1. 将帅和兵卒可以合法长捉（不算违规）
     * 2. 马/炮攻击车 → 是捉
     * 3. 士/象攻击马/炮/车 → 是捉
     * 4. 其他情况需检查对方是否能合法回吃
     * 5. 互捉不算长捉
     */
    private fun checkLongChase(
        fenHistory: List<String>,
        currentFen: String,
        move: Move,
        newBoardState: BoardState,
        ruleType: RuleType
    ): ForbiddenResult {
        val board = newBoardState.board
        val isRedTurn = newBoardState.redGo  // 走子后轮到对方
        val attackerIsRed = !isRedTurn  // 刚走子的一方

        // 获取走子棋子类型（判断是否可以合法长捉）
        // 将帅和兵卒可以合法长捉，不算违规
        val movingPieceType = move.piece.lowercaseChar()
        if (movingPieceType == 'k' || movingPieceType == 'p') {
            return ForbiddenResult(false)  // 将帅和兵卒可以合法长捉
        }

        // 简化方案：检测当前局面是否存在捉关系，并检查历史循环
        val chasedInfo = calculateChasedInfo(board, attackerIsRed)

        if (chasedInfo.isEmpty()) {
            return ForbiddenResult(false)
        }

        // 检测历史循环
        val fullHistory = fenHistory + currentFen
        val newBoardOnly = newBoardState.toFen().split(" ").first()
        var chaseCycleCount = 0

        for (fen in fullHistory) {
            val boardOnly = fen.split(" ").first()
            if (boardOnly == newBoardOnly) {
                // 棋盘相同，且存在捉关系
                chaseCycleCount++
            }
        }

        if (chaseCycleCount > 0) {
            return when (ruleType) {
                RuleType.CHINESE -> ForbiddenResult(true, "长捉", chaseCycleCount)
                RuleType.ASIAN -> ForbiddenResult(true, "长捉", chaseCycleCount)
                RuleType.TIANTIAN -> {
                    val actualCycle = chaseCycleCount + 1
                    if (actualCycle >= 12) {
                        ForbiddenResult(true, "长捉(>=12轮)", actualCycle)
                    } else {
                        ForbiddenResult(false, "", actualCycle)
                    }
                }
                RuleType.DEFAULT -> ForbiddenResult(false)
            }
        }

        return ForbiddenResult(false)
    }

    /**
     * 计算被捉棋子信息（参考 Pikafish chased()）
     *
     * @param board 棋盘
     * @param attackerIsRed 攻击方是否为红方
     * @return 被捉棋子的ID集合（用棋子位置作为简单ID）
     */
    private fun calculateChasedInfo(board: Array<CharArray>, attackerIsRed: Boolean): Set<Int> {
        val chased = mutableSetOf<Int>()
        val targetIsRed = !attackerIsRed

        // 扫描所有攻击方棋子（不含将帅和兵卒）
        for (r in 0..9) {
            for (c in 0..8) {
                val piece = board[r][c]
                if (piece == Piece.EMPTY) continue
                if (Piece.isRed(piece) != attackerIsRed) continue

                val pieceType = piece.lowercaseChar()
                // 将帅和兵卒可以合法长捉，跳过
                if (pieceType == 'k' || pieceType == 'p') continue

                // 检查该棋子攻击的目标
                val targets = findAttackTargets(board, r, c, pieceType, attackerIsRed)
                for ((tr, tc) in targets) {
                    val targetPiece = board[tr][tc]
                    if (targetPiece == Piece.EMPTY) continue
                    if (Piece.isRed(targetPiece) != targetIsRed) continue
                    // 排除将帅（捉将帅不算长捉）
                    if (targetPiece.lowercaseChar() == 'k') continue

                    // 判断是否是真正的捉
                    if (isTrueChase(board, r, c, tr, tc, pieceType, targetPiece.lowercaseChar(), attackerIsRed)) {
                        chased.add(tr * 10 + tc)  // 用位置作为简单ID
                    }
                }
            }
        }

        return chased
    }

    /**
     * 判断是否是真正的捉（参考 Pikafish）
     *
     * 规则：
     * - 马/炮攻击车 → 是捉
     * - 士/象攻击马/炮/车 → 是捉
     * - 其他：检查对方是否能合法回吃
     */
    private fun isTrueChase(
        board: Array<CharArray>,
        fromR: Int, fromC: Int,
        toR: Int, toC: Int,
        attackerType: Char,
        targetType: Char,
        attackerIsRed: Boolean
    ): Boolean {
        // 马/炮攻击车 → 是捉
        if ((attackerType == 'n' || attackerType == 'c') && targetType == 'r') {
            return true
        }

        // 士/象攻击马/炮/车 → 是捉
        if ((attackerType == 'a' || attackerType == 'b') &&
            (targetType == 'n' || targetType == 'c' || targetType == 'r')) {
            return true
        }

        // 其他情况：检查对方是否能合法回吃
        // 简化：检查目标位置是否有己方棋子保护
        val targetIsRed = !attackerIsRed
        val hasProtection = hasLegalRecapture(board, toR, toC, targetIsRed)

        // 如果有保护（可以合法回吃），则不是真正的捉
        return !hasProtection
    }

    /**
     * 检查某位置是否有己方棋子可以合法回吃
     */
    private fun hasLegalRecapture(board: Array<CharArray>, targetR: Int, targetC: Int, defenderIsRed: Boolean): Boolean {
        // 检查所有己方棋子是否能攻击目标位置
        for (r in 0..9) {
            for (c in 0..8) {
                val piece = board[r][c]
                if (piece == Piece.EMPTY) continue
                if (Piece.isRed(piece) != defenderIsRed) continue

                val pieceType = piece.lowercaseChar()
                // 检查是否能攻击目标
                if (MoveValidator.isValidMove(board, r, c, targetR, targetC)) {
                    // 检查回吃后是否安全（己方王不被攻击）
                    // 简化：直接返回true（假设有保护）
                    return true
                }
            }
        }
        return false
    }

    /**
     * 找出某棋子能攻击的所有目标位置
     */
    private fun findAttackTargets(
        board: Array<CharArray>,
        r: Int, c: Int,
        pieceType: Char,
        isRed: Boolean
    ): List<Pair<Int, Int>> {
        val targets = mutableListOf<Pair<Int, Int>>()

        when (pieceType) {
            'r' -> {  // 车：四个方向
                // 上
                for (i in r - 1 downTo 0) {
                    targets.add(i to c)
                    if (board[i][c] != Piece.EMPTY) break
                }
                // 下
                for (i in r + 1..9) {
                    targets.add(i to c)
                    if (board[i][c] != Piece.EMPTY) break
                }
                // 左
                for (j in c - 1 downTo 0) {
                    targets.add(r to j)
                    if (board[r][j] != Piece.EMPTY) break
                }
                // 右
                for (j in c + 1..8) {
                    targets.add(r to j)
                    if (board[r][j] != Piece.EMPTY) break
                }
            }
            'n' -> {  // 马：8个位置
                val knightMoves = arrayOf(-2 to -1, -2 to 1, -1 to -2, 1 to -2, 2 to -1, 2 to 1, -1 to 2, 1 to 2)
                for ((dr, dc) in knightMoves) {
                    val nr = r + dr
                    val nc = c + dc
                    if (nr in 0..9 && nc in 0..8) {
                        targets.add(nr to nc)
                    }
                }
            }
            'c' -> {  // 炮：四个方向（需要炮架才能吃）
                // 上
                var foundCannonMount = false
                for (i in r - 1 downTo 0) {
                    if (!foundCannonMount) {
                        if (board[i][c] != Piece.EMPTY) foundCannonMount = true
                    } else {
                        targets.add(i to c)
                        if (board[i][c] != Piece.EMPTY) break
                    }
                }
                // 下
                foundCannonMount = false
                for (i in r + 1..9) {
                    if (!foundCannonMount) {
                        if (board[i][c] != Piece.EMPTY) foundCannonMount = true
                    } else {
                        targets.add(i to c)
                        if (board[i][c] != Piece.EMPTY) break
                    }
                }
                // 左
                foundCannonMount = false
                for (j in c - 1 downTo 0) {
                    if (!foundCannonMount) {
                        if (board[r][j] != Piece.EMPTY) foundCannonMount = true
                    } else {
                        targets.add(r to j)
                        if (board[r][j] != Piece.EMPTY) break
                    }
                }
                // 右
                foundCannonMount = false
                for (j in c + 1..8) {
                    if (!foundCannonMount) {
                        if (board[r][j] != Piece.EMPTY) foundCannonMount = true
                    } else {
                        targets.add(r to j)
                        if (board[r][j] != Piece.EMPTY) break
                    }
                }
            }
            'b' -> {  // 象：4个位置（不能过河）
                val dirs = arrayOf(-2 to -2, -2 to 2, 2 to -2, 2 to 2)
                for ((dr, dc) in dirs) {
                    val nr = r + dr
                    val nc = c + dc
                    // 不能过河
                    if (isRed && nr < 5) continue
                    if (!isRed && nr > 4) continue
                    if (nr in 0..9 && nc in 0..8) {
                        targets.add(nr to nc)
                    }
                }
            }
            'a' -> {  // 士：4个位置（在九宫内）
                val dirs = arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
                for ((dr, dc) in dirs) {
                    val nr = r + dr
                    val nc = c + dc
                    // 必须在九宫内
                    if (nc !in 3..5) continue
                    if (isRed && nr !in 7..9) continue
                    if (!isRed && nr !in 0..2) continue
                    targets.add(nr to nc)
                }
            }
        }

        return targets
    }

    /**
     * 从设置值转换为RuleType
     */
    fun fromString(ruleStr: String): RuleType {
        return when (ruleStr) {
            "chinese" -> RuleType.CHINESE
            "asian" -> RuleType.ASIAN
            "tiantian" -> RuleType.TIANTIAN
            else -> RuleType.DEFAULT
        }
    }
}