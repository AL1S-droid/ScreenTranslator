package com.screentranslate.detect

import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentifier
import com.screentranslate.core.Language
import com.screentranslate.core.Segmenter
import kotlinx.coroutines.tasks.await

/**
 * 语言检测器。
 *
 * 策略：
 * 1. 先用确定性的“文字系统”启发式做粗判（日文假名/汉字/拉丁字母），
 *    这一步离线、零延迟、且对短文本鲁棒。
 * 2. 必要时再用 ML Kit 设备端语言识别做确认（同样是离线）。
 *
 * 注意：日语与中文共用汉字，仅凭汉字无法区分；但日语几乎总是混有假名，
 * 因此“含假名 → 日语”是可靠的判别依据。纯拉丁 → 英文。
 */
object LanguageDetector {

    private val kanaRegex = Regex("[\\u3040-\\u30FF\\uFF66-\\uFF9F]")
    private val latinRegex = Regex("[A-Za-z]{2,}")
    private val hanRegex = Regex("[\\u4E00-\\u9FFF\\u3400-\\u4DBF]")

    private var identifier: LanguageIdentifier? = null

    /**
     * 确定性启发式：按文字系统判断整段文本的主语言。
     */
    fun detectByScript(text: String): Language {
        val hasKana = kanaRegex.containsMatchIn(text)
        val hasLatin = latinRegex.containsMatchIn(text)
        val hasHan = hanRegex.containsMatchIn(text)
        return when {
            hasKana && hasLatin -> Language.EN_JA
            hasKana -> Language.JA
            hasLatin && hasHan -> Language.ZH_EN
            hasLatin -> Language.EN
            else -> Language.UNKNOWN
        }
    }

    /**
     * 组合检测：启发式 + ML Kit 确认。
     * 返回该文本是否属于“需要翻译的源语言”（EN/JA/混排）。
     */
    suspend fun detect(text: String): Language {
        val script = detectByScript(text)
        // 启发式已足够明确时直接返回，减少 ML Kit 调用
        if (script == Language.EN || script == Language.JA) return script

        // 混排或不确定时，尝试 ML Kit 语言识别
        if (text.length >= 3) {
            runCatching {
                val id = identifier ?: LanguageIdentification.getClient().also { identifier = it }
                val tag = id.identifyLanguage(text).await()
                when (tag) {
                    "ja" -> return Language.JA
                    "en" -> return Language.EN
                    "zh" -> return Language.ZH
                    else -> {}
                }
            }
        }
        return script
    }

    /**
     * 判断一段文本里是否有需要翻译的内容（英文/日文）。
     */
    fun hasTranslatableContent(text: String): Boolean {
        return kanaRegex.containsMatchIn(text) || latinRegex.containsMatchIn(text)
    }

    /**
     * 对整段文本做“分段 + 逐段语言判断”，返回需要翻译的片段列表。
     * 中文/数字/标点片段被过滤掉。
     */
    fun translatableSegments(text: String): List<Segmenter.Segment> {
        return Segmenter.segment(text).filter { it.lang == Language.EN || it.lang == Language.JA }
    }
}
