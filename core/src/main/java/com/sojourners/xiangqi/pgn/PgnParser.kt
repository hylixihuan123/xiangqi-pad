package com.sojourners.xiangqi.pgn

import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.GameNode
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.Position

/**
 * PGN 元数据
 */
data class PgnMetadata(
    val event: String = "Casual Game",
    val site: String = "Xiangqi-Android",
    val date: String = "",
    val red: String = "红方",
    val black: String = "黑方",
    val result: String = "*",
    val fen: String = BoardState.INITIAL_FEN
)

/** PGN 解析结果 */
data class ParseResult(
    val root: GameNode,
    val metadata: PgnMetadata
)

/**
 * PGN ↔ GameNode 树双向解析器。
 * 支持嵌套括号变招、花括号注释、回合号、UCCI/ICCS/中文三种着法格式。
 */
object PgnParser {

    // ─── 导出 ───

    fun export(root: GameNode, metadata: PgnMetadata = PgnMetadata()): String {
        val sb = StringBuilder()
        sb.appendLine("[Event \"${metadata.event}\"]")
        sb.appendLine("[Site \"${metadata.site}\"]")
        sb.appendLine("[Date \"${metadata.date}\"]")
        sb.appendLine("[Red \"${metadata.red}\"]")
        sb.appendLine("[Black \"${metadata.black}\"]")
        sb.appendLine("[Result \"${metadata.result}\"]")
        sb.appendLine("[FEN \"${metadata.fen}\"]")
        sb.appendLine()

        val moveText = exportNode(root, 0)
        sb.append(moveText)
        if (metadata.result != "*") sb.append(" ${metadata.result}")
        sb.appendLine()
        return sb.toString()
    }

    /** 深度优先导出节点子树，node 本身的 move 也会被导出（如果非 null） */
    private fun exportNode(node: GameNode, plyOffset: Int): String {
        val sb = StringBuilder()
        var current = node
        var ply = plyOffset

        // 导出 node 本身的着法（变招节点自身有 move，root 没有）
        if (current.move != null) {
            val moveNum = ply / 2 + 1
            if (ply % 2 == 0) sb.append("$moveNum. ")
            sb.append(moveToExport(current.move))
            if (current.comment.isNotEmpty()) sb.append(" {${current.comment}}")
            sb.append(" ")
            ply++
        }

        while (current.children.isNotEmpty()) {
            val mainChild = current.children[0]
            val moveNum = ply / 2 + 1
            if (ply % 2 == 0) sb.append("$moveNum. ")
            sb.append(moveToExport(mainChild.move))
            if (mainChild.comment.isNotEmpty()) sb.append(" {${mainChild.comment}}")
            sb.append(" ")
            ply++

            for (i in 1 until current.children.size) {
                val varChild = current.children[i]
                sb.append("(")
                sb.append(exportNode(varChild, ply - 1))
                sb.append(") ")
            }

            current = mainChild
        }
        return sb.toString()
    }

    private fun moveToExport(move: Move?): String {
        if (move == null) return ""
        // 优先用 UCCI 格式，确保精确还原
        return move.toUcci()
    }

    // ─── 导入解析 ───

    fun parse(pgnText: String): ParseResult? {
        val lines = pgnText.lines().map { it.trim() }
        val metadata = parseHeaders(lines)
        val moveTextStart = findMoveTextStart(lines)

        val moveText = lines.drop(moveTextStart).joinToString(" ")
            .replace(Regex("""\s+"""), " ").trim()

        val initialBoard = BoardState.fromFen(metadata.fen)
        val root = GameNode.createRoot(metadata.fen)

        if (moveText.isNotEmpty()) {
            parseMovesRecursive(root, moveText, initialBoard)
        }

        return ParseResult(root, metadata)
    }

    private fun parseHeaders(lines: List<String>): PgnMetadata {
        val tagRegex = Regex("""^\[(\w+)\s+"([^"]*)"\]$""")
        var event = "Casual Game"
        var site = "Xiangqi-Android"
        var date = ""
        var red = "红方"
        var black = "黑方"
        var result = "*"
        var fen = BoardState.INITIAL_FEN

        for (line in lines) {
            val m = tagRegex.matchEntire(line) ?: continue
            when (m.groupValues[1]) {
                "Event" -> event = m.groupValues[2]
                "Site" -> site = m.groupValues[2]
                "Date" -> date = m.groupValues[2]
                "Red" -> red = m.groupValues[2]
                "Black" -> black = m.groupValues[2]
                "Result" -> result = m.groupValues[2]
                "FEN" -> fen = m.groupValues[2]
            }
        }

        return PgnMetadata(event, site, date, red, black, result, fen)
    }

    private fun findMoveTextStart(lines: List<String>): Int {
        for ((i, line) in lines.withIndex()) {
            if (line.isNotEmpty() && !line.startsWith("[")) return i
        }
        return lines.size
    }

    /**
     * 递归下降解析着法文本，构建 GameNode 子树
     * @param parent 当前层父节点（当前局面为此节点的 fen）
     * @param text 待解析的着法文本
     * @param board 当前局面
     * @return 未消费的剩余文本
     */
    private fun parseMovesRecursive(
        parent: GameNode,
        text: String,
        board: BoardState
    ): BoardState {
        var currentBoard = board
        var currentParent = parent
        var remaining = text

        while (remaining.isNotEmpty()) {
            remaining = remaining.trimStart()

            when {
                // 变招结束
                remaining.startsWith(")") -> {
                    return currentBoard
                }
                // 注释
                remaining.startsWith("{") -> {
                    val endIdx = remaining.indexOf('}')
                    if (endIdx >= 0) {
                        val comment = remaining.substring(1, endIdx).trim()
                        if (currentParent.comment.isEmpty()) {
                            currentParent.comment = comment
                        }
                        remaining = remaining.substring(endIdx + 1)
                    } else {
                        remaining = remaining.substring(1)
                    }
                }
                // 变招开始
                remaining.startsWith("(") -> {
                    // 变招挂在当前 parent 的父节点上，使用父节点局面
                    val varParent = currentParent.parent
                    if (varParent != null) {
                        val varBoard = computeBoardAt(varParent)
                        val innerText = remaining.substring(1)
                        parseVariation(varParent, innerText, varBoard)
                    }
                    // 跳到 ) 之后
                    val closeIdx = findMatchingParen(remaining)
                    if (closeIdx >= 0) {
                        remaining = remaining.substring(closeIdx + 1)
                    } else {
                        remaining = ""
                    }
                }
                // 结果标记
                remaining.startsWith("1-0") || remaining.startsWith("0-1") ||
                        remaining.startsWith("1/2-1/2") || remaining.startsWith("*") -> {
                    // 跳过结果标记，停止解析
                    return currentBoard
                }
                // 回合号
                remaining.first().isDigit() -> {
                    val match = Regex("""^(\d+)[.．]\s*""").find(remaining)
                    if (match != null) {
                        remaining = remaining.substring(match.value.length)
                    } else {
                        // 纯数字不跟 . 或 ．，非法，跳过
                        remaining = remaining.substring(1)
                    }
                }
                // 着法
                else -> {
                    val token = extractMoveToken(remaining) ?: break
                    remaining = remaining.substring(token.length)

                    val move = parseMoveToken(token, currentBoard) ?: continue
                    val fullMove = move.copy(
                        piece = currentBoard.board[move.from.row][move.from.col],
                        captured = currentBoard.board[move.to.row][move.to.col]
                    )
                    val node = GameNode(fullMove, currentParent)
                    currentParent.children.add(node)
                    currentBoard = currentBoard.makeMove(fullMove)
                    currentParent = node
                }
            }
        }

        return currentBoard
    }

    /** 解析变招分支，在 parent 上创建 child */
    private fun parseVariation(parent: GameNode, text: String, board: BoardState) {
        var remaining = text.trimStart()
        var currentBoard = board

        // 跳过开头的回合号
        val firstChar = remaining.firstOrNull()
        if (firstChar != null && firstChar.isDigit()) {
            val match = Regex("""^(\d+)[.．]\s*""").find(remaining)
            if (match != null) remaining = remaining.substring(match.value.length)
        }

        val token = extractMoveToken(remaining) ?: return
        remaining = remaining.substring(token.length)

        val move = parseMoveToken(token, currentBoard) ?: return
        val fullMove = move.copy(
            piece = currentBoard.board[move.from.row][move.from.col],
            captured = currentBoard.board[move.to.row][move.to.col]
        )

        // 避免重复添加（同着法去重）
        val ucci = fullMove.toUcci()
        for (child in parent.children) {
            if (child.move?.toUcci() == ucci) return
        }

        val varNode = GameNode(fullMove, parent)
        parent.children.add(varNode)
        currentBoard = currentBoard.makeMove(fullMove)

        parseMovesRecursive(varNode, remaining, currentBoard)
    }

    /** 找匹配的右括号（处理嵌套） */
    private fun findMatchingParen(text: String): Int {
        var depth = 0
        for ((i, ch) in text.withIndex()) {
            when (ch) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return -1
    }

    /** 提取一个着法 token */
    private fun extractMoveToken(text: String): String? {
        val trimmed = text.trimStart()
        if (trimmed.isEmpty() || trimmed.startsWith(")") || trimmed.startsWith("{") ||
            trimmed.startsWith("*") || trimmed.startsWith("1-0") ||
            trimmed.startsWith("0-1") || trimmed.startsWith("1/2")
        ) return null

        // UCCI: a0a1 格式
        val ucciMatch = Regex("""^[a-i]\d[a-i]\d""").find(trimmed)
        if (ucciMatch != null) return ucciMatch.value

        // 带前缀的中文着法："前炮进二"/"后兵平五"/"中卒进一"/"二兵进一" 等（简繁体）
        // 前缀: 前/后/後/中 + 一/二/三/四/五
        val cnAmbigMatch = Regex("""^[前后後中一二三四五][车車馬马象士帥将帅砲炮相仕兵卒][进退平][一二三四五六七八九1-9]""").find(trimmed)
        if (cnAmbigMatch != null) return cnAmbigMatch.value

        // 中文着法（无前缀）："炮二平五"（同时支持简繁体）
        val cnMatch = Regex("""^[车車馬马象士帥将帅砲炮相仕兵卒][前後一二三四五六七八九1-9]\s*[进退平]\s*[一二三四五六七八九1-9]""").find(trimmed)
        if (cnMatch != null) return cnMatch.value.replace(" ", "")

        // ICCS: c3-c4 格式（带连字符）
        val iccsMatch = Regex("""^[abcdefghi]\d-[abcdefghi]\d""").find(trimmed)
        if (iccsMatch != null) return iccsMatch.value

        return null
    }

    /** 将着法 token 转换为 Move */
    fun parseMoveToken(token: String, board: BoardState): Move? {
        // 尝试 UCCI
        Move.fromUcci(token)?.let { return it }

        // 尝试 ICCS (c3-c4 格式)
        val iccsRegex = Regex("""^([abcdefghi])(\d)-([abcdefghi])(\d)$""")
        val iccsMatch = iccsRegex.matchEntire(token)
        if (iccsMatch != null) {
            val fromCol = iccsMatch.groupValues[1][0] - 'a'
            val fromRow = 9 - (iccsMatch.groupValues[2][0] - '0')
            val toCol = iccsMatch.groupValues[3][0] - 'a'
            val toRow = 9 - (iccsMatch.groupValues[4][0] - '0')
            if (fromCol in 0..8 && fromRow in 0..9 && toCol in 0..8 && toRow in 0..9) {
                return Move(Position(fromRow, fromCol), Position(toRow, toCol), ' ')
            }
        }

        // 尝试中文记谱
        return parseChineseNotation(token, board)
    }

    /** 解析中文记谱着法 */
    private fun parseChineseNotation(notation: String, board: BoardState): Move? {
        if (notation.isEmpty()) return null

        val first = notation[0]
        // 前缀字符：前/后/後/中/一/二/三/四/五
        val ambigPrefixes = setOf('前', '后', '後', '中', '一', '二', '三', '四', '五')
        val isAmbig = first in ambigPrefixes

        val pieceChar: Char
        val actionStr: String
        val colPart: String

        if (isAmbig) {
            // "前炮进二" / "后兵平五" / "中卒进一" / "二兵进一" 等
            if (notation.length < 4) return null
            pieceChar = notation[1]
            actionStr = notation.substring(2, 3)
            colPart = "" // 位置由前缀+棋子区分
        } else {
            // "炮二平五" 格式：piece + 列号 + 动作 + 目标
            if (notation.length < 4) return null
            pieceChar = first
            colPart = notation.substring(1, 2)
            actionStr = notation.substring(2, 3)
        }

        val action = when (actionStr) {
            "进" -> '+'
            "退" -> '-'
            "平" -> '='
            else -> return null
        }

        val targetStr = if (isAmbig) notation.substring(3) else notation.substring(3)

        val isRedBoard = board.redGo
        val fromCol = if (isAmbig) -1 else parseColumn(colPart, isRedBoard)

        val candidates = mutableListOf<Move>()

        for (row in 0..9) {
            for (col in 0..8) {
                val p = board.board[row][col]
                if (p == ' ') continue

                val cnName = com.sojourners.xiangqi.model.Piece.cnName(p)
                if (cnName.first() != pieceChar) continue
                if (!isAmbig && col != fromCol) continue

                val pieceIsRed = com.sojourners.xiangqi.model.Piece.isRed(p)
                // 只考虑当前行棋方的棋子，避免把对方棋子当作走子方
                if (pieceIsRed != board.redGo) continue

                val from = Position(row, col)
                val legalMoves = com.sojourners.xiangqi.model.MoveGenerator.generateLegalMoves(board.board, pieceIsRed)

                val matched = when (action) {
                    '=' -> legalMoves.filter { m -> m.from == from && m.to.col == parseColumn(targetStr, isRedBoard) && m.to.row == row }
                    '+' -> legalMoves.filter { m ->
                        if (m.from != from) return@filter false
                        val forward = if (pieceIsRed) m.to.row < row else m.to.row > row
                        if (!forward) return@filter false
                        if (m.to.col == col) {
                            // 直线前进：目标值为距离
                            val dist = kotlin.math.abs(m.to.row - row)
                            dist == parseDistance(targetStr)
                        } else {
                            // 斜进：目标值为目标列
                            m.to.col == parseColumn(targetStr, isRedBoard)
                        }
                    }
                    '-' -> legalMoves.filter { m ->
                        if (m.from != from) return@filter false
                        val backward = if (pieceIsRed) m.to.row > row else m.to.row < row
                        if (!backward) return@filter false
                        if (m.to.col == col) {
                            val dist = kotlin.math.abs(m.to.row - row)
                            dist == parseDistance(targetStr)
                        } else {
                            m.to.col == parseColumn(targetStr, isRedBoard)
                        }
                    }
                    else -> emptyList()
                }
                candidates.addAll(matched)
            }
        }

        // 同列同色同种棋子的 row 列表（去重）
        val samePieceRows = candidates.map { it.from.row }.distinct()
        if (samePieceRows.isEmpty()) return null

        if (!isAmbig) {
            // 无前缀，candidates 可能跨多列，但每列至多 1 个同色同种棋子，直接返回第一个
            return candidates.firstOrNull()
        }

        // 有前缀：candidates 都在同一列（因为前缀时 fromCol=-1，但所有候选都在自然存在的列上）
        // 实际上前缀格式只对单列有意义，candidates 应该都在同一列
        // 排序：红方 row 小→大（row 小=靠近对方=前），黑方 row 大→小（row 大=靠近对方=前）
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
        val redCols = mapOf(
            "九" to 0, "八" to 1, "七" to 2, "六" to 3, "五" to 4,
            "四" to 5, "三" to 6, "二" to 7, "一" to 8
        )
        val blackCols = mapOf(
            "1" to 0, "2" to 1, "3" to 2, "4" to 3, "5" to 4,
            "6" to 5, "7" to 6, "8" to 7, "9" to 8
        )
        return if (isRed) redCols[s] ?: -1 else blackCols[s] ?: -1
    }

    private fun parseDistance(s: String): Int {
        val map = mapOf(
            "1" to 1, "2" to 2, "3" to 3, "4" to 4, "5" to 5,
            "6" to 6, "7" to 7, "8" to 8, "9" to 9,
            "一" to 1, "二" to 2, "三" to 3, "四" to 4, "五" to 5,
            "六" to 6, "七" to 7, "八" to 8, "九" to 9
        )
        return map[s] ?: -1
    }

    /** 从根节点计算到指定节点的局面 */
    private fun computeBoardAt(node: GameNode): BoardState {
        val ucciPath = node.toUcciPath()
        var board = BoardState.fromFen(node.getRoot().fen)
        for (ucci in ucciPath) {
            val move = Move.fromUcci(ucci) ?: continue
            val fullMove = move.copy(
                piece = board.board[move.from.row][move.from.col],
                captured = board.board[move.to.row][move.to.col]
            )
            board = board.makeMove(fullMove)
        }
        return board
    }

    /**
     * 从PGN文本中提取主线UCCI走法列表。
     * 使用PgnParser.parse解析PGN，然后沿主线（children[0]）提取所有走法。
     *
     * @param pgnText PGN格式的棋谱文本
     * @return UCCI走法列表，解析失败返回空列表
     */
    fun extractMainLineMoves(pgnText: String): List<String> {
        val result = parse(pgnText) ?: return emptyList()
        val moves = mutableListOf<String>()
        var node = result.root
        while (node.children.isNotEmpty()) {
            val mainChild = node.children[0]
            mainChild.move?.toUcci()?.let { moves.add(it) }
            node = mainChild
        }
        return moves
    }
}
