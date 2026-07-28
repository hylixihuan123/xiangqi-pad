package com.sojourners.xiangqi.pgn

import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.GameNode
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.Piece
import com.sojourners.xiangqi.model.Position
import java.nio.charset.Charset
import kotlin.math.min

object XqfParser {

    data class XqfData(
        val title: String,
        val event: String,
        val date: String,
        val site: String,
        val red: String,
        val black: String,
        val result: String,
        val category: String,
        val moves: List<String>,
        val comments: List<String>,
        val board: BoardState,
        val root: GameNode
    )

    private val ENC_STREAM_MASK = "[(C) Copyright Mr. Dong Shiwei.]"

    private val XQF_TO_SQUARE = intArrayOf(
        0xc3, 0xb3, 0xa3, 0x93, 0x83, 0x73, 0x63, 0x53, 0x43, 0x33,
        0xc4, 0xb4, 0xa4, 0x94, 0x84, 0x74, 0x64, 0x54, 0x44, 0x34,
        0xc5, 0xb5, 0xa5, 0x95, 0x85, 0x75, 0x65, 0x55, 0x45, 0x35,
        0xc6, 0xb6, 0xa6, 0x96, 0x86, 0x76, 0x66, 0x56, 0x46, 0x36,
        0xc7, 0xb7, 0xa7, 0x97, 0x87, 0x77, 0x67, 0x57, 0x47, 0x37,
        0xc8, 0xb8, 0xa8, 0x98, 0x88, 0x78, 0x68, 0x58, 0x48, 0x38,
        0xc9, 0xb9, 0xa9, 0x99, 0x89, 0x79, 0x69, 0x59, 0x49, 0x39,
        0xca, 0xba, 0xaa, 0x9a, 0x8a, 0x7a, 0x6a, 0x5a, 0x4a, 0x3a,
        0xcb, 0xbb, 0xab, 0x9b, 0x8b, 0x7b, 0x6b, 0x5b, 0x4b, 0x3b
    )

    private val XQF_TO_PIECE = charArrayOf(
        'R', 'N', 'B', 'A', 'K', 'A', 'B', 'N', 'R',
        'C', 'C',
        'P', 'P', 'P', 'P', 'P',
        'r', 'n', 'b', 'a', 'k', 'a', 'b', 'n', 'r',
        'c', 'c',
        'p', 'p', 'p', 'p', 'p'
    )

    private fun square54Plus221(x: Int): Int = x * x * 54 + 221

    private fun readIntLE(raw: ByteArray, offset: Int): Int {
        return (raw[offset].toInt() and 0xFF) or
                ((raw[offset + 1].toInt() and 0xFF) shl 8) or
                ((raw[offset + 2].toInt() and 0xFF) shl 16) or
                ((raw[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun decodePos(byteValue: Int): Position? {
        if (byteValue < 0 || byteValue >= 0xFF) return null
        val x = byteValue / 10
        val y = byteValue % 10
        if (x < 0 || x > 8 || y < 0 || y > 9) return null
        // XQF 坐标原点在左下角(0,0)，Y从下到上；我们的坐标系 row 从上到下
        return Position(9 - y, x)
    }

    private fun readXqfString(raw: ByteArray, offset: Int, maxLen: Int): String {
        val len = min(raw[offset].toInt() and 0xFF, maxLen - 1)
        if (len <= 0) return ""
        return raw.copyOfRange(offset + 1, offset + 1 + len).toString(Charset.forName("GB18030")).trim()
    }

    private fun buildCustomBoard(piecePos: IntArray): BoardState {
        val board = Array(10) { CharArray(9) { Piece.EMPTY } }
        for (i in 0 until min(piecePos.size, XQF_TO_PIECE.size)) {
            val pos = piecePos[i]
            if (pos < 0 || pos >= 90) continue
            val sq = XQF_TO_SQUARE[pos]
            val row = (sq shr 4) - 3
            val col = (sq and 0xF) - 3
            if (row < 0 || row > 9 || col < 0 || col > 8) continue
            board[row][col] = XQF_TO_PIECE[i]
        }
        return BoardState(board, true)
    }

    private fun decodePiecePositions(raw: ByteArray, version: Int): IntArray {
        val nPieceOff = if (version >= 11) {
            ((square54Plus221(raw[13].toInt() and 0xFF) * (raw[13].toInt() and 0xFF)) and 0xFF)
        } else 0

        val piecePos = IntArray(32)
        if (version < 12) {
            for (i in 0 until 32) {
                piecePos[i] = ((raw[0x10 + i].toInt() and 0xFF) - nPieceOff) and 0xFF
            }
        } else {
            for (i in 0 until 32) {
                piecePos[(nPieceOff + 1 + i) % 32] = ((raw[0x10 + i].toInt() and 0xFF) - nPieceOff) and 0xFF
            }
        }
        return piecePos
    }

    private fun sameBoard(a: BoardState, b: BoardState): Boolean {
        for (row in 0 until 10) {
            for (col in 0 until 9) {
                if (a.board[row][col] != b.board[row][col]) return false
            }
        }
        return true
    }

    private fun hasBothKings(board: BoardState): Boolean {
        var redKing = false
        var blackKing = false
        for (row in 0 until 10) {
            for (col in 0 until 9) {
                when (board.board[row][col]) {
                    'K' -> redKing = true
                    'k' -> blackKing = true
                }
            }
        }
        return redKing && blackKing
    }

    /** XQF 读取状态封装，支持递归解析 */
    private class XqfReader(
        val raw: ByteArray,
        val version: Int,
        val nSrcOff: Int,
        val nDstOff: Int,
        val nCommentOff: Int,
        val encStream: IntArray
    ) {
        var pos = 0x400
        var encIdx = 0

        fun readStepInfo(): IntArray {
            val stepInfo = IntArray(4)
            for (i in 0 until 4) {
                var b = raw[pos++].toInt() and 0xFF
                if (version >= 11) {
                    b = (b - encStream[encIdx]) and 0xFF
                    encIdx = (encIdx + 1) % 32
                }
                stepInfo[i] = b
            }
            return stepInfo
        }

        fun readCommentLen(stepInfo: IntArray): Int {
            if (version < 11) {
                if (pos + 4 > raw.size) return 0
                val len = readIntLE(raw, pos)
                pos += 4
                return len
            } else {
                if ((stepInfo[2] and 0x20) != 0) {
                    if (pos + 4 > raw.size) return 0
                    var decrypted = 0
                    for (j in 0 until 4) {
                        var b = raw[pos++].toInt() and 0xFF
                        b = (b - encStream[encIdx]) and 0xFF
                        encIdx = (encIdx + 1) % 32
                        decrypted = decrypted or (b shl (8 * j))
                    }
                    return decrypted - nCommentOff
                }
                return 0
            }
        }

        fun readComment(annLen: Int): String {
            if (annLen <= 0) return ""
            if (version >= 11) {
                val commentBytes = ByteArray(annLen)
                for (j in 0 until annLen) {
                    if (pos >= raw.size) break
                    var b = raw[pos++].toInt() and 0xFF
                    b = (b - encStream[encIdx]) and 0xFF
                    encIdx = (encIdx + 1) % 32
                    commentBytes[j] = b.toByte()
                }
                return commentBytes.toString(Charset.forName("GB18030")).trim()
            } else {
                if (pos + annLen > raw.size) {
                    pos += annLen
                    return ""
                }
                val comment = raw.copyOfRange(pos, pos + annLen).toString(Charset.forName("GB18030")).trim()
                pos += annLen
                return comment
            }
        }

        fun hasMoreData(): Boolean = pos + 4 <= raw.size
    }

    fun parse(raw: ByteArray): XqfData? {
        if (raw.size < 0x400) return null
        if (raw[0] != 'X'.code.toByte() || raw[1] != 'Q'.code.toByte()) return null

        val version = raw[2].toInt() and 0xFF
        val nArg0 = raw[3].toInt() and 0xFF

        val title = readXqfString(raw, 0x50, 64)
        val event = readXqfString(raw, 0xD0, 64)
        val date = readXqfString(raw, 0x110, 16)
        val site = readXqfString(raw, 0x120, 16)
        val red = readXqfString(raw, 0x130, 16)
        val black = readXqfString(raw, 0x140, 16)

        val result = when (raw[0x33].toInt() and 0xFF) {
            1 -> "1-0"
            2 -> "0-1"
            3 -> "1/2-1/2"
            else -> "*"
        }

        val setUp = raw[0x40].toInt() and 0xFF
        val initialBoard = BoardState.initial()
        val decodedBoard = buildCustomBoard(decodePiecePositions(raw, version))
        val board = if (setUp >= 2 || (hasBothKings(decodedBoard) && !sameBoard(decodedBoard, initialBoard))) {
            decodedBoard
        } else {
            initialBoard
        }

        val nSrcOff: Int
        val nDstOff: Int
        val nCommentOff: Int
        val encStream: IntArray

        if (version < 11) {
            nSrcOff = 0
            nDstOff = 0
            nCommentOff = 0
            encStream = IntArray(32)
        } else {
            val nPieceOff = ((square54Plus221(raw[13].toInt() and 0xFF) * (raw[13].toInt() and 0xFF)) and 0xFF)
            nSrcOff = ((square54Plus221(raw[14].toInt() and 0xFF) * nPieceOff) and 0xFF)
            nDstOff = ((square54Plus221(raw[15].toInt() and 0xFF) * nSrcOff) and 0xFF)
            nCommentOff = ((raw[12].toInt() and 0xFF) * 256 + (raw[13].toInt() and 0xFF)) % 32000 + 767

            val nArgs = IntArray(4)
            for (i in 0 until 4) {
                nArgs[i] = (raw[8 + i].toInt() and 0xFF) or (raw[12 + i].toInt() and 0xFF and nArg0)
            }

            encStream = IntArray(32)
            for (i in 0 until 32) {
                encStream[i] = (nArgs[i % 4] and ENC_STREAM_MASK[i].code) and 0xFF
            }
        }

        val reader = XqfReader(raw, version, nSrcOff, nDstOff, nCommentOff, encStream)
        val root = GameNode.createRoot(board.toFen())
        val ctx = ParseContext()

        readStepRecursive(reader, root, board, true, ctx)

        // 如果走棋方被修正（第一步是黑棋但FEN标记红方先走），更新board和root的FEN
        val correctedBoard = if (ctx.sideCorrected) board.copy(redGo = false) else board
        if (ctx.sideCorrected) {
            GameNode.setFenInternal(root, correctedBoard.toFen())
        }

        // 提取主线 moves/comments 用于兼容
        val moves = mutableListOf<String>()
        val comments = mutableListOf<String>()
        var node: GameNode? = root
        while (node != null) {
            comments.add(node.comment)
            if (node.move != null) {
                moves.add(node.move.toUcci())
            }
            node = if (node.children.isNotEmpty()) node.children[0] else null
        }

        return XqfData(title, event, date, site, red, black, result, "", moves, comments, correctedBoard, root)
    }

    /** 解析上下文，跟踪走棋方确认状态 */
    private class ParseContext {
        var sideChecked = false
        var sideCorrected = false  // 走棋方是否被修正（第一步是黑棋但FEN标记红方先走）
    }

    /**
     * 递归解析 XQF 着法树（先序遍历：当前节点 → 左子树(后续) → 右子树(变着)）
     */
    private fun readStepRecursive(
        reader: XqfReader,
        parent: GameNode,
        board: BoardState,
        isRootStep: Boolean,
        ctx: ParseContext
    ): Boolean {
        if (!reader.hasMoreData()) return false

        val stepInfo = reader.readStepInfo()
        val annLen = reader.readCommentLen(stepInfo)
        val comment = reader.readComment(annLen)

        var hasNext: Boolean
        var hasVar: Boolean

        if (reader.version < 11) {
            hasNext = (stepInfo[2] and 0xF0) != 0
            hasVar = (stepInfo[2] and 0x0F) != 0
        } else {
            val tag = stepInfo[2] and 0xE0
            hasNext = (tag and 0x80) != 0
            hasVar = (tag and 0x40) != 0
        }

        if (isRootStep) {
            parent.comment = comment
            if (hasNext) {
                readStepRecursive(reader, parent, board, false, ctx)
            }
            return true
        }

        val fromVal = if (reader.version < 11) {
            (stepInfo[0] - 0x18) and 0xFF
        } else {
            (stepInfo[0] - 0x18 - reader.nSrcOff) and 0xFF
        }
        val toVal = if (reader.version < 11) {
            (stepInfo[1] - 0x20) and 0xFF
        } else {
            (stepInfo[1] - 0x20 - reader.nDstOff) and 0xFF
        }

        val fp = decodePos(fromVal)
        val tp = decodePos(toVal)
        if (fp == null || tp == null) return false

        val piece = board.board[fp.row][fp.col]
        if (piece == Piece.EMPTY) return false

        var curBoard = board
        if (!ctx.sideChecked) {
            ctx.sideChecked = true
            if (Piece.isBlack(piece) && curBoard.redGo) {
                curBoard = curBoard.copy(redGo = false)
                ctx.sideCorrected = true
            }
        }

        val captured = curBoard.board[tp.row][tp.col]
        val move = Move(fp, tp, piece, captured)
        val node = GameNode(move, parent, comment)
        parent.children.add(node)

        val nextBoard = curBoard.makeMove(move)

        if (hasNext) {
            readStepRecursive(reader, node, nextBoard, false, ctx)
        }

        if (hasVar) {
            readStepRecursive(reader, parent, curBoard, false, ctx)
        }

        return true
    }
}