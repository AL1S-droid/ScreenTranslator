package com.screentranslate.translate

import com.screentranslate.core.Language
import com.screentranslate.core.SettingsStore

/**
 * 翻译器抽象。
 *
 * 统一翻译入口：给定源文本与源语言，返回中文译文。
 * 返回 null 表示该实现无法翻译（由上层选择降级策略）。
 */
interface Translator {
    /** 实现标识，用于日志 */
    val id: String

    /**
     * 翻译单段文本。
     * @param sourceLang 源语言，仅为 EN 或 JA（中文无需翻译）。
     * @param targetLang 目标语言，恒为 ZH。
     * @return 译文；无法翻译返回 null。
     */
    suspend fun translate(text: String, sourceLang: Language, targetLang: Language): String?
}

/**
 * 根据用户设置创建翻译器（带缓存装饰）。
 */
object TranslatorFactory {
    fun create(settings: SettingsStore): Translator {
        val base: Translator = when (settings.backend) {
            SettingsStore.Backend.BAIDU -> BaiduTranslator(settings.baiduAppId, settings.baiduSecretKey)
            SettingsStore.Backend.MLKIT -> MlKitTranslator()
            SettingsStore.Backend.GOOGLE_CLOUD -> GoogleCloudTranslator(settings.googleApiKey)
            SettingsStore.Backend.OFFLINE_DICT -> OfflineDictionaryTranslator()
        }
        // 统一包一层缓存；云端结果也缓存以省流量，但仅在内存中（不落盘，隐私优先）
        return CachingTranslator(base)
    }
}
