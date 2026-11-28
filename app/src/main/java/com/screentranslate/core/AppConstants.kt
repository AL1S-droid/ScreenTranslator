package com.screentranslate.core

/**
 * 全局常量：通知渠道、通知 ID、SharedPreferences 键等。
 */
object AppConstants {
    const val PACKAGE_NAME = "com.screentranslate"

    // 通知渠道
    const val CHANNEL_OVERLAY = "overlay_service"
    const val CHANNEL_CAPTURE = "capture_service"

    // 通知 ID
    const val NOTIF_OVERLAY = 1001
    const val NOTIF_CAPTURE = 1002

    // SharedPreferences 文件名
    const val PREFS_NAME = "screen_translator_prefs"

    // 翻译参数
    const val MAX_NODES_PER_PASS = 60        // 每轮最多翻译的文本节点数
    const val MIN_TEXT_LENGTH = 2            // 短于该长度的文本直接跳过（保留数字/货币等特殊情况）
    const val DEDUP_WINDOW_MS = 30_000L      // 去重窗口：相同原文 30s 内不重复翻译
    const val ACCESSIBILITY_DEBOUNCE_MS = 800L // 无障碍事件防抖
    const val OCR_FALLBACK_INTERVAL_MS = 4_000L // OCR 兜底轮询间隔
    val TARGET_LANG = Language.ZH        // 目标语言固定为中文
}
