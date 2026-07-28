package com.sojourners.xiangqi.service

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.RectF
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 屏幕截图管理器。
 * 封装 MediaProjection + ImageReader + VirtualDisplay 生命周期，
 * 提供 ROI 校准/裁剪和防重入截图。
 * 支持断线检测和自动重连。
 * 安卓14适配：注册 MediaProjection.onStop 回调、空黑帧检测、预热机制。
 *
 * 帧获取机制：使用帧信号Channel，当VirtualDisplay产生帧时发送信号，
 * captureBitmap等待信号后从ImageReader直接获取帧。
 */
class ScreenCaptureManager {

    var boardScreenRect: RectF? = null
    var captureRect: RectF? = null
    var captureScale: Float = 0.6f
        private set
    var captureScaleY: Float = 0.6f
        private set
    /** 状态栏+导航栏偏移（物理像素）：physicalHeight - metrics.heightPixels */
    var screenOffsetY: Int = 0
        private set

    val isReady: Boolean get() = imageReader != null && virtualDisplay != null

    // ── 断线检测 ──
    /** 截图连续失败次数（null帧+空黑帧） */
    private var consecutiveNullFrames = 0
    /** 连续空帧多少次判定为可能断线 */
    private val nullFrameThreshold = 10
    /** MediaProjection 是否已被系统 onStop 回调通知停止（安卓14+） */
    @Volatile
    private var projectionStopped = false
    /** 截图是否已真正断线：仅 onStop 回调触发 或 连续空帧超阈值判定 */
    val isCaptureBroken: Boolean get() = projectionStopped || consecutiveNullFrames >= nullFrameThreshold
    /** 是否因安卓14+ onStop 回调断线（需要重新授权截图） */
    val isProjectionStoppedBySystem: Boolean get() = projectionStopped

    /** VirtualDisplay 预热标记：创建后前几帧可能为空 */
    @Volatile
    private var displayReady = false
    private var warmupSkipped = 0
    private val warmupFrames = 5

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var captureRunning = false
    private val captureMutex = Mutex()

    // ── 帧信号Channel ──
    /** 帧可用信号Channel，容量1，帧回调发送信号，captureBitmap等待信号 */
    private var frameSignalChannel: Channel<Unit>? = null
    /** 帧回调是否已注册 */
    private var frameCallbackRegistered = false

    // ── 最新帧缓存 ──
    /** 成功获取的最后一帧，用于静态屏幕时复用 */
    @Volatile
    private var lastBitmap: Bitmap? = null

    // ── 重连所需数据 ──
    private var savedResultCode: Int = 0
    private var savedData: Intent? = null
    private var savedMetrics: DisplayMetrics? = null
    private var savedContext: Context? = null

    companion object {
        private const val TAG = "ScreenCaptureMgr"
    }

    fun setup(resultCode: Int, data: Intent, metrics: DisplayMetrics, context: Context) {
        savedResultCode = resultCode
        savedData = data
        savedMetrics = metrics
        savedContext = context.applicationContext
        doSetup(resultCode, data, metrics, context)
    }

    @Suppress("DEPRECATION")
    private fun doSetup(resultCode: Int, data: Intent, metrics: DisplayMetrics, context: Context) {
        try {
            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjection = manager.getMediaProjection(resultCode, data)

            // 安卓14+（API 34）：必须注册 onStop 回调，否则 createVirtualDisplay 抛 IllegalStateException
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                mediaProjection?.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() {
                        Log.w(TAG, "MediaProjection.onStop 回调：投影已被系统停止")
                        projectionStopped = true
                    }
                }, null)
            }

            // 获取物理屏幕真实尺寸（含状态栏和导航栏）
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val realMetrics = DisplayMetrics()
            wm.defaultDisplay.getRealMetrics(realMetrics)
            val physicalHeight = realMetrics.heightPixels.toFloat()

            // 根据屏幕分辨率动态计算缩放比例，目标约 800px 宽度
            val targetWidth = 800
            val scale = (targetWidth.toFloat() / metrics.widthPixels).coerceIn(0.3f, 0.7f)
            val scaleW = (metrics.widthPixels * scale).toInt()
            val scaleH = (metrics.heightPixels * scale).toInt()
            captureScale = scaleW.toFloat() / metrics.widthPixels
            captureScaleY = scaleH.toFloat() / physicalHeight
            screenOffsetY = (physicalHeight - metrics.heightPixels).toInt()
            imageReader = ImageReader.newInstance(scaleW, scaleH, PixelFormat.RGBA_8888, 3)

            captureThread = HandlerThread("ScreenCapture").apply { start() }
            captureHandler = Handler(captureThread!!.looper)

            val safeDpi = metrics.densityDpi.coerceIn(120, 640)
            try {
                virtualDisplay = mediaProjection?.createVirtualDisplay(
                    "LinkCapture",
                    scaleW, scaleH, safeDpi,
                    0,
                    imageReader?.surface, null, null
                )
            } catch (e: SecurityException) {
                Log.e(TAG, "createVirtualDisplay 失败：安卓14可能选择了单个应用而非整个屏幕", e)
                projectionStopped = true
                return
            }
            if (virtualDisplay == null) {
                Log.e(TAG, "VirtualDisplay 创建失败")
                return
            }

            // 重置所有状态
            projectionStopped = false
            consecutiveNullFrames = 0
            displayReady = false
            warmupSkipped = 0
        } catch (e: Exception) {
            Log.e(TAG, "截图初始化失败", e)
        }
    }

    fun tryReconnect(): Boolean {
        if (projectionStopped) {
            Log.w(TAG, "MediaProjection 已被系统 onStop，无法重连，需重新授权截图")
            return false
        }

        val context = savedContext ?: return false
        val data = savedData ?: return false
        val metrics = savedMetrics ?: return false

        releaseCaptureResources()

        return try {
            doSetup(savedResultCode, data, metrics, context)
            val success = mediaProjection != null && virtualDisplay != null && !projectionStopped
            if (success) {
            } else {
                Log.e(TAG, "MediaProjection 重连后仍不可用")
            }
            success
        } catch (e: Exception) {
            Log.e(TAG, "MediaProjection 重连失败", e)
            false
        }
    }

    private fun releaseCaptureResources() {
        captureRunning = false
        imageReader?.setOnImageAvailableListener(null, null)
        captureHandler?.removeCallbacksAndMessages(null)
        captureThread?.quitSafely()
        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.stop()
        captureHandler = null
        captureThread = null
        virtualDisplay = null
        imageReader = null
        mediaProjection = null
        frameSignalChannel?.close()
        frameSignalChannel = null
        frameCallbackRegistered = false
        // 释放缓存的帧
        lastBitmap?.recycle()
        lastBitmap = null
    }

    /**
     * 启动帧回调驱动模式。
     * 注册帧回调，当帧可用时发送信号到Channel。
     * captureBitmap()等待信号后获取帧。
     */
    fun startFrameCallback(scope: CoroutineScope): Boolean {

        if (frameCallbackRegistered) {
            return true
        }

        // 检查所有必要条件
        if (captureHandler == null) {
            Log.e(TAG, "captureHandler 为 null，无法注册帧回调")
            return false
        }
        if (imageReader == null) {
            Log.e(TAG, "imageReader 为 null，无法注册帧回调")
            return false
        }
        if (virtualDisplay == null) {
            Log.e(TAG, "virtualDisplay 为 null，无法注册帧回调")
            return false
        }

        frameSignalChannel = Channel<Unit>(capacity = 1)

        imageReader?.setOnImageAvailableListener({ reader ->
            if (!captureRunning) {
                // 程序暂停时仍处理帧，避免ImageReader队列积压
                try {
                    val image = reader.acquireLatestImage()
                    if (image != null) image.close()
                } catch (_: Exception) {}
                return@setOnImageAvailableListener
            }

            // 发送帧可用信号
            frameSignalChannel?.trySend(Unit)
        }, captureHandler!!)

        frameCallbackRegistered = true
        return true
    }

    fun stopFrameCallback() {
        captureRunning = false
        imageReader?.setOnImageAvailableListener(null, null)
        frameSignalChannel?.close()
        frameSignalChannel = null
        frameCallbackRegistered = false
    }

    /** 设置captureRunning状态 */
    fun setCaptureRunning(running: Boolean) {
        captureRunning = running
    }

    /**
     * 获取一帧 Bitmap。
     * 直接从ImageReader获取帧，失败时返回lastBitmap。
     */
    suspend fun captureBitmap(): Bitmap? {
        return withContext(Dispatchers.IO) {
            if (imageReader == null) {
                Log.e(TAG, "imageReader为null")
                consecutiveNullFrames++
                return@withContext lastBitmap?.copy(Bitmap.Config.ARGB_8888, false)
            }
            if (projectionStopped) {
                Log.e(TAG, "MediaProjection已停止")
                return@withContext lastBitmap?.copy(Bitmap.Config.ARGB_8888, false)
            }

            // 尝试获取帧
            val bitmap = acquireBitmapDirect()

            if (bitmap != null) {
                // 保存为lastBitmap
                lastBitmap = bitmap

                // 空黑帧检测
                val isBlack = isBlackFrame(bitmap)
                if (!displayReady || isBlack) {
                    if (!displayReady) {
                        warmupSkipped++
                        if (warmupSkipped >= warmupFrames) displayReady = true
                    } else {
                        consecutiveNullFrames++
                        Log.w(TAG, "检测到空黑帧($consecutiveNullFrames/$nullFrameThreshold)")
                    }
                    // 返回拷贝
                    bitmap.copy(Bitmap.Config.ARGB_8888, false)
                } else {
                    consecutiveNullFrames = 0
                    displayReady = true
                    // 返回拷贝
                    bitmap.copy(Bitmap.Config.ARGB_8888, false)
                }
            } else {
                // 没有新帧，返回缓存的帧的拷贝（不增加失败计数）
                lastBitmap?.copy(Bitmap.Config.ARGB_8888, false)
            }
        }
    }

    /** 直接获取帧 */
    private fun acquireBitmapDirect(): Bitmap? {
        return try {
            val image = imageReader?.acquireLatestImage() ?: return null
            val bitmap = imageToBitmap(image)
            image.close()
            bitmap
        } catch (e: Exception) {
            Log.e(TAG, "截帧失败", e)
            null
        }
    }

    private fun imageToBitmap(image: Image): Bitmap? {
        return try {
            val planes = image.planes
            val buffer = planes[0].buffer
            val pixelStride = planes[0].pixelStride
            val rowStride = planes[0].rowStride
            val rowPadding = rowStride - pixelStride * image.width
            val bitmap = Bitmap.createBitmap(
                image.width + rowPadding / pixelStride,
                image.height,
                Bitmap.Config.ARGB_8888
            )
            bitmap.copyPixelsFromBuffer(buffer)
            if (rowPadding > 0 || bitmap.width != image.width) {
                val cropped = Bitmap.createBitmap(bitmap, 0, 0, image.width, image.height)
                if (cropped != bitmap) bitmap.recycle()
                cropped
            } else {
                bitmap
            }
        } catch (e: Exception) {
            Log.e(TAG, "Image转Bitmap失败", e)
            null
        }
    }

    private fun isBlackFrame(bitmap: Bitmap): Boolean {
        if (bitmap.width <= 0 || bitmap.height <= 0) return true
        try {
            val stepX = (bitmap.width / 4).coerceAtLeast(1)
            val stepY = (bitmap.height / 4).coerceAtLeast(1)
            for (y in stepY..(bitmap.height - 1) step stepY) {
                for (x in stepX..(bitmap.width - 1) step stepX) {
                    if (bitmap.getPixel(x, y) != 0) return false
                }
            }
            return true
        } catch (_: Exception) {
            return false
        }
    }

    /** 裁剪 bitmap 到棋盘 ROI（扩展 15% 边距） */
    fun cropToRoi(bitmap: Bitmap, roi: RectF): Bitmap {
        val padX = roi.width() * 0.15f
        val padY = roi.height() * 0.15f
        val left = (roi.left - padX).toInt().coerceAtLeast(0)
        val top = (roi.top - padY).toInt().coerceAtLeast(0)
        val right = (roi.right + padX).toInt().coerceAtMost(bitmap.width)
        val bottom = (roi.bottom + padY).toInt().coerceAtMost(bitmap.height)
        return Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
    }

    /** 重置断线计数器 */
    fun resetFailureCount() {
        consecutiveNullFrames = 0
        projectionStopped = false
    }

    fun release() {
        releaseCaptureResources()
        savedContext = null
        savedData = null
        savedMetrics = null
    }
}