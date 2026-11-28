package com.screentranslate.translate

import com.screentranslate.core.Language
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * 百度通用文本翻译（云端，纯 HTTP，不依赖 Google Play Services）。
 *
 * 用于无 GMS 的国产手机：ML Kit 翻译依赖 GMS 下载模型，无 GMS 时翻译不可用，
 * 因此用百度翻译兜底。
 *
 * 注意隐私：使用该后端时屏幕文本会发送到百度服务器（云端翻译的取舍见 README）。
 */
class BaiduTranslator(
    private val appId: String,
    private val secretKey: String
) : Translator {
    override val id = "baidu"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    override suspend fun translate(text: String, sourceLang: Language, targetLang: Language): String? {
        if (appId.isBlank() || secretKey.isBlank()) return null
        val t = text.trim()
        if (t.isEmpty()) return ""
        return withContext(Dispatchers.IO) {
            runCatching { doRequest(t, sourceLang, targetLang) }.getOrNull()
        }
    }

    private fun doRequest(text: String, sourceLang: Language, targetLang: Language): String? {
        val salt = "${System.currentTimeMillis()}${Random.nextInt(100000)}"
        // 百度签名：MD5(appid + q + salt + 密钥)，q 为未编码原文
        val sign = md5(appId + text + salt + secretKey)
        // 百度日语语言代码是 jp，不是 ja
        val from = when (sourceLang) {
            Language.JA -> "jp"
            else -> sourceLang.code
        }
        val to = targetLang.code // zh
        val url = "https://fanyi-api.baidu.com/api/trans/vip/translate" +
            "?q=" + URLEncoder.encode(text, "UTF-8") +
            "&from=$from&to=$to&appid=$appId&salt=$salt&sign=$sign"

        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val json = response.body?.string() ?: return null
            val root = JSONObject(json)
            if (root.has("error_code")) return null
            val trans = root.optJSONArray("trans_result") ?: return null
            if (trans.length() == 0) return null
            return trans.getJSONObject(0).getString("dst")
        }
    }

    private fun md5(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        val bytes = md.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
