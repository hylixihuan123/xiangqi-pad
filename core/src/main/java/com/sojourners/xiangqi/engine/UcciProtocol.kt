package com.sojourners.xiangqi.engine

import com.sojourners.xiangqi.model.ThinkData

/**
 * UCCI 协议常量与响应解析
 */
object UcciProtocol {

    // ─── 命令 ───
    const val CMD_UCCI = "uci"
    const val CMD_ISREADY = "isready"
    const val CMD_STOP = "stop"
    const val CMD_QUIT = "quit"
    const val CMD_GO_INFINITE = "go infinite"
    fun goInfinite(searchMoves: List<String> = emptyList()) = buildString {
        append("go infinite")
        appendSearchMoves(searchMoves)
    }
    const val CMD_PONDERHIT = "ponderhit"

    fun setOption(name: String, value: String) = "setoption name $name value $value"
    fun position(fen: String) = "position fen $fen"
    fun position(fen: String, moves: List<String>) = "position fen $fen moves ${moves.joinToString(" ")}"
    fun positionStartpos(moves: List<String>) = "position startpos moves ${moves.joinToString(" ")}"
    fun goTime(ms: Int, searchMoves: List<String> = emptyList()) = buildString {
        append("go movetime $ms")
        appendSearchMoves(searchMoves)
    }
    fun goDepth(depth: Int, searchMoves: List<String> = emptyList()) = buildString {
        append("go depth $depth")
        appendSearchMoves(searchMoves)
    }
    fun goSearch(depth: Int, timeMs: Int, searchMoves: List<String> = emptyList()) = buildString {
        append("go")
        if (depth > 0) append(" depth $depth")
        if (timeMs > 0) append(" movetime $timeMs")
        appendSearchMoves(searchMoves)
    }

    private fun StringBuilder.appendSearchMoves(searchMoves: List<String>) {
        if (searchMoves.isNotEmpty()) {
            append(" searchmoves ")
            append(searchMoves.joinToString(" "))
        }
    }

    // ─── 响应标记 ───
    private const val PREFIX_INFO = "info"
    private const val PREFIX_BESTMOVE = "bestmove"
    private const val PREFIX_UCCIOK = "uciok"
    private const val PREFIX_READYOK = "readyok"

    // ─── 解析 ───

    sealed class Response {
        data object UcciOk : Response()
        data object ReadyOk : Response()
        data class Info(val thinkData: ThinkData) : Response()
        data class InfoString(val message: String) : Response()  // 引擎消息（机器码、激活状态等）
        data class BestMove(val move: String, val ponder: String?) : Response()
        data class Unknown(val line: String) : Response()
        data class Error(val message: String) : Response()
    }

    fun parse(line: String): Response {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return Response.Unknown(trimmed)

        return when {
            trimmed.startsWith(PREFIX_UCCIOK) -> Response.UcciOk
            trimmed.startsWith(PREFIX_READYOK) -> Response.ReadyOk
            trimmed.startsWith(PREFIX_BESTMOVE) -> {
                val parts = trimmed.removePrefix(PREFIX_BESTMOVE).trim().split(" ")
                val move = parts.getOrElse(0) { "" }
                val ponder = if (parts.size > 2 && parts[1] == "ponder") parts[2] else null
                Response.BestMove(move, ponder)
            }
            trimmed.startsWith(PREFIX_INFO) -> {
                val rest = trimmed.removePrefix(PREFIX_INFO).trim()
                // "info string ..." 是引擎消息（如铁兵状态、激活提示），记录日志
                if (rest.startsWith("string")) {
                    val msg = rest.removePrefix("string").trim()
                    Response.InfoString(msg)
                } else {
                    Response.Info(parseInfo(rest))
                }
            }
            else -> Response.Unknown(trimmed)
        }
    }

    /**
     * 解析 info 行为 ThinkData
     * 格式: info depth 10 score 150 pv b0c2 c3c4 time 500 nodes 100000 nps 200000
     */
    fun parseInfo(infoStr: String): ThinkData {
        val tokens = infoStr.split(" ").filter { it.isNotEmpty() }
        var depth = 0
        var score = 0
        var scoreMate = false
        var pv = ""
        var time = 0L
        var nodes = 0L
        var nps = 0L
        var multipv = 1
        var inPv = false
        val pvMoves = mutableListOf<String>()

        var i = 0
        while (i < tokens.size) {
            when (tokens[i]) {
                "depth" -> if (i + 1 < tokens.size) depth = tokens[++i].toIntOrNull() ?: 0
                "score" -> {
                    if (i + 1 < tokens.size) {
                        val next = tokens[++i]
                        when (next) {
                            "cp" -> {
                                // UCI 格式: score cp 30
                                if (i + 1 < tokens.size) score = tokens[++i].toIntOrNull() ?: 0
                            }
                            "mate" -> {
                                // UCI 格式: score mate 5
                                scoreMate = true
                                if (i + 1 < tokens.size) score = tokens[++i].toIntOrNull() ?: 0
                            }
                            else -> {
                                // UCCI 格式: score 30 (数字直接在 score 后面)
                                score = next.toIntOrNull() ?: 0
                            }
                        }
                    }
                }
                "pv" -> {
                    inPv = true
                    // pv 后面的 token 都是着法, 直到遇到下一个关键字或结束
                    while (i + 1 < tokens.size) {
                        val next = tokens[i + 1]
                        if (next in setOf("depth", "score", "time", "nodes", "nps", "multipv", "string", "currmove")) {
                            break
                        }
                        pvMoves.add(next)
                        i++
                    }
                }
                "time" -> if (i + 1 < tokens.size) time = tokens[++i].toLongOrNull() ?: 0
                "nodes" -> if (i + 1 < tokens.size) nodes = tokens[++i].toLongOrNull() ?: 0
                "nps" -> if (i + 1 < tokens.size) nps = tokens[++i].toLongOrNull() ?: 0
                "multipv" -> if (i + 1 < tokens.size) multipv = tokens[++i].toIntOrNull() ?: 1
            }
            i++
        }

        return ThinkData(
            depth = depth,
            score = score,
            isMate = scoreMate,
            pv = pvMoves.joinToString(" "),
            timeMs = time,
            nodes = nodes,
            nps = nps,
            multipv = multipv
        )
    }
}
