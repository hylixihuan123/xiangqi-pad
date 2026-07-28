package com.sojourners.xiangqi.ui.bookeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.recognition.YoloDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 中国象棋棋盘扫描识别
 *
 * 使用 YOLOv11 ONNX 模型一步完成棋盘定位 + 棋子识别
 */
object ChessBoardScanner {

    data class ScanResult(
        val boardState: BoardState,
        val confidence: Float,
        val error: String? = null,
        val boardRect: RectF? = null,  // 棋盘在原图中的矩形坐标（用于连线ROI裁剪）
        val detections: List<YoloDetector.Detection> = emptyList()  // YOLO检测到的所有棋子（含像素坐标）
    )

    @Volatile
    private var detector: YoloDetector? = null

    @Volatile
    private var lastContext: Context? = null

    private fun getDetector(context: Context): YoloDetector {
        val appContext = context.applicationContext
        if (detector == null || lastContext !== appContext) {
            synchronized(this) {
                if (detector == null || lastContext !== appContext) {
                    detector = YoloDetector(appContext)
                    lastContext = appContext
                }
            }
        }
        return detector!!
    }

    /**
     * 从照片 Bitmap 扫描识别棋盘局面
     */
    suspend fun scan(boardBitmap: Bitmap, context: Context): ScanResult =
        withContext(Dispatchers.IO) {
            try {
                val d = getDetector(context)
                val result = d.detectBoardWithRect(boardBitmap)
                if (result == null) {
                    ScanResult(BoardState.initial(), 0f, "未检测到棋盘，请确保照片中包含完整棋盘")
                } else {
                    val (board, boardRect, detections) = result
                    // 使用YOLO检测的实际置信度（棋子检测的平均置信度）
                    val pieceDetections = detections.filter { it.label != '0' }
                    val confidence = if (pieceDetections.isNotEmpty()) {
                        pieceDetections.map { it.confidence }.average().toFloat()
                    } else 0f
                    ScanResult(
                        BoardState(board),  // redGo 默认为true，由调用方根据需要调整
                        confidence,
                        if (confidence < 0.2f) "识别置信度较低(${(confidence * 100).toInt()}%)，请核对局面" else null,
                        boardRect,
                        detections
                    )
                }
            } catch (e: Exception) {
                ScanResult(BoardState.initial(), 0f, "扫描失败: ${e.message}")
            }
        }
}

    