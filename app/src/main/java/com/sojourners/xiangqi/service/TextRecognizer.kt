package com.sojourners.xiangqi.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.tasks.await

/**
 * OCR文字识别器。
 * 使用 Google ML Kit 中文识别（纯Java，稳定无崩溃，免费可商用）。
 */
class TextRecognizer(private val context: Context) {

    companion object {
        private const val TAG = "TextRecognizer"
    }

    private val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    private var isInitialized = true  // ML Kit 不需要初始化

    /** 检查OCR是否已初始化 */
    fun isInitialized(): Boolean = isInitialized

    /**
     * 初始化OCR引擎。
     * ML Kit 不需要显式初始化，直接返回 true。
     */
    fun initialize(): Boolean {
        return true
    }

    /**
     * 识别图片中的文字，返回文字列表和位置。
     */
    suspend fun recognize(bitmap: Bitmap): List<TextResult>? {
        if (!isInitialized) {
            Log.w(TAG, "OCR未初始化")
            return null
        }

        return try {

            val image = InputImage.fromBitmap(bitmap, 0)
            val result = recognizer.process(image).await()

            if (result.textBlocks.isEmpty()) {
                return null
            }


            // 转换为 TextResult 列表
            result.textBlocks.mapNotNull { block ->
                val boundingBox = block.boundingBox ?: return@mapNotNull null
                val text = block.text

                TextResult(
                    text = text,
                    confidence = 1.0f,  // ML Kit 不提供置信度
                    bounds = Rect(
                        boundingBox.left.toInt(),
                        boundingBox.top.toInt(),
                        boundingBox.right.toInt(),
                        boundingBox.bottom.toInt()
                    ),
                    centerX = boundingBox.centerX().toFloat(),
                    centerY = boundingBox.centerY().toFloat()
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "OCR识别异常", e)
            null
        }
    }

    /**
     * 在识别结果中查找包含指定关键词的文字区域。
     */
    fun findText(textResults: List<TextResult>, keywords: List<String>): TextResult? {
        for (result in textResults) {
            for (keyword in keywords) {
                if (result.text.contains(keyword)) {
                    return result
                }
            }
        }
        return null
    }

    /**
     * 释放OCR资源。
     */
    fun release() {
        recognizer.close()
        isInitialized = false
    }
}

/**
 * OCR识别的单个文字结果。
 */
data class TextResult(
    val text: String,
    val confidence: Float,
    val bounds: Rect,
    val centerX: Float,
    val centerY: Float
)