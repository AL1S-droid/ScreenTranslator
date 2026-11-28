package com.screentranslate.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.screentranslate.core.OcrBlock
import kotlinx.coroutines.tasks.await

/**
 * ML Kit 设备端 OCR 封装。
 *
 * 用于两类场景：
 *  1. 文本节点不可用时的兜底（图片、游戏、视频、Canvas 绘制内容）；
 *  2. “选区翻译”模式下的区域识别。
 *
 * 全部在设备端完成，不出网。
 */
class MlKitOcr {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun recognize(bitmap: Bitmap): List<OcrBlock> {
        val image = InputImage.fromBitmap(bitmap, 0)
        val result = recognizer.process(image).await()
        return result.textBlocks.mapNotNull { block ->
            val box = block.boundingBox ?: return@mapNotNull null
            OcrBlock(block.text, Rect(box))
        }
    }

    fun close() {
        runCatching { recognizer.close() }
    }
}
