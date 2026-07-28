package com.sojourners.xiangqi.service

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.content.Context
import android.view.View
import android.view.WindowManager
import com.sojourners.xiangqi.model.Move
import kotlinx.coroutines.delay

/**
 * 无障碍点击管理器。
 * 封装 AutoClickService 调用 + 坐标映射 + 点击后三段验证。
 */
class ChessAutomator(
    private val context: Context,
    private val windowManager: WindowManager?,
    private val density: Float,
    private val delaySecondsProvider: () -> Int = { 0 }
) {
    companion object {
        private const val TAG = "ChessAutomator"
    }

    enum class ClickResult {
        SUCCESS,              // C==B，走子成功
        FAILED_NO_CHANGE,     // C==A，点击未生效
        OPPONENT_STOLE,       // B→C 是对方合法走子
        ANOMALY               // 异常盘面
    }

    private var tapMarkerView: View? = null
    private var pieceMarkerView: View? = null
    private var clickDiagView: View? = null

    /**
     * 执行走子：起手点击 + 300ms间隔 + 落手点击。
     * 使用 boardRect 坐标映射。
     * @param delayProvider 走子前延时秒数提供器（lambda，运行时实时读取最新值）
     */
    suspend fun executeMove(
        move: Move,
        playerIsRed: Boolean,
        boardRect: RectF?,
        captureScale: Float,
        captureScaleY: Float,
        delayProvider: () -> Int = { 0 }
    ): Boolean {
        if (boardRect == null) { Log.e(TAG, "棋盘ROI未检测到"); return false }
        if (!AutoClickService.isReady()) { Log.e(TAG, "无障碍服务未启用"); return false }

        val fromRow: Int; val fromCol: Int; val toRow: Int; val toCol: Int
        if (playerIsRed) {
            fromRow = move.from.row; fromCol = move.from.col
            toRow = move.to.row; toCol = move.to.col
        } else {
            fromRow = 9 - move.from.row; fromCol = 8 - move.from.col
            toRow = 9 - move.to.row; toCol = 8 - move.to.col
        }

        val scaleX = 1f / captureScale
        val scaleY = 1f / captureScaleY
        val cellW = boardRect.width() / 8f
        val cellH = boardRect.height() / 9f
        val fromX = (boardRect.left + fromCol * cellW) * scaleX
        val fromY = (boardRect.top + fromRow * cellH) * scaleY
        val toX = (boardRect.left + toCol * cellW) * scaleX
        val toY = (boardRect.top + toRow * cellH) * scaleY

        // 实时读取延时设置（不缓存到参数，确保点击按钮立即生效）
        val delaySeconds = delayProvider()
        if (delaySeconds > 0) {
            delay(delaySeconds * 1000L)
        }
        AutoClickService.tap(fromX, fromY)
        delay(200)
        AutoClickService.tap(toX, toY)
        delay(50)
        return true
    }

    /** 三段验证：C==B成功 / C==A失败 / 对方抢走 / 异常 */
    fun verifyAfterClick(
        boardA: Array<CharArray>,
        boardB: Array<CharArray>,
        boardC: Array<CharArray>
    ): ClickResult {
        return when {
            ChessRecognizer.boardsEqual(boardC, boardB) -> {
                ClickResult.SUCCESS
            }
            ChessRecognizer.boardsEqual(boardC, boardA) -> {
                Log.w(TAG, "验证: C==A 失败"); ClickResult.FAILED_NO_CHANGE
            }
            else -> {
                val candidate = ChessRecognizer.findSimpleMove(boardB, boardC)
                if (candidate != null) {
                    ClickResult.OPPONENT_STOLE
                } else {
                    Log.w(TAG, "验证: 异常"); ClickResult.ANOMALY
                }
            }
        }
    }

    // ── 调试圆圈 ──

    fun showTapMarkers(fromX: Float, fromY: Float, toX: Float, toY: Float) {
        hideTapMarkers()
        val wm = windowManager ?: return
        try {
            val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else { @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            val r = (12 * density); val sw = (3 * density)
            val pf = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFF4444.toInt(); style = android.graphics.Paint.Style.STROKE; strokeWidth = sw
            }
            val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF44FF44.toInt(); style = android.graphics.Paint.Style.STROKE; strokeWidth = sw
            }
            val pff = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x44FF4444.toInt(); style = android.graphics.Paint.Style.FILL
            }
            val ptf = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x4444FF44.toInt(); style = android.graphics.Paint.Style.FILL
            }
            tapMarkerView = object : View(context) {
                override fun onDraw(c: android.graphics.Canvas) {
                    super.onDraw(c)
                    c.drawCircle(fromX, fromY, r, pff); c.drawCircle(fromX, fromY, r, pf)
                    c.drawCircle(toX, toY, r, ptf); c.drawCircle(toX, toY, r, pt)
                }
            }
            wm.addView(tapMarkerView, params)
        } catch (e: Exception) { Log.e(TAG, "调试圆圈失败", e) }
    }

    fun hideTapMarkers() {
        tapMarkerView?.let {
            try { windowManager?.removeView(it) } catch (_: Exception) {}
        }
        tapMarkerView = null
    }

    /** 走子诊断：在点击坐标处画黄色十字标记，800ms后自动消失 */
    private fun showClickDiag(fromX: Float, fromY: Float, toX: Float, toY: Float) {
        hideClickDiag()
        val wm = windowManager ?: return
        try {
            val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            val crossLen = (12 * density)
            val strokeW = (2 * density)
            val paintFrom = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFF00.toInt(); style = android.graphics.Paint.Style.STROKE; strokeWidth = strokeW
            }
            val paintTo = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF00FFFF.toInt(); style = android.graphics.Paint.Style.STROKE; strokeWidth = strokeW
            }
            clickDiagView = object : View(context) {
                override fun onDraw(c: android.graphics.Canvas) {
                    super.onDraw(c)
                    // 黄色十字 = 起手坐标
                    c.drawLine(fromX - crossLen, fromY, fromX + crossLen, fromY, paintFrom)
                    c.drawLine(fromX, fromY - crossLen, fromX, fromY + crossLen, paintFrom)
                    // 青色十字 = 落手坐标
                    c.drawLine(toX - crossLen, toY, toX + crossLen, toY, paintTo)
                    c.drawLine(toX, toY - crossLen, toX, toY + crossLen, paintTo)
                }
            }
            wm.addView(clickDiagView, params)
            // 不自动消失，下次走子时会先隐藏旧的再画新的
        } catch (e: Exception) { Log.e(TAG, "走子诊断标记失败", e) }
    }

    fun hideClickDiag() {
        clickDiagView?.let {
            try { windowManager?.removeView(it) } catch (_: Exception) {}
        }
        clickDiagView = null
    }

    /** 用与executeMove相同公式画棋子圈+boardRect4角(黄色大圈) */
    fun showAllPieceMarkers(
        board: Array<CharArray>,
        playerIsRed: Boolean,
        boardRect: RectF,
        captureScale: Float,
        captureScaleY: Float
    ) {
        hideAllPieceMarkers()
        val wm = windowManager ?: return
        try {
            val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else { @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                layoutType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            val r = (10 * density)
            val cornerR = (14 * density)
            val redPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFF4444.toInt(); style = android.graphics.Paint.Style.STROKE; strokeWidth = (2 * density)
            }
            val blackPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF4488FF.toInt(); style = android.graphics.Paint.Style.STROKE; strokeWidth = (2 * density)
            }
            val cornerPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFF00.toInt(); style = android.graphics.Paint.Style.STROKE; strokeWidth = (3 * density)
            }
            val cornerFillPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x44FFFF00.toInt(); style = android.graphics.Paint.Style.FILL
            }

            val scaleX = 1f / captureScale
            val scaleY = 1f / captureScaleY
            val cellW = boardRect.width() / 8f
            val cellH = boardRect.height() / 9f

            val markers = mutableListOf<Triple<Float, Float, Boolean>>()
            for (row in 0..9) {
                for (col in 0..8) {
                    val ch = board[row][col]
                    val fromCol = if (playerIsRed) col else 8 - col
                    val fromRow = if (playerIsRed) row else 9 - row
                    val x = (boardRect.left + fromCol * cellW) * scaleX
                    val y = (boardRect.top + fromRow * cellH) * scaleY
                    if (ch != ' ') markers.add(Triple(x, y, ch.isUpperCase()))
                }
            }

            // boardRect的4个角
            val corners = listOf(
                boardRect.left * scaleX to boardRect.top * scaleY,
                boardRect.right * scaleX to boardRect.top * scaleY,
                boardRect.left * scaleX to boardRect.bottom * scaleY,
                boardRect.right * scaleX to boardRect.bottom * scaleY
            )

            pieceMarkerView = object : View(context) {
                override fun onDraw(c: Canvas) {
                    super.onDraw(c)
                    for (m in markers) {
                        val paint = if (m.third) redPaint else blackPaint
                        c.drawCircle(m.first, m.second, r, paint)
                    }
                    for (corner in corners) {
                        c.drawCircle(corner.first, corner.second, cornerR, cornerFillPaint)
                        c.drawCircle(corner.first, corner.second, cornerR, cornerPaint)
                    }
                }
            }
            wm.addView(pieceMarkerView, params)
        } catch (e: Exception) { Log.e(TAG, "全部棋子标记失败", e) }
    }

    fun hideAllPieceMarkers() {
        pieceMarkerView?.let {
            try { windowManager?.removeView(it) } catch (_: Exception) {}
        }
        pieceMarkerView = null
    }
}