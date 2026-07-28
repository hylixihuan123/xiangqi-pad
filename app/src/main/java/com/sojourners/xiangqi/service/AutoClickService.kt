package com.sojourners.xiangqi.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/**
 * 无障碍服务 — 用于自动走子时模拟点击
 */
class AutoClickService : AccessibilityService() {

    companion object {
        private const val TAG = "AutoClickService"
        var instance: AutoClickService? = null
            private set

        fun isReady(): Boolean = instance != null

        /** 标记服务是否被系统杀死（非用户主动关闭） */
        var wasKilled: Boolean = false
            private set

        // ── 鸿蒙坐标修正：overlay用的是逻辑坐标，dispatchGesture可能用物理坐标 ──
        private var coordScaleX: Float = 1f
        private var coordScaleY: Float = 1f
        private var coordOffsetY: Float = 0f
        private var coordCalibrated: Boolean = false

        /** 计算鸿蒙坐标修正参数 */
        fun calibrateCoord() {
            val svc = instance ?: return
            try {
                val wm = svc.getSystemService(WINDOW_SERVICE) as WindowManager
                val display = wm.defaultDisplay

                val realMetrics = DisplayMetrics()
                display.getRealMetrics(realMetrics)

                val logicalMetrics = DisplayMetrics()
                display.getMetrics(logicalMetrics)

                coordScaleX = realMetrics.widthPixels.toFloat() / logicalMetrics.widthPixels.toFloat()
                coordScaleY = realMetrics.heightPixels.toFloat() / logicalMetrics.heightPixels.toFloat()

                // 状态栏高度偏移（realMetrics和logicalMetrics的top差值）
                val statusBarHeight = realMetrics.heightPixels - logicalMetrics.heightPixels -
                    (realMetrics.widthPixels - logicalMetrics.widthPixels) // 不精确，暂设0
                coordOffsetY = 0f // 先不加偏移，只修正缩放

                coordCalibrated = true
            } catch (e: Exception) {
                Log.e(TAG, "坐标修正计算失败", e)
                coordScaleX = 1f; coordScaleY = 1f; coordOffsetY = 0f
            }
        }

        /** 修正坐标：overlay已加FLAG_LAYOUT_IN_SCREEN，与dispatchGesture坐标系统一，无需修正 */
        private fun adjustX(x: Float): Float = x
        private fun adjustY(y: Float): Float = y

        /** 模拟点击 */
        fun tap(x: Float, y: Float) {
            instance?.doTap(adjustX(x), adjustY(y)) ?: Log.w(TAG, "无障碍服务未启动")
        }

        /** 模拟拖拽 */
        fun drag(fromX: Float, fromY: Float, toX: Float, toY: Float, durationMs: Long = 300) {
            instance?.doDrag(adjustX(fromX), adjustY(fromY), adjustX(toX), adjustY(toY), durationMs)
                ?: Log.w(TAG, "无障碍服务未启动")
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wasKilled = false
        calibrateCoord()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        wasKilled = true
        super.onDestroy()
    }

    private fun doTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val builder = GestureDescription.Builder()
        builder.addStroke(GestureDescription.StrokeDescription(path, 0, 80))
        dispatchGesture(builder.build(), null, null)
    }

    private fun doDrag(fromX: Float, fromY: Float, toX: Float, toY: Float, durationMs: Long) {
        val path = Path().apply {
            moveTo(fromX, fromY)
            lineTo(toX, toY)
        }
        val builder = GestureDescription.Builder()
        builder.addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
        dispatchGesture(builder.build(), null, null)
    }
}