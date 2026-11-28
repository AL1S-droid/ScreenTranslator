package com.screentranslate.translate

import com.screentranslate.core.Language
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Google Cloud Translation v2 翻译器（云端）。
 *
 * 需要用户自备 API Key，并在 Settings 中填入。
 * 注意：使用云端意味着屏幕文本会离开设备，务必在 UI 中明确告知用户，
 * 并建议对敏感内容切换回设备端 ML Kit（见 README 隐私合规章节）。
 */
class GoogleCloudTranslator(private val apiKey: String) : Translator {
    override val id = "google-cloud"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun translate(text: String, sourceLang: Language, targetLang: Language): String? {
        if (apiKey.isBlank()) return null
        val t = text.trim()
        if (t.isEmpty()) return ""
        return withContext(Dispatchers.IO) {
            runCatching { doRequest(t, sourceLang, targetLang) }.getOrNull()
        }
    }

    private fun doRequest(text: String, sourceLang: Language, targetLang: Language): String? {
        val url = "https://translation.googleapis.com/language/translate/v2?key=$apiKey"

        val body = JSONObject().apply {
            put("q", text)
            put("source", sourceLang.code)          // en / ja
            put("target", targetLang.code)          // zh
            put("format", "text")
        }.toString()

        val request = Request.Builder()
            .url(url)
            .post(body.toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val json = response.body?.string() ?: return null
            val root = JSONObject(json)
            val translations = root.getJSONObject("data").getJSONArray("translations")
            if (translations.length() == 0) return null
            return translations.getJSONObject(0).getString("translatedText")
        }
    }
}
