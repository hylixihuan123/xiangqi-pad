package com.sojourners.xiangqi.recognition

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 基于投影法的棋盘网格交叉点检测器。
 *
 * 对棋盘区域的像素做行列亮度投影，找到暗色格线对应的波谷位置，
 * 再用 RANSAC 拟合等间距的 10×9 网格线。
 *
 * 纯 Kotlin 实现，输入为 IntArray（ARGB 像素），方便单元测试。
 * 生产环境通过 Bitmap 适配层调用。
 */
object GridIntersectionDetector {

    /** 检测结果：10 条横线 Y 坐标 + 9 条竖线 X 坐标（升序） */
    data class GridLines(
        val rowLines: IntArray,  // length = 10
        val colLines: IntArray   // length = 9
    ) {
        val cellW: Float get() = (colLines.last() - colLines.first()).toFloat() / 8f
        val cellH: Float get() = (rowLines.last() - rowLines.first()).toFloat() / 9f

        /** 计算任意交叉点 (row, col) 的坐标 */
        fun intersection(row: Int, col: Int): Pair<Float, Float> {
            val x = colLines.first() + col * cellW
            val y = rowLines.first() + row * cellH
            return Pair(x, y)
        }

        override fun equals(other: Any?): Boolean {
            if (other !is GridLines) return false
            return rowLines.contentEquals(other.rowLines) && colLines.contentEquals(other.colLines)
        }

        override fun hashCode(): Int = rowLines.contentHashCode() * 31 + colLines.contentHashCode()
    }

    /**
     * 从 ARGB 像素数组检测棋盘网格线。
     *
     * @param pixels ARGB 像素，行优先排列，长度 = width × height
     * @param width  图片宽度
     * @param height 图片高度
     * @return 网格线位置，或 null（检测失败）
     */
    fun detect(pixels: IntArray, width: Int, height: Int): GridLines? {
        require(pixels.size == width * height) { "像素数组长度与宽高不匹配" }

        // 1. 灰度化
        val gray = IntArray(pixels.size) { i ->
            val p = pixels[i]
            (((p shr 16) and 0xFF) * 77 + ((p shr 8) and 0xFF) * 150 + (p and 0xFF) * 29) / 256
        }

        // 2. 行列亮度投影
        val rowProj = FloatArray(height) { y ->
            var sum = 0L
            val base = y * width
            for (x in 0 until width) sum += gray[base + x]
            sum.toFloat() / width
        }
        val colProj = FloatArray(width) { x ->
            var sum = 0L
            for (y in 0 until height) sum += gray[y * width + x]
            sum.toFloat() / height
        }

        // 3. 检测网格线
        val rowLines = findGridLines(rowProj, expectedCount = 10, imgSize = height) ?: return null
        val colLines = findGridLines(colProj, expectedCount = 9, imgSize = width) ?: return null

        return GridLines(rowLines, colLines)
    }

    /** 从 Android Bitmap 检测（生产环境适配层） */
    fun detect(bitmap: Bitmap): GridLines? {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return detect(pixels, w, h)
    }

    // ═══ 内部实现 ═══

    /** 平滑投影 → 高通滤波去趋势 → 找波谷 → 聚类 → RANSAC 拟合 → 微调 */
    private fun findGridLines(proj: FloatArray, expectedCount: Int, imgSize: Int): IntArray? {
        val radius = (imgSize / 80).coerceIn(2, 10)
        val smoothed = smooth(proj, radius)
        // 高通滤波：用大窗口平滑提取亮度趋势，减去趋势消除不均匀光照
        val trendRadius = (imgSize / 10).coerceIn(20, 80)
        val trend = smooth(smoothed, trendRadius)
        val highpass = FloatArray(smoothed.size) { smoothed[it] - trend[it] }
        val clusterDist = (imgSize / 25).coerceIn(8, 25)
        // 自适应百分位阈值：从10%逐步放宽到25%，直到聚类后有足够簇
        val percentiles = intArrayOf(10, 15, 20, 25)
        for (pct in percentiles) {
            val valleys = findValleysByPercentile(highpass, pct)
            if (valleys.size < expectedCount) {
                continue
            }
            val clusters = clusterNearby(valleys, distance = clusterDist)
            if (clusters.size >= expectedCount) {
                val fitted = fitByRansac(clusters, expectedCount, imgSize)
                if (fitted != null) {
                    return snapToNearestValley(fitted, clusters, imgSize)
                }
            }
        }
        return null
    }

    /** 双向滑动窗口平滑 */
    private fun smooth(data: FloatArray, radius: Int): FloatArray {
        if (radius <= 0) return data
        val n = data.size
        val tmp = FloatArray(n)
        var sum = 0.0
        var cnt = 0
        for (i in 0 until n) {
            if (i < n) { sum += data[i]; cnt++ }
            if (i > radius * 2) { sum -= data[i - radius * 2 - 1]; cnt-- }
            tmp[i] = (sum / cnt).toFloat()
        }
        val result = FloatArray(n)
        sum = 0.0; cnt = 0
        for (i in n - 1 downTo 0) {
            if (i >= 0) { sum += tmp[i]; cnt++ }
            if (i + radius * 2 + 1 < n) { sum -= tmp[i + radius * 2 + 1]; cnt-- }
            result[i] = (sum / cnt).toFloat()
        }
        return result
    }

    /** 取投影中最暗的 pct% 位置作为格线候选（百分位阈值） */
    private fun findValleysByPercentile(data: FloatArray, pct: Int): List<Int> {
        val sorted = data.sortedArray()
        val threshold = sorted[(sorted.size * pct / 100).coerceIn(0, sorted.size - 1)]
        val candidates = mutableListOf<Int>()
        for (i in data.indices) {
            if (data[i] <= threshold) candidates.add(i)
        }
        return candidates
    }

    /** 合并间距 ≤ distance 的相邻波谷，取最低值 */
    private fun clusterNearby(points: List<Int>, distance: Int): List<Int> {
        if (points.isEmpty()) return emptyList()
        val result = mutableListOf<Int>()
        var runStart = 0
        for (i in 1..points.size) {
            if (i == points.size || points[i] - points[i - 1] > distance) {
                result.add(points.subList(runStart, i).min())
                runStart = i
            }
        }
        return result
    }

    /** RANSAC 拟合等间距网格线 */
    private fun fitByRansac(clusters: List<Int>, expectedCount: Int, imgSize: Int): IntArray? {
        var bestScore = 0
        var bestLines: IntArray? = null
        val maxTrials = minOf(500, clusters.size * clusters.size / 2)
        val rand = kotlin.random.Random
        val minGap = (imgSize / (expectedCount * 3)).coerceAtLeast(5)
        val maxGap = imgSize / 3

        for (trial in 0 until maxTrials) {
            val i1 = rand.nextInt(clusters.size)
            val i2 = rand.nextInt(clusters.size)
            if (i1 == i2) continue
            val pos1 = clusters[i1]
            val pos2 = clusters[i2]
            val dist = abs(pos2 - pos1)
            val maxSteps = minOf(expectedCount, dist / minGap)
            for (steps in 1..maxSteps) {
                val gap = dist / steps
                if (gap < minGap || gap > maxGap) continue
                for (phaseIdx in 0 until minOf(5, clusters.size)) {
                    val phase = clusters[phaseIdx] % gap
                    var inliers = 0
                    for (c in clusters) {
                        val r = ((c - phase) % gap + gap) % gap
                        if (r < gap * 0.25f || r > gap * 0.75f) inliers++
                    }
                    if (inliers > bestScore) {
                        bestScore = inliers
                        bestLines = IntArray(expectedCount) { k -> (phase + k * gap).coerceIn(0, imgSize - 1) }
                    }
                }
            }
        }

        return bestLines?.takeIf {
            val span = it.last() - it.first()
            span >= imgSize * 0.1f
        }
    }

    /** 将 RANSAC 拟合线吸附到最近的波谷，提升精度 */
    private fun snapToNearestValley(lines: IntArray, clusters: List<Int>, imgSize: Int): IntArray {
        val searchRadius = ((lines[1] - lines[0]) * 0.3f).toInt().coerceAtLeast(3)
        val snapped = IntArray(lines.size)
        for (i in lines.indices) {
            val expected = lines[i]
            var best = expected
            var bestDist = Int.MAX_VALUE
            for (c in clusters) {
                val d = abs(c - expected)
                if (d < bestDist && d < searchRadius) { bestDist = d; best = c }
            }
            snapped[i] = best.coerceIn(0, imgSize - 1)
        }
        return snapped
    }
}
