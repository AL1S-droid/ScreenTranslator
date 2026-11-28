package com.screentranslate.core

/**
 * 文本分段器：按“文字系统”把一段文本切成连续片段。
 *
 * 目的：处理中英混排、英日混排。中文（目标语言）片段保持不变，
 * 英文/日文片段分别送翻译，最后按原顺序拼接。
 */
object Segmenter {

    /** 分段结果：一段文本 + 其所属语言（EN/JA/OTHER） */
    data class Segment(val text: String, val lang: Language)

    private val latinRegex = Regex("[A-Za-z]")
    private val kanaRegex = Regex("[\\u3040-\\u30FF\\uFF66-\\uFF9F]")
    private val hanRegex = Regex("[\\u4E00-\\u9FFF\\u3400-\\u4DBF]")

    /**
     * 把文本切成 [Segment]。每个 Segment 内的字符属于同一“文字系统”。
     * OTHER 表示中文、数字、标点、空格等（无需翻译）。
     */
    fun segment(text: String): List<Segment> {
        if (text.isEmpty()) return emptyList()
        val result = mutableListOf<Segment>()
        val sb = StringBuilder()
        var current: Language? = null

        fun flush() {
            if (sb.isNotEmpty() && current != null) {
                result.add(Segment(sb.toString(), current!!))
                sb.clear()
            }
        }

        for (ch in text) {
            val lang = classifyChar(ch)
            if (lang != current) {
                flush()
                current = lang
            }
            sb.append(ch)
        }
        flush()
        return result
    }

    private fun classifyChar(ch: Char): Language {
        val s = ch.toString()
        return when {
            kanaRegex.containsMatchIn(s) -> Language.JA
            latinRegex.containsMatchIn(s) -> Language.EN
            hanRegex.containsMatchIn(s) -> Language.ZH
            else -> Language.ZH // 数字/标点/空格归入“不翻译”，用 ZH 占位表示 other
        }
    }
}
