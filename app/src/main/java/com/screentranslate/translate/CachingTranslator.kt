package com.screentranslate.translate

import com.screentranslate.core.Language

/**
 * 翻译缓存装饰器：内存 LRU 缓存（不落盘）。
 *
 * 屏幕内容可能包含敏感信息，因此缓存只保存在进程内存中，
 * 进程退出即清空，绝不做持久化。这样既能减少重复翻译、降低云端流量，
 * 又避免把屏幕文本写进磁盘带来的隐私风险。
 */
class CachingTranslator(
    private val delegate: Translator
) : Translator {

    override val id: String = "${delegate.id}+cache"

    private val cache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_ENTRIES
    }

    override suspend fun translate(text: String, sourceLang: Language, targetLang: Language): String? {
        val t = text.trim()
        if (t.isEmpty()) return ""
        val key = "${sourceLang.code}:$t"

        cache[key]?.let { return it }

        val result = delegate.translate(t, sourceLang, targetLang) ?: return null
        synchronized(cache) { cache[key] = result }
        return result
    }

    fun clear() = synchronized(cache) { cache.clear() }

    private companion object {
        const val MAX_ENTRIES = 512
    }
}
