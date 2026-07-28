package com.sojourners.xiangqi.pgn

import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.MoveNotation
import com.sojourners.xiangqi.model.Position
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PgnData(
    val event: String = "Casual Game",
    val site: String = "Xiangqi-Android",
    val date: String = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date()),
    val red: String = "红方",
    val black: String = "黑方",
    val result: String = "*",
    val fen: String = BoardState.INITIAL_FEN,
    val moves: List<Move> = emptyList(),
    val notations: List<String> = emptyList()
)

/**
 * "FEN moves ucci1 ucci2 ..." 格式解析结果。
 * - [moves] 为空表示文本只是纯 FEN
 */
data class FenAndMovesData(
    val fen: String,
    val moves: List<Move> = emptyList()
)


object PgnUtils {

    fun exportPgn(data: PgnData): String {
        val sb = StringBuilder()
        sb.appendLine("[Event \"${data.event}\"]")
        sb.appendLine("[Site \"${data.site}\"]")
        sb.appendLine("[Date \"${data.date}\"]")
        sb.appendLine("[Red \"${data.red}\"]")
        sb.appendLine("[Black \"${data.black}\"]")
        sb.appendLine("[Result \"${data.result}\"]")
        sb.appendLine("[FEN \"${data.fen}\"]")
        sb.appendLine()

        val notations = data.notations
        if (notations.isEmpty()) {
            var board = BoardState.fromFen(data.fen)
            var moveIdx = 0
            for (move in data.moves) {
                val fullMove = move.copy(piece = board[move.from])
                val notation = MoveNotation.toChinese(board, fullMove)
                if (moveIdx % 2 == 0) {
                    if (moveIdx > 0) sb.appendLine()
                    sb.append("${moveIdx / 2 + 1}. $notation")
                } else {
                    sb.append("  $notation")
                }
                board = board.makeMove(fullMove)
                moveIdx++
            }
        } else {
            for (i in notations.indices) {
                if (i % 2 == 0) {
                    if (i > 0) sb.appendLine()
                    sb.append("${i / 2 + 1}. ${notations[i]}")
                } else {
                    sb.append("  ${notations[i]}")
                }
            }
        }
        sb.appendLine()
        return sb.toString()
    }

    fun importPgn(pgn: String): PgnData {
        val lines = pgn.lines().map { it.trim() }
        var event = "Casual Game"
        var site = "Xiangqi-Android"
        var date = ""
        var red = "红方"
        var black = "黑方"
        var result = "*"
        var fen = BoardState.INITIAL_FEN

        val tagRegex = Regex("""^\[(\w+)\s+"([^"]*)"\]$""")

        var moveTextStart = 0
        for ((i, line) in lines.withIndex()) {
            if (line.isEmpty()) continue
            val m = tagRegex.matchEntire(line)
            if (m != null) {
                when (m.groupValues[1]) {
                    "Event" -> event = m.groupValues[2]
                    "Site" -> site = m.groupValues[2]
                    "Date" -> date = m.groupValues[2]
                    "Red" -> red = m.groupValues[2]
                    "Black" -> black = m.groupValues[2]
                    "Result" -> result = m.groupValues[2]
                    "FEN" -> fen = m.groupValues[2]
                }
            } else {
                moveTextStart = i
                break
            }
        }

        val moveText = lines.drop(moveTextStart).joinToString(" ")
        val notations = mutableListOf<String>()

        if (moveText.isNotBlank()) {
            val roundRegex = Regex("""(\d+)[.．]\s*([^.]*?)(?=\s*\d+[.．]|$)""")
            val matches = roundRegex.findAll(moveText)

            for (m in matches) {
                val content = m.groupValues[2].trim()
                // 带前缀的着法（前/后/後/中/一/二/三/四/五）
                val cnAmbigPattern = Regex("""[前后後中一二三四五][车車馬马象士帥将帅砲炮相仕兵卒][进退平][一二三四五六七八九1-9]""")
                for (cnMatch in cnAmbigPattern.findAll(content)) {
                    notations.add(cnMatch.value)
                }
                // 无前缀着法
                val cnPattern = Regex("""[车車馬马象士帥将帅砲炮相仕兵卒][一二三四五六七八九1-9][进退平][一二三四五六七八九1-9]""")
                for (cnMatch in cnPattern.findAll(content)) {
                    notations.add(cnMatch.value)
                }
            }
        }

        val moves = computeMovesFromFenAndNotations(fen, notations)

        return PgnData(
            event = event, site = site, date = date,
            red = red, black = black, result = result,
            fen = fen, moves = moves, notations = notations
        )
    }

    /**
     * 解析 "FEN moves ucci1 ucci2 ..." 格式的文本。
     *
     * 规则：
     * - 按空白拆 token，找到小写 "moves" 关键字
     * - 关键字前的 token 用空格拼回 FEN 字符串
     * - 关键字后的 token 用 [Move.fromUcci] 解析为着法序列
     * - 没有 moves 关键字则返回 null（调用方按纯 FEN 处理）
     * - FEN 字段不完整时自动补 " - - 0 1"
     *
     * @return 解析失败抛 [IllegalArgumentException]，含具体步骤信息
     */
    fun parseFenAndMoves(text: String): FenAndMovesData {
        val tokens = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) throw IllegalArgumentException("内容为空")

        val movesIdx = tokens.indexOf("moves")
        if (movesIdx < 0) return FenAndMovesData(fen = tokens.joinToString(" "), moves = emptyList())

        val fenTokens = tokens.subList(0, movesIdx)
        if (fenTokens.isEmpty()) throw IllegalArgumentException("缺少FEN")

        var fen = fenTokens.joinToString(" ")
        // FEN 字段不足 6 段时补齐（用户提供的 FEN 可能只到走子方）
        val fenFields = fen.split(" ")
        if (fenFields.size < 6) {
            val missing = 6 - fenFields.size
            fen = fenFields.joinToString(" ") + " " + listOf("-", "-", "0", "1").take(missing).joinToString(" ")
        }

        val moveTokens = tokens.subList(movesIdx + 1, tokens.size)
        val moves = mutableListOf<Move>()
        for ((i, tok) in moveTokens.withIndex()) {
            val m = Move.fromUcci(tok) ?: throw IllegalArgumentException("第${i + 1}步着法无效: $tok")
            moves.add(m)
        }
        return FenAndMovesData(fen = fen, moves = moves)
    }

    private fun notationToMove(board: BoardState, notation: String): Move? {
        val first = notation.getOrNull(0) ?: return null
        val action = notation.firstOrNull { it in setOf('进', '退', '平') } ?: return null
        val actionIdx = notation.indexOf(action)

        val isRedBoard = board.redGo
        val ambigPrefixes = setOf('前', '后', '後', '中', '一', '二', '三', '四', '五')
        val isAmbig = first in ambigPrefixes

        val pieceChar: Char
        val fromColStr: String
        val targetStr: String

        if (isAmbig) {
            // "前炮进二" / "二兵进一" 等
            pieceChar = notation[1]
            fromColStr = ""
            targetStr = notation.substring(actionIdx + 1)
        } else {
            pieceChar = first
            fromColStr = notation.substring(1, actionIdx)
            targetStr = notation.substring(actionIdx + 1)
        }

        // 根据棋子名推断颜色：先假设与走棋方一致
        var pieceIsRed = isRedBoard

        val fromCol = if (isAmbig) -1 else parseColumn(fromColStr, pieceIsRed)
        val targetVal = parseColumnOrDistance(targetStr, pieceIsRed)

        val candidates = mutableListOf<Move>()
        for (row in 0..9) {
            for (col in 0..8) {
                val p = board[row, col]
                if (p == ' ') continue
                val cn = com.sojourners.xiangqi.model.Piece.cnName(p)
                if (cn.first() != pieceChar) continue
                if (!isAmbig && col != fromCol) continue

                pieceIsRed = com.sojourners.xiangqi.model.Piece.isRed(p)
                // 只考虑当前行棋方的棋子
                if (pieceIsRed != board.redGo) continue

                val from = Position(row, col)
                val legalMoves = com.sojourners.xiangqi.model.MoveGenerator.generateLegalMoves(board.board, pieceIsRed)
                val matched = when (action) {
                    '平' -> legalMoves.filter { m -> m.to.row == row && m.to.col == targetVal }
                    '进' -> legalMoves.filter { m ->
                        val forward = if (pieceIsRed) row > m.to.row else row < m.to.row
                        forward && if (m.to.col == col) {
                            kotlin.math.abs(m.to.row - row) == targetVal
                        } else {
                            m.to.col == targetVal
                        }
                    }
                    '退' -> legalMoves.filter { m ->
                        val backward = if (pieceIsRed) row < m.to.row else row > m.to.row
                        backward && if (m.to.col == col) {
                            kotlin.math.abs(m.to.row - row) == targetVal
                        } else {
                            m.to.col == targetVal
                        }
                    }
                    else -> emptyList()
                }
                candidates.addAll(matched)
            }
        }

        if (!isAmbig) return candidates.firstOrNull()

        // 有前缀：根据 first 选对应的候选
        val samePieceRows = candidates.map { it.from.row }.distinct()
        if (samePieceRows.isEmpty()) return null

        // 红方 row 小→大（row 小=靠近对方=前），黑方 row 大→小（row 大=靠近对方=前）
        // 统一规则：sorted 第一个 = "前"（靠近对方），sorted 最后一个 = "后"（远离对方）
        val sortedRows = if (isRedBoard) {
            samePieceRows.sorted()
        } else {
            samePieceRows.sortedDescending()
        }

        // "前"/"一" = sorted 第一个（靠近对方），"后"/"五" = sorted 最后一个（远离对方）
        val targetIdx = when (first) {
            '前' -> 0
            '后', '後' -> sortedRows.size - 1
            '中' -> sortedRows.size / 2
            '一' -> 0
            '二' -> 1
            '三' -> 2
            '四' -> 3
            '五' -> 4
            else -> return null
        }
        if (targetIdx < 0 || targetIdx >= sortedRows.size) return null
        val targetRow = sortedRows[targetIdx]
        return candidates.firstOrNull { it.from.row == targetRow }
    }

    private fun parseColumn(s: String, isRed: Boolean): Int {
        val redCols = mapOf("九" to 0, "八" to 1, "七" to 2, "六" to 3, "五" to 4, "四" to 5, "三" to 6, "二" to 7, "一" to 8)
        val blackCols = mapOf("1" to 0, "2" to 1, "3" to 2, "4" to 3, "5" to 4, "6" to 5, "7" to 6, "8" to 7, "9" to 8)
        return if (isRed) redCols[s] ?: -1 else blackCols[s] ?: -1
    }

    private fun parseColumnOrDistance(s: String, isRed: Boolean): Int {
        val col = parseColumn(s, isRed)
        if (col >= 0) return col
        val distMap = mapOf(
            "1" to 1, "2" to 2, "3" to 3, "4" to 4, "5" to 5, "6" to 6, "7" to 7, "8" to 8, "9" to 9,
            "一" to 1, "二" to 2, "三" to 3, "四" to 4, "五" to 5, "六" to 6, "七" to 7, "八" to 8, "九" to 9
        )
        return distMap[s] ?: -1
    }

    private fun computeMovesFromFenAndNotations(fen: String, notations: List<String>): List<Move> {
        var board = BoardState.fromFen(fen)
        val moves = mutableListOf<Move>()
        for (notation in notations) {
            val move = notationToMove(board, notation)
            if (move != null) {
                val fullMove = move.copy(piece = board[move.from], captured = board[move.to])
                moves.add(fullMove)
                board = board.makeMove(fullMove)
            }
        }
        return moves
    }
}
