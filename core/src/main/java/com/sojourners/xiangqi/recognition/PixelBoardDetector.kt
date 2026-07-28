package com.sojourners.xiangqi.recognition

import android.graphics.Bitmap
import android.graphics.RectF

/**
 * 像素颜色采样棋盘检测器。
 *
 * 在已知棋盘 ROI 的前提下，对 90 个交叉点采样像素颜色，
 * 区分红子/黑子/空格。比 YOLO 快 100 倍以上（~1ms vs ~500ms）。
 *
 * 注意：只能检测棋子存在性（颜色），不能区分具体棋子类型（车马炮等）。
 * 棋子类型信息来自上一帧的完整棋盘状态。
 */
object PixelBoardDetector {

    /**
     * 从固定棋盘 ROI 采样 90 个交叉点，返回颜色掩码。
     * @return 10×9 数组，'R'=红子, 'r'=黑子, ' '=空格
     */
    fun colorMask(bitmap: Bitmap, boardRect: RectF): Array<CharArray> {
        val cellW = boardRect.width() / 8f
        val cellH = boardRect.height() / 9f
        val radius = (minOf(cellW, cellH) * 0.12f).toInt().coerceAtLeast(1)

        val mask = Array(10) { CharArray(9) { ' ' } }

        for (r in 0..9) {
            for (c in 0..8) {
                val cx = (boardRect.left + c * cellW).toInt()
                val cy = (boardRect.top + r * cellH).toInt()
                mask[r][c] = sampleColor(bitmap, cx, cy, radius)
            }
        }
        return mask
    }

    /** 采样中心点周围圆形区域的平均颜色并分类 */
    private fun sampleColor(bitmap: Bitmap, cx: Int, cy: Int, radius: Int): Char {
        var totalR = 0L
        var totalG = 0L
        var totalB = 0L
        var count = 0

        val left = (cx - radius).coerceAtLeast(0)
        val top = (cy - radius).coerceAtLeast(0)
        val right = (cx + radius).coerceAtMost(bitmap.width - 1)
        val bottom = (cy + radius).coerceAtMost(bitmap.height - 1)

        for (y in top..bottom) {
            for (x in left..right) {
                // 圆形采样，避免四角棋盘线干扰
                val dx = x - cx
                val dy = y - cy
                if (dx * dx + dy * dy > radius * radius) continue

                val pixel = bitmap.getPixel(x, y)
                totalR += (pixel shr 16) and 0xFF
                totalG += (pixel shr 8) and 0xFF
                totalB += pixel and 0xFF
                count++
            }
        }

        if (count == 0) return ' '

        val avgR = (totalR / count).toInt()
        val avgG = (totalG / count).toInt()
        val avgB = (totalB / count).toInt()
        val brightness = (avgR + avgG + avgB) / 3

        return when {
            // 黑子：低亮度（黑/深绿）
            brightness < 80 -> 'r'
            // 红子：红色通道明显高于绿色和蓝色
            avgR > avgG + 40 && avgR > avgB + 40 && brightness > 90 -> 'R'
            // 空格：棋盘木色背景
            else -> ' '
        }
    }
}
