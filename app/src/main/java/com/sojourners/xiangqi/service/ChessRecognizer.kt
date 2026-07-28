package com.sojourners.xiangqi.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import com.sojourners.xiangqi.board.FenParser
import com.sojourners.xiangqi.board.FenValidator
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.Position
import com.sojourners.xiangqi.recognition.PixelBoardDetector
import com.sojourners.xiangqi.ui.bookeditor.ChessBoardScanner
import kotlinx.coroutines.delay

/**
 * 棋盘识别器。
 * 封装 YOLO 识别 + 多帧投票一致性验证 + 像素快速差分。
 * 所有工具函数为 companion 静态方法，便于多处调用。
 */
class ChessRecognizer(
    private val context: Context,
    private val captureManager: ScreenCaptureManager
) {
    /** 屏蔽矩形（截图坐标系）：YOLO 扫描时把该区域涂成黑色，防止小棋盘被误识别 */
    @Volatile
    var maskRectInBitmap: RectF? = null
    companion object {
        private const val TAG = "ChessRecognizer"
        private const val MIN_PIECES = 3
        private const val AD_DETECT_THRESHOLD = 5  // 连续5次FEN非法判定为广告/弹窗界面（约5秒）

        // 连续未检测到棋盘计数（用于广告判定）
        @Volatile
        private var consecutiveNoBoardCount = 0
        // 上次扫描是否是因为"未检测到棋盘"
        @Volatile
        private var lastErrorWasNoBoard = false

        fun resetNoBoardCount() {
            consecutiveNoBoardCount = 0
            lastErrorWasNoBoard = false
        }

        fun countPieces(board: Array<CharArray>): Int {
            var n = 0
            for (r in 0 until 10) for (c in 0 until 9) if (board[r][c] != ' ') n++
            return n
        }

        fun detectPlayerSide(board: Array<CharArray>): Boolean {
            for (r in 5 until 10) for (c in 0 until 9) {
                when (board[r][c]) { 'K' -> return true; 'k' -> return false }
            }
            for (r in 0 until 5) for (c in 0 until 9) {
                when (board[r][c]) { 'K' -> return false; 'k' -> return true }
            }
            return true
        }

        fun findSimpleMove(prev: Array<CharArray>, curr: Array<CharArray>): Move? {
            var fromRow = -1; var fromCol = -1; var fromPiece = ' '
            var toRow = -1; var toCol = -1; var moved = 0
            for (r in 0 until 10) for (c in 0 until 9) {
                if (prev[r][c] != curr[r][c]) {
                    if (prev[r][c] != ' ' && curr[r][c] == ' ') {
                        fromRow = r; fromCol = c; fromPiece = prev[r][c]; moved++
                    } else if (prev[r][c] == ' ' && curr[r][c] != ' ') {
                        toRow = r; toCol = c; moved++
                    } else { moved += 2 }
                }
            }
            return if (moved == 2 && fromRow >= 0 && toRow >= 0)
                Move(Position(fromRow, fromCol), Position(toRow, toCol), fromPiece) else null
        }

        fun boardsEqual(a: Array<CharArray>, b: Array<CharArray>): Boolean {
            for (r in 0 until 10) for (c in 0 until 9) if (a[r][c] != b[r][c]) return false
            return true
        }

        fun masksEqual(a: Array<CharArray>, b: Array<CharArray>): Boolean {
            for (r in 0 until 10) for (c in 0 until 9) if (a[r][c] != b[r][c]) return false
            return true
        }

        fun applyMoveToBoard(board: Array<CharArray>, move: Move): Array<CharArray> {
            val r = Array(10) { i -> board[i].copyOf() }
            r[move.to.row][move.to.col] = r[move.from.row][move.from.col]
            r[move.from.row][move.from.col] = ' '
            return r
        }

        fun engineToYoloMove(move: Move, playerIsRed: Boolean): Move {
            if (playerIsRed) return move
            return move.copy(
                from = Position(9 - move.from.row, 8 - move.from.col),
                to = Position(9 - move.to.row, 8 - move.to.col)
            )
        }

        fun flipIfBlack(board: Array<CharArray>, playerIsRed: Boolean): Array<CharArray> {
            if (playerIsRed) return board
            return Array(10) { r -> val s = board[9 - r]; CharArray(9) { c -> s[8 - c] } }
        }

        fun toColorMask(board: Array<CharArray>): Array<CharArray> {
            return Array(10) { r ->
                CharArray(9) { c ->
                    val ch = board[r][c]
                    if (ch.isUpperCase()) 'R' else if (ch.isLowerCase()) 'r' else ' '
                }
            }
        }
    }

    // ── 核心管道 ──

    /**
     * 防干扰多帧投票识别。
     * 1. 故意延迟 400ms 躲开吃子爆炸/将军闪烁特效
     * 2. 连续截两帧间隔 150ms，分别 ONNX
     * 3. FEN_A == FEN_B 且合法性校验通过才返回
     * 4. FEN不一致时截第三帧，三帧中两帧一致即通过
     * 5. 连续多次未检测到棋盘时返回AdScreen（广告界面）
     */
    suspend fun recognizeStable(): RecognizeOutcome {
        // 先检查是否是广告界面
        if (consecutiveNoBoardCount >= AD_DETECT_THRESHOLD) {
            Log.w(TAG, "判定为广告界面，连续未检测到棋盘${consecutiveNoBoardCount}次")
            return RecognizeOutcome.AdScreen
        }

        delay(100)

        val frameA = captureManager.captureBitmap()
            ?: return if (captureManager.isCaptureBroken) RecognizeOutcome.CaptureBroken else RecognizeOutcome.RetryLater
        val resultA = scanBitmap(frameA) ?: run {
            frameA.recycle()
            return RecognizeOutcome.RetryLater
        }
        frameA.recycle()

        delay(150)
        val frameB = captureManager.captureBitmap()
            ?: return if (captureManager.isCaptureBroken) RecognizeOutcome.CaptureBroken else RecognizeOutcome.RetryLater
        val resultB = scanBitmap(frameB) ?: run {
            frameB.recycle()
            return RecognizeOutcome.RetryLater
        }
        frameB.recycle()

        // 两帧一致 → 通过
        if (resultA.fen == resultB.fen) {
            val validateResult = FenValidator.validate(resultA.boardState.board)
            if (validateResult != null) {
                // FEN非法也计入连续失败（可能是游戏结束界面）
                consecutiveNoBoardCount++
                return RecognizeOutcome.RetryLater
            }
            // FEN合法，成功返回，重置计数器
            consecutiveNoBoardCount = 0
            return RecognizeOutcome.Success(resultA)
        }

        // 两帧不一致 → 截第三帧投票
        delay(150)
        val frameC = captureManager.captureBitmap()
            ?: return if (captureManager.isCaptureBroken) RecognizeOutcome.CaptureBroken else RecognizeOutcome.RetryLater
        val resultC = scanBitmap(frameC) ?: run { frameC.recycle(); return RecognizeOutcome.RetryLater }
        frameC.recycle()

        // 三帧中两帧一致即通过
        val winner = when {
            resultA.fen == resultB.fen -> resultA
            resultA.fen == resultC.fen -> resultA
            resultB.fen == resultC.fen -> resultB
            else -> null
        }

        if (winner != null && FenValidator.validate(winner.boardState.board) == null) {
            // FEN合法，成功返回，重置计数器
            consecutiveNoBoardCount = 0
            return RecognizeOutcome.Success(winner)
        }

        // 三帧都非法时也计入连续失败
        consecutiveNoBoardCount++
        return RecognizeOutcome.RetryLater
    }

    /** 单帧快速识别（人机模式用，省去多帧投票和延时） */
    suspend fun recognizeFast(): RecognizeOutcome {
        val bitmap = captureManager.captureBitmap()
            ?: return if (captureManager.isCaptureBroken) RecognizeOutcome.CaptureBroken else RecognizeOutcome.RetryLater
        val result = scanBitmap(bitmap) ?: run { bitmap.recycle(); return RecognizeOutcome.RetryLater }
        bitmap.recycle()
        return RecognizeOutcome.Success(result)
    }

    /** 运行一次 YOLO 扫描（含 ROI 优化） */
    suspend fun scanBitmap(bitmap: Bitmap): RecognizedResult? {
        // 1) 应用屏蔽：把小棋盘区域涂黑（避免 YOLO 误识别小棋盘的棋子和棋盘）
        val maskedBitmap = applyMask(bitmap)
        val src = maskedBitmap ?: bitmap
        if (maskedBitmap != null) {
        }

        val recognized = if (captureManager.captureRect != null) {
            val rect = captureManager.captureRect!!
            val padX = rect.width() / 16f
            val padY = rect.height() / 18f
            val cropLeft = (rect.left - padX).toInt().coerceAtLeast(0)
            val cropTop = (rect.top - padY).toInt().coerceAtLeast(0)
            val cropped = Bitmap.createBitmap(src, cropLeft, cropTop,
                (rect.right + padX).toInt().coerceAtMost(src.width) - cropLeft,
                (rect.bottom + padY).toInt().coerceAtMost(src.height) - cropTop)
            val result = ChessBoardScanner.scan(cropped, context)
            cropped.recycle()
            if (maskedBitmap != null && maskedBitmap !== bitmap) maskedBitmap.recycle()
            val offsetResult = if (result.boardRect != null) {
                result.copy(boardRect = RectF(
                    result.boardRect!!.left + cropLeft, result.boardRect!!.top + cropTop,
                    result.boardRect!!.right + cropLeft, result.boardRect!!.bottom + cropTop
                ))
            } else result
            offsetResult.toRecognized()
        } else {
            val result = ChessBoardScanner.scan(src, context)
            if (maskedBitmap != null && maskedBitmap !== bitmap) maskedBitmap.recycle()
            if (result.boardRect != null) {
                captureManager.boardScreenRect = result.boardRect
                captureManager.captureRect = result.boardRect
            } else {
                Log.w(TAG, "★YOLO未检测到棋盘，boardScreenRect保持原值: ${captureManager.boardScreenRect}")
            }
            result.toRecognized()
        }

        return recognized
    }

    /** 把屏蔽区域涂黑后返回新 bitmap；无屏蔽则返回 null（调用方继续用原图） */
    private fun applyMask(bitmap: Bitmap): Bitmap? {
        val r = maskRectInBitmap ?: return null
        // 计算交集
        val left = r.left.coerceAtLeast(0f)
        val top = r.top.coerceAtLeast(0f)
        val right = r.right.coerceAtMost(bitmap.width.toFloat())
        val bottom = r.bottom.coerceAtMost(bitmap.height.toFloat())
        if (left >= right || top >= bottom) return null
        return try {
            val copy = bitmap.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(copy)
            val paint = Paint().apply { color = AndroidColor.BLACK; style = Paint.Style.FILL }
            canvas.drawRect(left, top, right, bottom, paint)
            copy
        } catch (e: Exception) {
            Log.e(TAG, "屏蔽小棋盘区域失败", e)
            null
        }
    }

    private fun ChessBoardScanner.ScanResult.toRecognized(): RecognizedResult? {
        if (error != null) {
            Log.w(TAG, "★YOLO扫描失败: error=$error")
            // YOLO任何失败都计入连续失败（可能是弹窗/广告/游戏结束界面）
            consecutiveNoBoardCount++
            lastErrorWasNoBoard = true
            return null
        }
        // 注意：不在这里重置计数器，因为FEN可能非法
        // 只有在recognizeStable()返回Success时才重置

        val pieceCount = countPieces(boardState.board)
        if (pieceCount < MIN_PIECES) {
            Log.w(TAG, "★YOLO棋子太少: pieceCount=$pieceCount < MIN_PIECES=$MIN_PIECES")
            return null
        }
        val side = detectPlayerSide(boardState.board)
        val displayBoard = flipIfBlack(boardState.board, side)
        // redGo 由 LinkService 根据棋谱推导统一决定，不在这里设置
        val resultState = boardState.copy(board = displayBoard)
        val validDetections = detections.filter { it.label != '0' }
        return RecognizedResult(
            board = boardState.board,
            boardState = resultState,
            fen = FenParser.boardToFen(resultState),
            confidence = confidence,
            playerIsRed = side,
            pieceDetections = validDetections,
            boardRect = boardRect,
            boardRectTop = boardRect?.top ?: 0f
        )
    }

    /** 像素掩码快速截图（~1ms），用于等对方状态轮询 */
    suspend fun capturePixelMask(): Array<CharArray>? {
        val bitmap = captureManager.captureBitmap() ?: return null
        val roi = captureManager.boardScreenRect ?: run { bitmap.recycle(); return null }
        return try { PixelBoardDetector.colorMask(bitmap, roi) } finally { bitmap.recycle() }
    }

    }

/** 稳定识别结果 */
data class RecognizedResult(
    val board: Array<CharArray>,
    val boardState: BoardState,
    val fen: String,
    val confidence: Float,
    val playerIsRed: Boolean,
    val pieceDetections: List<com.sojourners.xiangqi.recognition.YoloDetector.Detection> = emptyList(),
    val boardRect: RectF? = null,
    val boardRectTop: Float = 0f
)

/**
 * 识别结果枚举，区分成功、暂时失败、截图断线、广告界面
 */
sealed class RecognizeOutcome {
    /** 识别成功 */
    data class Success(val result: RecognizedResult) : RecognizeOutcome()

    /** 暂时失败（动画/噪声），下次扫描可能成功 */
    object RetryLater : RecognizeOutcome()

    /** 截图断线（MediaProjection失效），需要重连 */
    object CaptureBroken : RecognizeOutcome()

    /** 广告界面（连续多次未检测到棋盘） */
    object AdScreen : RecognizeOutcome()
}
