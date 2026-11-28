package com.screentranslate.translate

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.screentranslate.core.Language
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 设备端 ML Kit 翻译器（离线，推荐默认）。
 *
 * ML Kit 翻译支持的语言对：
 *  - 英 -> 中：支持（直接）
 *  - 日 -> 中：不直接支持，需“日 -> 英 -> 中”两跳中转
 *
 * 首次使用会下载模型（约几十 MB），之后完全离线，不发送屏幕内容。
 */
class MlKitTranslator : Translator {
    override val id = "mlkit"

    private val mutex = Mutex()

    /** 首次下载模型时回调（用于给用户可见提示） */
    @Volatile var onModelDownloading: (() -> Unit)? = null

    @Volatile private var modelDownloaded = false

    // 懒加载的翻译客户端（按语言对缓存）
    private val enToZh by lazy {
        Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.CHINESE)
                .build()
        )
    }
    private val jaToEn by lazy {
        Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.JAPANESE)
                .setTargetLanguage(TranslateLanguage.ENGLISH)
                .build()
        )
    }

    override suspend fun translate(text: String, sourceLang: Language, targetLang: Language): String? {
        val t = text.trim()
        if (t.isEmpty()) return ""
        return mutex.withLock {
            runCatching {
                when (sourceLang) {
                    Language.EN -> translateWith(enToZh, t)
                    Language.JA -> {
                        // 日 -> 英 -> 中 两跳
                        val en = translateWith(jaToEn, t) ?: return null
                        translateWith(enToZh, en)
                    }
                    else -> null
                }
            }.getOrNull()
        }
    }

    private suspend fun translateWith(
        client: com.google.mlkit.nl.translate.Translator,
        text: String
    ): String? {
        // 下载模型（已缓存则立即返回）；不限制 WiFi，移动网络也能下载
        val conditions = DownloadConditions.Builder().build()
        if (!modelDownloaded) onModelDownloading?.invoke()
        client.downloadModelIfNeeded(conditions).await()
        modelDownloaded = true
        return client.translate(text).await()
    }

    /** 应用退出时可释放模型 */
    fun close() {
        runCatching { enToZh.close() }
        runCatching { jaToEn.close() }
    }
}
