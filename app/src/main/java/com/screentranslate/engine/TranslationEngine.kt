package com.screentranslate.engine

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import com.screentranslate.MainActivity
import com.screentranslate.capture.ScreenCaptureManager
import com.screentranslate.core.AppConstants
import com.screentranslate.core.AppContext
import com.screentranslate.core.Language
import com.screentranslate.core.OverlayBubble
import com.screentranslate.core.ScreenText
import com.screentranslate.core.Segmenter
import com.screentranslate.core.SettingsStore
import com.screentranslate.detect.LanguageDetector
import com.screentranslate.ocr.MlKitOcr
import com.screentranslate.overlay.OverlayController
import com.screentranslate.translate.MlKitTranslator
import com.screentranslate.translate.Translator
import com.screentranslate.translate.TranslatorFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 翻译编排引擎（单例）。
 *
 * 职责：
 *  - 接收无障碍文本 / OCR 文本，统一做语言检测、去重、翻译；
 *  - 驱动悬浮气泡渲染；
 *  - 处理控制球交互（暂停/继续、选区翻译）；
 *  - 协调 MediaProjection 抓帧（OCR 兜底、选区）。
 */
object TranslationEngine {

    private val app get() = AppContext.app
    private val settings get() = SettingsStore.get(app)
    private val overlay by lazy { OverlayController(app) }
    private val ocr by lazy { MlKitOcr() }
    private var translator: Translator = TranslatorFactory.create(settings)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var started = false
    private var textJob: Job? = null

    // 去重缓存：原文 -> 上次翻译时间（仅内存，进程退出即清空）
    private val recent = object : LinkedHashMap<String, Long>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 256
    }

    // ---------- 生命周期 ----------

    fun start() {
        if (started) return
        started = true
        overlay.showControl(
            onTap = {
                if (settings.mode == SettingsStore.TranslateMode.SELECTION) {
                    requestSelection()
                } else {
                    togglePause()
                }
            },
            onLongPress = { openMain() }
        )
    }

    fun stop() {
        started = false
        textJob?.cancel()
        overlay.destroy()
    }

    /** 设置变更后重建翻译器（切换后端/API Key 时调用） */
    fun refreshTranslator() {
        translator = TranslatorFactory.create(settings)
        // ML Kit 首次下载模型时，给用户可见提示
        (translator as? MlKitTranslator)?.onModelDownloading = {
            overlay.showStatusBubble("正在下载翻译模型，请稍候…")
        }
        synchronized(recent) { recent.clear() }
    }

    // ---------- 无障碍文本入口 ----------

    fun onAccessibilityText(items: List<ScreenText>) {
        if (!settings.enabled || settings.paused) return
        if (settings.mode == SettingsStore.TranslateMode.SELECTION) return
        textJob?.cancel()
        textJob = scope.launch { processTextItems(items) }
    }

    // ---------- OCR 入口（MediaProjection 抓帧后） ----------

    fun onBitmapCaptured(bitmap: Bitmap) {
        if (!settings.enabled || settings.paused) {
            bitmap.recycle()
            return
        }
        if (settings.mode == SettingsStore.TranslateMode.SELECTION) {
            bitmap.recycle()
            return
        }
        scope.launch {
            val blocks = try {
                ocr.recognize(bitmap)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
            val items = blocks.map { ScreenText(it.text, it.boundingBox) }
            processTextItems(items)
        }
    }

    // ---------- 选区翻译 ----------

    fun requestSelection() {
        if (!settings.enabled) return
        overlay.showSelection(
            onConfirm = { rect -> confirmSelection(rect) },
            onCancel = { }
        )
    }

    private fun confirmSelection(rect: Rect) {
        overlay.hideSelection()
        scope.launch(Dispatchers.Default) {
            val frame = ScreenCaptureManager.captureFrame() ?: return@launch
            val crop = crop(frame, rect)
            if (crop !== frame && !frame.isRecycled) frame.recycle()

            val blocks = try {
                ocr.recognize(crop)
            } finally {
                if (!crop.isRecycled) crop.recycle()
            }

            val items = blocks.map { ScreenText(it.text, offsetBounds(it.boundingBox, rect)) }
            withContext(Dispatchers.Main) { processTextItems(items) }
        }
    }

    private fun crop(frame: Bitmap, rect: Rect): Bitmap {
        val w = frame.width
        val h = frame.height
        val left = rect.left.coerceIn(0, w - 1)
        val top = rect.top.coerceIn(0, h - 1)
        val right = rect.right.coerceIn(left + 1, w)
        val bottom = rect.bottom.coerceIn(top + 1, h)
        return Bitmap.createBitmap(frame, left, top, right - left, bottom - top)
    }

    private fun offsetBounds(box: Rect, offset: Rect): Rect =
        Rect(box.left + offset.left, box.top + offset.top, box.right + offset.left, box.bottom + offset.top)

    // ---------- 核心处理 ----------

    private suspend fun processTextItems(items: List<ScreenText>) {
        val candidates = items
            .filter { it.text.length >= AppConstants.MIN_TEXT_LENGTH }
            .filter { LanguageDetector.hasTranslatableContent(it.text) }
            .filter { tryAcquireDedup(it.text) }
            .take(AppConstants.MAX_NODES_PER_PASS)

        if (candidates.isEmpty()) return

        val bubbles = mutableListOf<OverlayBubble>()
        for (item in candidates) {
            val translated = translateNode(item.text) ?: continue
            bubbles.add(OverlayBubble(item.text, translated, item.bounds))
        }
        overlay.showBubbles(bubbles)
    }

    /**
     * 翻译单个文本节点。
     * 内部按文字系统分段：英文/日文片段分别翻译，中文与标点保留，最后按原顺序拼接。
     * 返回 null 表示没有任何片段被成功翻译（无意义文本 / 全中文 / 翻译失败）。
     */
    private suspend fun translateNode(text: String): String? {
        val segments = Segmenter.segment(text)
        if (segments.none { it.lang == Language.EN || it.lang == Language.JA }) return null

        var translatedAny = false
        val out = buildString {
            for (seg in segments) {
                when (seg.lang) {
                    Language.EN, Language.JA -> {
                        val t = translator.translate(seg.text, seg.lang, AppConstants.TARGET_LANG)
                        if (t.isNullOrBlank()) append(seg.text) else {
                            append(t)
                            translatedAny = true
                        }
                    }
                    else -> append(seg.text)
                }
            }
        }
        return out.takeIf { translatedAny }
    }

    // ---------- 交互 ----------

    private fun togglePause() {
        settings.paused = !settings.paused
        overlay.updateControlPaused(settings.paused)
        if (settings.paused) overlay.clearBubbles()
    }

    private fun openMain() {
        val i = Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(i)
    }

    private fun tryAcquireDedup(text: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        synchronized(recent) {
            val last = recent[text]
            if (last != null && now - last < AppConstants.DEDUP_WINDOW_MS) return false
            recent[text] = now
        }
        return true
    }

    fun shutdown() {
        started = false
        scope.cancel()
        overlay.destroy()
    }
}
