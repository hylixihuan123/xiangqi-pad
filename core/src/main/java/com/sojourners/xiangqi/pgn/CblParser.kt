package com.sojourners.xiangqi.pgn

import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.GameNode
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.Piece
import com.sojourners.xiangqi.model.Position

/**
 * CBL/CBR 格式解析器（基于 CCBridge 格式）。
 *
 * CBL: 棋谱库文件，包含文件头和多条 4096 字节的记录。
 * CBR: 单条棋谱记录（4096 字节），无文件头。
 */
object CblParser {

    /** 单盘棋谱的元数据 */
    data class CblMetadata(
        val title: String,
        val red: String,
        val black: String,
        val result: String,
        val firstRed: Boolean,   // 红方先走
        val startRound: Int,     // 起始回合数
        val event: String,
        val date: String,
        val round: String,
        val place: String
    )

    /** 一盘解析后的棋谱 */
    data class CblGame(
        val metadata: CblMetadata,
        val board: BoardState,
        val root: GameNode,
        val intro: String
    )

    /** 整个 CBL 库 */
    data class CblFile(
        val name: String,
        val games: List<CblGame>
    )

    private val RECORD_MAGIC = "CCBridge Record".toByteArray(Charsets.US_ASCII)
    private val LIBRARY_MAGIC = "CCBridgeLibrary".toByteArray(Charsets.US_ASCII)

    /** CBL 棋子字节 → 应用内 char 映射
     *  CCBridge 实际编码: 1=车, 2=马, 3=相/象, 4=仕/士, 5=帅/将, 6=炮, 7=兵/卒
     *  注意: 不是标准的 1=帅/将, 2=仕/士, 3=相/象, 4=车, 5=马 顺序
     */
    private val PIECE_MAP: Map<Int, Char> = mapOf(
        0x11 to Piece.RED_ROOK,
        0x12 to Piece.RED_KNIGHT,
        0x13 to Piece.RED_ELEPHANT,
        0x14 to Piece.RED_ADVISOR,
        0x15 to Piece.RED_KING,
        0x16 to Piece.RED_CANNON,
        0x17 to Piece.RED_PAWN,
        0x21 to Piece.BLACK_ROOK,
        0x22 to Piece.BLACK_KNIGHT,
        0x23 to Piece.BLACK_ELEPHANT,
        0x24 to Piece.BLACK_ADVISOR,
        0x25 to Piece.BLACK_KING,
        0x26 to Piece.BLACK_CANNON,
        0x27 to Piece.BLACK_PAWN
    )

    /** 读取 UTF-16LE 字符串（遇到 0x0000 终止） */
    private fun readUtf16LE(raw: ByteArray, offset: Int, maxLen: Int): String {
        if (offset < 0 || offset >= raw.size) return ""
        val end = minOf(offset + maxLen, raw.size)
        var actualLen = end - offset
        var i = offset
        while (i + 1 < end) {
            if ((raw[i].toInt() and 0xFF) == 0 && (raw[i + 1].toInt() and 0xFF) == 0) {
                actualLen = i - offset
                break
            }
            i += 2
        }
        if (actualLen <= 0) return ""
        return raw.copyOfRange(offset, offset + actualLen)
            .toString(Charsets.UTF_16LE)
            .trim()
    }

    private fun readIntLE(raw: ByteArray, offset: Int): Int {
        if (offset + 4 > raw.size) return 0
        return (raw[offset].toInt() and 0xFF) or
                ((raw[offset + 1].toInt() and 0xFF) shl 8) or
                ((raw[offset + 2].toInt() and 0xFF) shl 16) or
                ((raw[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun readShortLE(raw: ByteArray, offset: Int): Int {
        if (offset + 2 > raw.size) return 0
        return (raw[offset].toInt() and 0xFF) or
                ((raw[offset + 1].toInt() and 0xFF) shl 8)
    }

    /** 在文件中扫描所有 CCBridge Record 魔数位置 */
    private fun findRecordOffsets(raw: ByteArray): List<Int> {
        val offsets = mutableListOf<Int>()
        var i = 0
        while (i <= raw.size - RECORD_MAGIC.size) {
            var match = true
            for (j in RECORD_MAGIC.indices) {
                if (raw[i + j] != RECORD_MAGIC[j]) {
                    match = false
                    break
                }
            }
            if (match) {
                offsets.add(i)
                i += 4096  // 每条记录 4096 字节
            } else {
                i++
            }
        }
        return offsets
    }

    /** 解析 90 字节棋盘数据 */
    private fun parseBoard(raw: ByteArray, offset: Int): BoardState {
        val board = Array(10) { CharArray(9) { Piece.EMPTY } }
        for (i in 0 until 90) {
            if (offset + i >= raw.size) break
            val b = raw[offset + i].toInt() and 0xFF
            val row = i / 9
            val col = i % 9
            val piece = PIECE_MAP[b]
            if (piece != null) {
                board[row][col] = piece
            }
        }
        return BoardState(board, true)
    }

    /** 着法读取游标 */
    private class Cursor(var pos: Int)

    /**
     * 递归解析着法树。
     * - AA: flags (1=结束, 2=有变着, 4=有注解)
     * - BB: 未使用
     * - CC: 起点坐标 (coord//9=row, coord%9=col)
     * - DD: 终点坐标
     */
    private fun readStepRecursive(
        raw: ByteArray,
        cursor: Cursor,
        parent: GameNode,
        board: BoardState,
        endLimit: Int
    ): Boolean {
        if (cursor.pos + 4 > endLimit) return false

        val aa = raw[cursor.pos].toInt() and 0xFF
        // bb 未使用
        val cc = raw[cursor.pos + 2].toInt() and 0xFF
        val dd = raw[cursor.pos + 3].toInt() and 0xFF
        cursor.pos += 4

        val hasAnnotation = (aa and 4) != 0
        val hasBranch = (aa and 2) != 0
        val isEnd = (aa and 1) != 0

        var comment = ""
        if (hasAnnotation) {
            if (cursor.pos + 4 > endLimit) return false
            val noteLen = readIntLE(raw, cursor.pos)
            cursor.pos += 4
            if (noteLen > 0 && cursor.pos + noteLen <= endLimit) {
                comment = raw.copyOfRange(cursor.pos, cursor.pos + noteLen)
                    .toString(Charsets.UTF_16LE)
                    .trim()
                cursor.pos += noteLen
            }
        }

        val fromRow = cc / 9
        val fromCol = cc % 9
        val toRow = dd / 9
        val toCol = dd % 9

        if (fromRow !in 0..9 || fromCol !in 0..8 || toRow !in 0..9 || toCol !in 0..8) {
            return false
        }

        val piece = board.board[fromRow][fromCol]
        if (piece == Piece.EMPTY) return false

        val captured = board.board[toRow][toCol]
        val move = Move(Position(fromRow, fromCol), Position(toRow, toCol), piece, captured)
        val node = GameNode(move, parent, comment)
        parent.children.add(node)

        val nextBoard = board.makeMove(move)

        if (!isEnd) {
            readStepRecursive(raw, cursor, node, nextBoard, endLimit)
        }

        if (hasBranch) {
            // 变着：与当前着法并列，从 parent 分支
            readStepRecursive(raw, cursor, parent, board, endLimit)
        }

        return true
    }

    /** 解析一条棋谱记录 */
    private fun parseRecord(raw: ByteArray, recordOffset: Int, recordEnd: Int = minOf(recordOffset + 4096, raw.size)): CblGame? {
        val endLimit = minOf(recordEnd, raw.size)

        // 验证魔数
        if (recordOffset + 16 > raw.size) return null
        for (j in RECORD_MAGIC.indices) {
            if (raw[recordOffset + j] != RECORD_MAGIC[j]) return null
        }

        val title = readUtf16LE(raw, recordOffset + 180, 128)
        val red = readUtf16LE(raw, recordOffset + 1076, 64)
        val black = readUtf16LE(raw, recordOffset + 1300, 64)

        val resultCode = if (recordOffset + 2076 < raw.size) raw[recordOffset + 2076].toInt() and 0xFF else 0
        val result = when (resultCode) {
            1 -> "1-0"
            2 -> "0-1"
            3 -> "1/2-1/2"
            else -> "*"
        }

        val firstCode = if (recordOffset + 2112 < raw.size) raw[recordOffset + 2112].toInt() and 0xFF else 0

        val startRound = readShortLE(raw, recordOffset + 2116)

        val board = parseBoard(raw, recordOffset + 2120)

        // 简介标记（offset 2214, 4 字节），首字节含 04 时后接简介长度和 UTF-16LE 简介。
        val introFlag = if (recordOffset + 2214 < endLimit) raw[recordOffset + 2214].toInt() and 0xFF else 0
        var intro = ""
        var movesStart = recordOffset + 2218
        if ((introFlag and 4) != 0 && movesStart + 4 <= endLimit) {
            val introLen = readIntLE(raw, movesStart)
            movesStart += 4
            if (introLen > 0 && movesStart + introLen <= endLimit) {
                intro = raw.copyOfRange(movesStart, movesStart + introLen)
                    .toString(Charsets.UTF_16LE)
                    .trim()
                movesStart += introLen
            }
        }
        val firstRed = firstCode != 2
        val boardWithTurn = board.copy(redGo = firstRed)

        val root = GameNode.createRoot(boardWithTurn.toFen())
        root.comment = intro

        val cursor = Cursor(movesStart)
        readStepRecursive(raw, cursor, root, boardWithTurn, endLimit)

        val metadata = CblMetadata(
            title = title,
            red = red,
            black = black,
            result = result,
            firstRed = firstRed,
            startRound = startRound,
            event = "",
            date = "",
            round = "",
            place = ""
        )

        return CblGame(metadata, boardWithTurn, root, intro)
    }

    /** 解析 CBL 库文件 */
    fun parseCblFile(raw: ByteArray): CblFile? {
        if (raw.size < 64) return null

        // 验证库魔数
        for (j in LIBRARY_MAGIC.indices) {
            if (j >= raw.size || raw[j] != LIBRARY_MAGIC[j]) return null
        }

        val name = readUtf16LE(raw, 64, 512)

        val recordOffsets = findRecordOffsets(raw)
        val games = mutableListOf<CblGame>()
        for (offset in recordOffsets) {
            try {
                val game = parseRecord(raw, offset)
                if (game != null) {
                    games.add(game)
                }
            } catch (_: Exception) {
                // 跳过损坏的记录
            }
        }

        return CblFile(name, games)
    }

    /** 解析 CBR 单谱文件 */
    fun parseCbrFile(raw: ByteArray): CblGame? {
        if (raw.size < 16) return null

        // 验证记录魔数
        for (j in RECORD_MAGIC.indices) {
            if (j >= raw.size || raw[j] != RECORD_MAGIC[j]) return null
        }

        return parseRecord(raw, 0, raw.size)
    }
}
