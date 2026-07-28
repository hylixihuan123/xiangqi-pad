package com.sojourners.xiangqi.recognition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import ai.onnxruntime.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.PriorityQueue

/**
 * 基于 YOLOv11 ONNX 模型的中国象棋棋盘检测器。
 * 单个模型一步完成棋盘定位 + 棋子识别，替代原来的三模型流水线。
 *
 * 移植自 public-Xiangqi-master (Java AWT → Android Bitmap)
 */
class YoloDetector(private val context: Context) {

    // ═══ 常量 ═══

    companion object {
        private const val MODEL_PATH = "models/xiangqi/yolov11.onnx"
        private const val SIZE = 640
        private const val CONFIDENCE = 0.5f
        private const val IOU_THRESHOLD = 0.45
        private const val PADDING = 0.8f

        /** 15 类标签：黑方 7 子 + 红方 7 子 + 棋盘框 */
        val LABELS = charArrayOf('n', 'b', 'a', 'k', 'r', 'c', 'p', 'R', 'N', 'A', 'K', 'B', 'C', 'P', '0')
        private const val NUM_CLASSES = 15
        private const val STRIDE = 4 + NUM_CLASSES

            }

    // ═══ ONNX ═══

    private var ortEnv: OrtEnvironment? = null
    private var session: OrtSession? = null
    @Volatile private var loaded = false
    @Volatile private var initFailed = false
    private var initError: String? = null
    private val initLock = Any()

    fun initialize() {
        if (loaded || initFailed) return
        synchronized(initLock) {
            if (loaded || initFailed) return
            try {
                // 先加载主库再加载 JNI 桥（顺序不能反）
                try { System.loadLibrary("onnxruntime") } catch (_: UnsatisfiedLinkError) {}
                try { System.loadLibrary("onnxruntime4j_jni") } catch (_: UnsatisfiedLinkError) {}
                ortEnv = OrtEnvironment.getEnvironment()
                // 复制模型到缓存目录，从文件路径加载（避免内存峰值）
                val cacheFile = java.io.File(context.cacheDir, "yolov11.onnx")
                if (!cacheFile.exists()) {
                    context.assets.open(MODEL_PATH).use { input ->
                        cacheFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                }
                val sessionOptions = OrtSession.SessionOptions()
                session = ortEnv!!.createSession(cacheFile.absolutePath, sessionOptions)
                loaded = true
            } catch (e: Exception) {
                initFailed = true
                initError = e.message
                android.util.Log.e("YoloDetector", "模型加载失败: ${e.message}", e)
            }
        }
    }

    fun isLoaded(): Boolean = loaded
    fun getInitError(): String? = initError
    fun markInitFailed(reason: String) {
        synchronized(initLock) {
            if (!loaded) {
                initFailed = true
                initError = reason
            }
        }
    }

    // ═══ 核心 API ═══

    data class Detection(val label: Char, val rect: RectF, val confidence: Float)

    /**
     * 从照片 Bitmap 识别棋盘局面
     * @return 10×9 棋盘数组，或 null（检测失败）
     */
    fun detectBoard(photo: Bitmap): Array<CharArray>? {
        return detectBoardWithRect(photo)?.first
    }

    /** 一次推理同时返回棋盘数组、棋盘矩形和所有棋子检测结果 */
    fun detectBoardWithRect(photo: Bitmap): Triple<Array<CharArray>, RectF, List<Detection>>? {
        if (!loaded && !initFailed) initialize()
        if (!loaded) return null

        val detections = predict(photo) ?: return null

        val boardRect = findBoardRect(detections) ?: return null

        val board = Array(10) { CharArray(9) { ' ' } }
        val pieceW = boardRect.width() / 8f
        val pieceH = boardRect.height() / 9f

        // 先收集每个格子的所有检测（用于去重）
        val cellDetections = mutableMapOf<Pair<Int, Int>, MutableList<Detection>>()

        for (d in detections) {
            if (d.label == '0') continue
            val cx = d.rect.centerX()
            val cy = d.rect.centerY()
            val j = ((cx - (boardRect.left - pieceW / 2f)) / pieceW).toInt()
            val i = ((cy - (boardRect.top - pieceH / 2f)) / pieceH).toInt()
            if (i in 0..9 && j in 0..8) {
                cellDetections.getOrPut(Pair(i, j)) { mutableListOf() }.add(d)
            }
        }

        // 对每个格子取置信度最高的检测
        for ((cell, dlist) in cellDetections) {
            val best = dlist.maxByOrNull { it.confidence }
            if (best != null) {
                board[cell.first][cell.second] = best.label
            }
        }

        return Triple(board, boardRect, detections)
    }

    /**
     * 查找棋盘区域（用于连线截图定位）
     * @return 棋盘矩形在原图上的坐标，或 null
     */
    fun findBoardRect(photo: Bitmap): RectF? {
        if (!loaded && !initFailed) initialize()
        if (!loaded) return null

        val detections = predict(photo) ?: return null
        val boardR = findBoardRect(detections) ?: return null

        // 扩展棋盘区域（PADDING 比例留边给棋子检测）
        val pw = boardR.width() / 8f * PADDING
        val ph = boardR.height() / 9f * PADDING
        boardR.left = (boardR.left - pw).coerceAtLeast(0f)
        boardR.top = (boardR.top - ph).coerceAtLeast(0f)
        boardR.right = (boardR.right + pw).coerceAtMost(photo.width.toFloat())
        boardR.bottom = (boardR.bottom + ph).coerceAtMost(photo.height.toFloat())
        return boardR
    }

    fun close() {
        session?.close()
        ortEnv?.close()
        ortEnv = null
        session = null
        loaded = false
    }

    // ═══ 内部实现 ═══

    private fun findBoardRect(detections: List<Detection>): RectF? {
        var best: RectF? = null
        var bestArea = 0f
        for (d in detections) {
            if (d.label == '0') {
                val area = d.rect.width() * d.rect.height()
                if (area > bestArea) {
                    bestArea = area
                    // RectF 存储的是中心点 + 宽高，转为左上角 + 宽高
                    best = RectF(
                        d.rect.centerX() - d.rect.width() / 2f,
                        d.rect.centerY() - d.rect.height() / 2f,
                        d.rect.centerX() + d.rect.width() / 2f,
                        d.rect.centerY() + d.rect.height() / 2f
                    )
                }
            }
        }
        return best
    }

    private fun predict(image: Bitmap): List<Detection>? {
        val session = session ?: return null
        val env = ortEnv ?: return null

        try {
            // 计算缩放比例：长边缩放到 SIZE
            val rate = SIZE.toFloat() / maxOf(image.width, image.height).toFloat()

            // 预处理
            val inputArray = preprocess(image, rate)

            // 推理
            val inputName = session.inputNames.first()
            val inputTensor = OnnxTensor.createTensor(env, arrayOf(inputArray))

            val output = session.run(mapOf(inputName to inputTensor))
            inputTensor.close()

            val resultTensor = output.firstOrNull()?.value as? OnnxTensor ?: run {
                output.close()
                return null
            }

            val result = try {
                parseOutput(resultTensor.floatBuffer, image, rate)
            } finally {
                output.close()
            }

            return result
        } catch (e: Exception) {
            android.util.Log.e("YoloDetector", "推理失败", e)
            return null
        }
    }

    /** Bitmap → float[3][640][640] letterbox */
    private fun preprocess(image: Bitmap, rate: Float): Array<Array<FloatArray>> {
        val destW = (image.width * rate).toInt()
        val destH = (image.height * rate).toInt()

        val resized = Bitmap.createScaledBitmap(image, destW, destH, true)

        val pixels = IntArray(destW * destH)
        resized.getPixels(pixels, 0, destW, 0, 0, destW, destH)

        val leftMargin = (SIZE - destW) / 2
        val topMargin = (SIZE - destH) / 2
        val gray = 114f / 255f

        val arr = Array(3) { Array(SIZE) { FloatArray(SIZE) } }
        for (y in 0 until SIZE) {
            for (x in 0 until SIZE) {
                if (y >= topMargin && x >= leftMargin && y < topMargin + destH && x < leftMargin + destW) {
                    val px = pixels[(y - topMargin) * destW + (x - leftMargin)]
                    arr[0][y][x] = ((px shr 16) and 0xFF) / 255f
                    arr[1][y][x] = ((px shr 8) and 0xFF) / 255f
                    arr[2][y][x] = (px and 0xFF) / 255f
                } else {
                    arr[0][y][x] = gray
                    arr[1][y][x] = gray
                    arr[2][y][x] = gray
                }
            }
        }
        return arr
    }

    /** 解析 YOLOv11 输出格式 (stride = 4 + numClasses, 输出已转置) */
    private fun parseOutput(buffer: FloatBuffer, image: Bitmap, rate: Float): List<Detection> {
        val output = FloatArray(buffer.limit())
        buffer.get(output)

        val xPadding = (SIZE - image.width * rate) / 2f
        val yPadding = (SIZE - image.height * rate) / 2f

        val size = output.size / STRIDE
        val candidates = mutableListOf<Detection>()

        for (i in 0 until size) {
            val base = i * STRIDE

            var maxClass = 0f
            var maxIndex = 0
            for (c in 0 until NUM_CLASSES) {
                val idx = reshape(base + c + 4, STRIDE, size)
                if (idx < output.size && output[idx] > maxClass) {
                    maxClass = output[idx]
                    maxIndex = c
                }
            }

            if (maxClass > CONFIDENCE) {
                val xIdx = reshape(base, STRIDE, size)
                val yIdx = reshape(base + 1, STRIDE, size)
                val wIdx = reshape(base + 2, STRIDE, size)
                val hIdx = reshape(base + 3, STRIDE, size)

                if (xIdx < output.size && yIdx < output.size && wIdx < output.size && hIdx < output.size) {
                    // YOLO 输出是中心点格式 (cx, cy, w, h)，转换为 RectF(left, top, right, bottom)
                    val cx = (output[xIdx] - xPadding) / rate
                    val cy = (output[yIdx] - yPadding) / rate
                    val w = output[wIdx] / rate
                    val h = output[hIdx] / rate
                    candidates.add(Detection(
                        LABELS[maxIndex],
                        RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f),
                        maxClass
                    ))
                }
            }
        }

        return nms(candidates)
    }

    /** YOLOv11 转置索引映射 */
    private fun reshape(i: Int, stride: Int, size: Int): Int {
        val n = i / stride
        val m = i % stride
        return n + m * size
    }

    /** 按类别分组 NMS (Non-Maximum Suppression) */
    private fun nms(list: List<Detection>): List<Detection> {
        val results = mutableListOf<Detection>()

        for (k in 0 until NUM_CLASSES) {
            val label = LABELS[k]
            val pq = PriorityQueue<Detection>(50) { a, b ->
                b.confidence.compareTo(a.confidence)
            }
            for (d in list) {
                if (d.label == label) pq.add(d)
            }

            while (pq.isNotEmpty()) {
                val a = pq.toTypedArray()
                val detections = a
                results.add(detections[0])
                pq.clear()

                for (j in 1 until detections.size) {
                    if (boxIou(detections[0].rect, detections[j].rect) < IOU_THRESHOLD) {
                        pq.add(detections[j])
                    }
                }
            }
        }
        return results
    }

    private fun boxIou(a: RectF, b: RectF): Double {
        return boxIntersection(a, b) / boxUnion(a, b)
    }

    private fun boxUnion(a: RectF, b: RectF): Double {
        val i = boxIntersection(a, b)
        return (a.width() * a.height() + b.width() * b.height()).toDouble() - i
    }

    private fun boxIntersection(a: RectF, b: RectF): Double {
        val w = overlap(a.centerX(), a.width(), b.centerX(), b.width())
        val h = overlap(a.centerY(), a.height(), b.centerY(), b.height())
        return if (w >= 0 && h >= 0) w * h else 0.0
    }

    private fun overlap(x1: Float, w1: Float, x2: Float, w2: Float): Double {
        val l1 = (x1 - w1 / 2f).toDouble()
        val l2 = (x2 - w2 / 2f).toDouble()
        val left = maxOf(l1, l2)
        val r1 = (x1 + w1 / 2f).toDouble()
        val r2 = (x2 + w2 / 2f).toDouble()
        val right = minOf(r1, r2)
        return right - left
    }
}
