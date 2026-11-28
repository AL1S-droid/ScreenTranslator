package com.screentranslate.core

/**
 * 语言枚举。
 * 目标语言固定为 ZH（中文）。需要翻译的源语言为 EN（英文）与 JA（日文）。
 */
enum class Language(val code: String, val mlKitTag: String, val displayName: String) {
    EN("en", "en", "英文"),
    JA("ja", "ja", "日文"),
    ZH("zh", "zh", "中文"),

    /** 英文+日文混排 */
    EN_JA("en-ja", "", "英日混排"),

    /** 英文+中文混排（只翻译其中的英文） */
    ZH_EN("zh-en", "", "中英混排"),

    /** 无法识别 */
    UNKNOWN("unknown", "", "未知");

    companion object {
        fun fromCode(code: String): Language =
            entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}
