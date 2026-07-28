package com.sojourners.xiangqi.recognition

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF

/**
 * 基于传统计算机视觉的中国象棋棋盘检测器（无需 ONNX Runtime）。
 *
 * 棋盘定位：灰度图行列投影 → 找暗色线条谷底 → 聚类得到 10 横 9 竖线
 * 棋子分类：颜色分析定红/黑 + 多字体边缘模板匹配定棋子类型
 */
class CvBoardDetector {

    companion object {
        /** 15 类标签，与 YoloDetector 保持一致 */
        val LABELS = charArrayOf('n', 'b', 'a', 'k', 'r', 'c', 'p', 'R', 'N', 'A', 'K', 'B', 'C', 'P')

        /** 棋子中文名（用于模板渲染） */
        private val PIECE_CHARS = charArrayOf(
            '卒', '炮', '車', '馬', '相', '仕', '帥',  // 黑方
            '兵', '砲', '车', '马', '象', '士', '将'   // 红方
        )
        private val PIECE_LABELS = charArrayOf(
            'p', 'c', 'r', 'n', 'b', 'a', 'k',  // 黑方
            'P', 'C', 'R', 'N', 'B', 'A', 'K'   // 红方
        )

        private const val TEMPLATE_SIZE = 48
    }

    // 缓存的模板（首次使用时生成）
    private var templates: Map<Char, Bitmap>? = null

    data class Detection(val label: Char, val rect: RectF, val confidence: Float)

    /**
     * 识别整张截图的棋盘局面
     * @param bitmap 截图
     * @return 10×9 棋盘数组，或 null（检测失败）
     */
    fun detectBoard(bitmap: Bitmap): Array<CharArray>? {
        // 1. 缩小图片以加速处理（最大边 ≤ 1280）
        val scale = 1280f / maxOf(bitmap.width, bitmap.height).toFloat()
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt(),
                (bitmap.height * scale).toInt(),
                true
            )
        } else bitmap

        // 2. 检测棋盘网格线
        val grid = detectGrid(scaled) ?: run {
            if (scaled !== bitmap) scaled.recycle()
            return null
        }
        val (rowLines, colLines) = grid

        // 3. 逐格分类棋子
        val board = Array(10) { CharArray(9) { ' ' } }
        for (r in 0 until 10) {
            val top = rowLines[r]
            val bottom = if (r < 9) rowLines[r + 1] else rowLines[r] + (rowLines[r] - rowLines.getOrElse(r - 1) { 0 })
            for (c in 0 until 9) {
                val left = colLines[c]
                val right = if (c < 8) colLines[c + 1] else colLines[c] + (colLines[c] - colLines.getOrElse(c - 1) { 0 })

                val cellW = right - left
                val cellH = bottom - top
                // 缩小裁剪区域，聚焦棋子中心（棋子直径约为格子的 80%）
                val marginX = (cellW * 0.15f).toInt().coerceAtLeast(1)
                val marginY = (cellH * 0.15f).toInt().coerceAtLeast(1)
                val cropLeft = (left + marginX).coerceIn(0, scaled.width - 1)
                val cropTop = (top + marginY).coerceIn(0, scaled.height - 1)
                val cropW = (right - left - marginX * 2).coerceIn(1, scaled.width - cropLeft)
                val cropH = (bottom - top - marginY * 2).coerceIn(1, scaled.height - cropTop)

                val cell = Bitmap.createBitmap(scaled, cropLeft, cropTop, cropW, cropH)
                board[r][c] = classifyCell(cell)
                cell.recycle()
            }
        }

        if (scaled !== bitmap) scaled.recycle()

        // 验证：至少要有一些棋子
        var pieceCount = 0
        for (r in 0 until 10) for (c in 0 until 9) if (board[r][c] != ' ') pieceCount++
        if (pieceCount < 4) return null

        return board
    }

    /**
     * 行列投影检测棋盘网格
     * @return Pair(10 条横线 Y 坐标, 9 条竖线 X 坐标)，或 null
     */
    private fun detectGrid(bitmap: Bitmap): Pair<IntArray, IntArray>? {
        val w = bitmap.width
        val h = bitmap.height

        val grayPixels = IntArray(w * h)
        bitmap.getPixels(grayPixels, 0, w, 0, 0, w, h)

        fun grayAt(x: Int, y: Int): Int {
            val px = grayPixels[y * w + x]
            return ((px shr 16) and 0xFF) * 77 +
                   ((px shr 8) and 0xFF) * 150 +
                   (px and 0xFF) * 29
        }

        // ═══ 行均值法找横线：（全行平均，网格线即使1px宽也会拉低整行均值） ═══
        val rowMean = IntArray(h) { y ->
            var sum = 0L
            for (x in 0 until w) sum += grayAt(x, y)
            (sum / w).toInt()
        }
        val rowClusters = findDarkRowClusters(rowMean, h)

        val rowLines = findLinesByRansac(rowClusters, 10, h)
        if (rowLines == null) {
            return null
        }

        // ═══ 竖线：在横线位置做行均值 ═══
        val colClusters = mutableListOf<Int>()
        for (row in rowLines) {
            val r0 = (row - 1).coerceAtLeast(0)
            val r1 = (row + 1).coerceAtMost(h - 1)
            for (y in r0..r1) {
                for (x in 1 until w - 1) {
                    val gCenter = grayAt(x, y)
                    val gLeft = grayAt(x - 1, y)
                    val gRight = grayAt(x + 1, y)
                    // 竖线：中心像素明显暗于左右邻居
                    if (gLeft - gCenter > 10000 && gRight - gCenter > 10000 && gCenter < 40000) {
                        colClusters.add(x)
                    }
                }
            }
        }
        colClusters.sort()
        // 聚类
        val colClustered = mutableListOf<Int>()
        if (colClusters.isNotEmpty()) {
            var cs = 0
            for (i in 1..colClusters.size) {
                if (i == colClusters.size || colClusters[i] - colClusters[i - 1] > 4) {
                    colClustered.add(colClusters[(cs + i - 1) / 2])
                    cs = i
                }
            }
        }

        val colLines = findLinesByRansac(colClustered, 9, w)
        if (colLines == null) {
            return null
        }

        return Pair(rowLines, colLines)
    }

    /** 行均值中找暗行簇 */
    private fun findDarkRowClusters(rowMean: IntArray, h: Int): List<Int> {
        val clusters = mutableListOf<Int>()
        // 使用滑动窗口检测局部暗行
        val winSize = h / 30  // 窗口大小
        for (i in winSize until h - winSize) {
            val localSum = rowMean.sliceArray(i - winSize..i + winSize).average()
            // 比局部均值 10% 以上亮度的行视为暗行
            if (rowMean[i] < localSum * 0.92) {
                clusters.add(i)
            }
        }
        // 聚类合并（合并 3px 以内的暗行）
        val result = mutableListOf<Int>()
        if (clusters.isNotEmpty()) {
            var runStart = 0
            for (i in 1..clusters.size) {
                if (i == clusters.size || clusters[i] - clusters[i - 1] > 3) {
                    // 取中间位置
                    result.add(clusters[(runStart + i - 1) / 2])
                    runStart = i
                }
            }
        }
        return result
    }

    /** 从边缘簇中用 RANSAC 找 expectedCount 条等间距线 */
    private fun findLinesByRansac(clusters: List<Int>, expectedCount: Int, imgSize: Int): IntArray? {
        if (clusters.size < expectedCount) return null

        var bestGap = 0
        var bestPhase = 0
        var bestInliers = 0
        val maxTrials = kotlin.math.min(500, clusters.size * clusters.size / 2)
        val rand = java.util.Random()

        val minGap = (imgSize / (expectedCount * 3)).coerceAtLeast(10)
        val maxGap = imgSize / 3

        for (trial in 0 until maxTrials) {
            val i1 = rand.nextInt(clusters.size)
            val i2 = rand.nextInt(clusters.size)
            if (i1 == i2) continue
            val pos1 = clusters[i1]
            val pos2 = clusters[i2]
            val dist = kotlin.math.abs(pos2 - pos1)
            // 穷举两个位置之间可能的网格线间隔数
            val maxSteps = kotlin.math.min(expectedCount, dist / minGap)
            for (steps in 1..maxSteps) {
                val gap = dist / steps
                if (gap < minGap || gap > maxGap) continue

                for (phaseIdx in 0 until kotlin.math.min(3, clusters.size)) {
                    val phase = clusters[phaseIdx] % gap
                    var inliers = 0
                    for (pos in clusters) {
                        val r = ((pos - phase) % gap + gap) % gap
                        if (r < 4 || r > gap - 4) inliers++
                    }
                    if (inliers > bestInliers) {
                        bestInliers = inliers
                        bestGap = gap
                        bestPhase = phase
                    }
                }
            }
        }

        if (bestInliers < expectedCount) return null

        val lines = IntArray(expectedCount) { k ->
            (bestPhase + k * bestGap).coerceIn(0, imgSize - 1)
        }

        val span = lines.last() - lines.first()
        if (span < imgSize * 0.12f) return null
        val gaps = IntArray(expectedCount - 1) { lines[it + 1] - lines[it] }
        val gapMean = gaps.average()
        val cv = kotlin.math.sqrt(gaps.map { (it - gapMean) * (it - gapMean) }.average()) / gapMean
        if (cv > 0.35) return null

        return lines
    }

    /**
     * 对一维投影做滑动窗口均值平滑（低通滤波），压制棋子文字高频纹理
     */
    private fun smoothProjection(proj: FloatArray, radius: Int): FloatArray {
        val n = proj.size
        val result = FloatArray(n)
        var sum = 0.0
        var count = 0
        for (i in 0 until n) {
            if (i < n) {
                sum += proj[i]
                count++
            }
            if (i > radius * 2) {
                sum -= proj[i - radius * 2 - 1]
                count--
            }
            result[i.coerceAtMost(n - 1)] = (sum / count).toFloat()
        }
        // 第二次反向遍历，消除相位偏移
        val result2 = FloatArray(n)
        sum = 0.0
        count = 0
        for (i in n - 1 downTo 0) {
            if (i >= 0) {
                sum += result[i]
                count++
            }
            if (i + radius * 2 + 1 < n) {
                sum -= result[i + radius * 2 + 1]
                count--
            }
            result2[i.coerceIn(0, n - 1)] = (sum / count).toFloat()
        }
        return result2
    }

    /**
     * 在一维投影中找网格线位置
     * 策略1：自相关找网格周期 → 相位对齐
     * 兜底：直接谷底聚类 → 间距统计 → 相位对齐
     */
    private fun findGridLines(proj: FloatArray, expectedCount: Int, isRow: Boolean): IntArray? {
        val n = proj.size

        // ═══ 策略1：自相关 ═══
        val mean = proj.average().toFloat()
        val centered = FloatArray(n) { proj[it] - mean }

        val maxLag = (n * 0.8).toInt()
        val acf = FloatArray(maxLag)
        for (lag in 1 until maxLag) {
            var sum = 0f
            val count = n - lag
            for (i in 0 until count) sum += centered[i] * centered[i + lag]
            acf[lag] = sum / count
        }

        val minPeriod = (n / (expectedCount * 3)).coerceAtLeast(5)
        var bestLag = 0
        var bestPeak = -1f
        for (lag in minPeriod until maxLag - 1) {
            if (acf[lag] > acf[lag - 1] && acf[lag] > acf[lag + 1] && acf[lag] > bestPeak) {
                bestPeak = acf[lag]
                bestLag = lag
            }
        }

        val period: Float
        if (bestLag != 0) {
            period = bestLag.toFloat() / (expectedCount - 1)
        } else {
            // ═══ 兜底：暗行检测 + RANSAC 求周期 ═══
            // 1. 轻度平滑后，找比局部均值低的暗行（阈值宽松）
            val lightSmooth = smoothProjection(proj, (n / 120).coerceIn(3, 8))
            val halfWin = (n / 40).coerceIn(8, 25)
            val darkRows = mutableListOf<Int>()
            for (i in halfWin until n - halfWin) {
                val localAvg = lightSmooth.sliceArray(i - halfWin..i + halfWin).average().toFloat()
                // 只需比局部均值低 3%（投影值已归一化到0-1）
                if (lightSmooth[i] < localAvg * 0.97f && lightSmooth[i] < localAvg - 0.008f) {
                    darkRows.add(i)
                }
            }
            // 2. 合并成暗行簇（网格线通常2-3像素宽）
            val clusters = mutableListOf<Int>()
            var runStart = 0
            for (i in 1..darkRows.size) {
                if (i == darkRows.size || darkRows[i] - darkRows[i - 1] > 3) {
                    var best = darkRows[runStart]
                    for (j in runStart until i) {
                        if (proj[darkRows[j]] < proj[best]) best = darkRows[j]
                    }
                    clusters.add(best)
                    runStart = i
                }
            }
            if (clusters.size < expectedCount) {
                return null
            }

            // 3. RANSAC：随机采样找一致性最好的间距
            var bestGap = 0
            var bestInliers = 0
            val maxTrials = kotlin.math.min(300, clusters.size * clusters.size)
            val rand = java.util.Random()
            for (trial in 0 until maxTrials) {
                val i1 = rand.nextInt(clusters.size)
                val i2 = rand.nextInt(clusters.size)
                if (i1 == i2) continue
                val pos1 = clusters[i1]
                val pos2 = clusters[i2]
                val gapAbs = kotlin.math.abs(pos2 - pos1)
                val steps = kotlin.math.abs(i2 - i1).coerceAtLeast(1)
                val gap = gapAbs / steps
                if (gap < 10 || gap > n / 4) continue
                var inliers = 0
                for (pos in clusters) {
                    val remainder = ((pos - pos1) % gap + gap) % gap
                    if (remainder < 4 || remainder > gap - 4) inliers++
                }
                if (inliers > bestInliers) {
                    bestInliers = inliers
                    bestGap = gap
                }
            }
            if (bestInliers < expectedCount) {
                return null
            }
            period = bestGap.toFloat()
        }

        // ═══ 相位对齐：滑窗找最佳起始位置 ═══
        var bestPhase = 0f
        var bestScore = -1e9f
        val searchRange = period.toInt().coerceAtLeast(2)
        for (phase in 0 until searchRange step 2) {
            var score = 0f
            for (k in 0 until expectedCount) {
                val pos = (phase + k * period).toInt().coerceIn(0, n - 1)
                val halfW = (period * 0.2f).toInt().coerceAtLeast(2)
                val left = (pos - halfW).coerceAtLeast(0)
                val right = (pos + halfW).coerceAtMost(n - 1)
                val localAvg = proj.sliceArray(left..right).average().toFloat()
                score -= localAvg
            }
            if (score > bestScore) {
                bestScore = score
                bestPhase = phase.toFloat()
            }
        }

        // ═══ 构建结果 ═══
        val lines = IntArray(expectedCount) { k ->
            (bestPhase + k * period).toInt().coerceIn(0, n - 1)
        }

        // 验证：总跨度至少占 15%（放宽以适应不同棋盘大小）
        val totalSpan = lines.last() - lines.first()
        val minSpan = n * 0.15f
        if (totalSpan < minSpan) {
            return null
        }

        // 验证间距均匀性（放宽到 0.35）
        val gaps = IntArray(expectedCount - 1) { lines[it + 1] - lines[it] }
        val gapMean = gaps.average()
        val cv = kotlin.math.sqrt(gaps.map { (it - gapMean) * (it - gapMean) }.average()) / gapMean
        if (cv > 0.35) {
            return null
        }

        return lines
    }

    // ═══ 棋子分类 ═══

    /**
     * 单格棋子分类：颜色 + 模板匹配
     */
    private fun classifyCell(cell: Bitmap): Char {
        val w = cell.width
        val h = cell.height
        if (w < 4 || h < 4) return ' '

        val pixels = IntArray(w * h)
        cell.getPixels(pixels, 0, w, 0, 0, w, h)

        // 统计红色和暗色像素比例
        var redCount = 0
        var darkCount = 0
        var bgCount = 0
        val total = w * h

        for (p in pixels) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val gray = (r * 77 + g * 150 + b * 29) / 256

            if (gray > 160 && r > g && r > b) {
                bgCount++
            } else if (r > g + 30 && r > b + 30 && r > 120) {
                redCount++
            } else if (gray < 100) {
                darkCount++
            }
        }

        val redRatio = redCount.toFloat() / total
        val darkRatio = darkCount.toFloat() / total
        val bgRatio = bgCount.toFloat() / total

        // 大部分是背景色 → 空格
        if (bgRatio > 0.7f && redRatio < 0.05f && darkRatio < 0.05f) return ' '

        val isRed = redRatio > darkRatio * 1.5f
        if (!isRed && darkRatio < 0.03f && redRatio < 0.03f) return ' '

        val candidateLabels = if (isRed) {
            charArrayOf('K', 'A', 'B', 'N', 'R', 'C', 'P')
        } else {
            charArrayOf('k', 'a', 'b', 'n', 'r', 'c', 'p')
        }

        // 模板匹配
        val temps = getTemplates()
        var bestLabel = ' '
        var bestScore = 0.0

        for (label in candidateLabels) {
            val template = temps[label] ?: continue
            val score = matchTemplate(cell, template)
            if (score > bestScore) {
                bestScore = score
                bestLabel = label
            }
        }

        return if (bestScore > 0.15) bestLabel else if (isRed) 'P' else 'p'
    }

    /**
     * 生成/获取模板（首次调用时渲染，后续复用）
     */
    private fun getTemplates(): Map<Char, Bitmap> {
        templates?.let { return it }

        val map = mutableMapOf<Char, Bitmap>()
        val fonts = listOf(
            android.graphics.Typeface.DEFAULT_BOLD,
            android.graphics.Typeface.SERIF,
            android.graphics.Typeface.create("DroidSansFallback", android.graphics.Typeface.NORMAL)
        )

        for (i in PIECE_CHARS.indices) {
            val ch = PIECE_CHARS[i]
            val label = PIECE_LABELS[i]
            val size = TEMPLATE_SIZE

            val combined = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(combined)

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            canvas.drawCircle(size / 2f, size / 2f, size / 2f - 1, bgPaint)

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            canvas.drawCircle(size / 2f, size / 2f, size / 2f - 1, borderPaint)

            // 多字体叠加渲染
            for (fi in fonts.indices) {
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.typeface = fonts[fi]
                    color = Color.BLACK
                    textSize = size * 0.65f
                    textAlign = Paint.Align.CENTER
                }
                val textY = size / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
                canvas.drawText(ch.toString(), size / 2f, textY, textPaint)
            }

            // 转为边缘图
            val edgePixels = IntArray(size * size)
            combined.getPixels(edgePixels, 0, size, 0, 0, size, size)
            val edgeBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val edgeVals = IntArray(size * size)
            for (y in 1 until size - 1) {
                for (x in 1 until size - 1) {
                    val idx = y * size + x
                    val g = (edgePixels[idx] and 0xFF).toInt()
                    val gL = (edgePixels[idx - 1] and 0xFF).toInt()
                    val gR = (edgePixels[idx + 1] and 0xFF).toInt()
                    val gU = (edgePixels[idx - size] and 0xFF).toInt()
                    val gD = (edgePixels[idx + size] and 0xFF).toInt()
                    val edge = (kotlin.math.abs(g - gL) + kotlin.math.abs(g - gR) +
                                kotlin.math.abs(g - gU) + kotlin.math.abs(g - gD)).coerceAtMost(255)
                    edgeVals[idx] = (255 shl 24) or (edge shl 16) or (edge shl 8) or edge
                }
            }
            edgeBmp.setPixels(edgeVals, 0, size, 0, 0, size, size)
            map[label] = edgeBmp
            combined.recycle()
        }

        templates = map
        return map
    }

    /**
     * 归一化互相关模板匹配
     * @return 0~1 的相似度分数
     */
    private fun matchTemplate(cell: Bitmap, template: Bitmap): Double {
        val tSize = template.width
        val scaled = Bitmap.createScaledBitmap(cell, tSize, tSize, true)

        val cellPixels = IntArray(tSize * tSize)
        val tempPixels = IntArray(tSize * tSize)
        scaled.getPixels(cellPixels, 0, tSize, 0, 0, tSize, tSize)
        template.getPixels(tempPixels, 0, tSize, 0, 0, tSize, tSize)

        var sumA = 0.0
        var sumB = 0.0
        for (i in cellPixels.indices) {
            sumA += (cellPixels[i] and 0xFF).toDouble()
            sumB += (tempPixels[i] and 0xFF).toDouble()
        }
        val meanA = sumA / cellPixels.size
        val meanB = sumB / tempPixels.size

        var num = 0.0
        var denA = 0.0
        var denB = 0.0
        for (i in cellPixels.indices) {
            val a = (cellPixels[i] and 0xFF) - meanA
            val b = (tempPixels[i] and 0xFF) - meanB
            num += a * b
            denA += a * a
            denB += b * b
        }

        scaled.recycle()
        val den = kotlin.math.sqrt(denA * denB)
        return if (den > 0.001) (num / den).coerceIn(0.0, 1.0) else 0.0
    }

    fun close() {
        templates?.values?.forEach { it.recycle() }
        templates = null
    }
}
