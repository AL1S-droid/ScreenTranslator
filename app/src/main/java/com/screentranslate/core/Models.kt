package com.screentranslate.core

import android.graphics.Rect

/**
 * 从屏幕读取到的一段文本及其屏幕坐标（用于无障碍文本节点）。
 */
data class ScreenText(
    val text: String,
    val bounds: Rect?
)

/**
 * 一条翻译结果，用于悬浮气泡展示。
 * @param source 原文（作为气泡去重的 key）
 * @param translated 译文（可能为空字符串表示无翻译）
 * @param bounds 原文位置，译文气泡尽量贴在其附近
 */
data class OverlayBubble(
    val source: String,
    val translated: String,
    val bounds: Rect?
)

/**
 * OCR 识别出的文本块（带像素坐标）。
 */
data class OcrBlock(
    val text: String,
    val boundingBox: Rect
)
