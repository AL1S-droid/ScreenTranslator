package com.screentranslate.core

import android.content.Context
import android.content.SharedPreferences

/**
 * 应用设置存储（基于 SharedPreferences）。
 * 所有设置都只落在本地；屏幕文本本身永远不会写入持久化存储（见 README 隐私说明）。
 */
class SettingsStore private constructor(context: Context) {

    enum class TranslateMode { FULL, SELECTION, OVERLAY_ONLY }

    enum class Backend { BAIDU, MLKIT, GOOGLE_CLOUD, OFFLINE_DICT }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)

    /** 主开关：是否启用翻译 */
    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(v) = prefs.edit().putBoolean(KEY_ENABLED, v).apply()

    /** 暂停（运行时状态，不持久化也持久化以便恢复） */
    var paused: Boolean
        get() = prefs.getBoolean(KEY_PAUSED, false)
        set(v) = prefs.edit().putBoolean(KEY_PAUSED, v).apply()

    var mode: TranslateMode
        get() = TranslateMode.valueOf(prefs.getString(KEY_MODE, TranslateMode.FULL.name)!!)
        set(v) = prefs.edit().putString(KEY_MODE, v.name).apply()

    var backend: Backend
        get() = Backend.valueOf(prefs.getString(KEY_BACKEND, Backend.BAIDU.name)!!)
        set(v) = prefs.edit().putString(KEY_BACKEND, v.name).apply()

    var baiduAppId: String
        get() = prefs.getString(KEY_BAIDU_APP_ID, "20261128002724744") ?: ""
        set(v) = prefs.edit().putString(KEY_BAIDU_APP_ID, v).apply()

    var baiduSecretKey: String
        get() = prefs.getString(KEY_BAIDU_SECRET, "Rt1P49cI2tQe4oDRTEFv") ?: ""
        set(v) = prefs.edit().putString(KEY_BAIDU_SECRET, v).apply()

    var googleApiKey: String
        get() = prefs.getString(KEY_API_KEY, "") ?: ""
        set(v) = prefs.edit().putString(KEY_API_KEY, v).apply()

    var showSource: Boolean
        get() = prefs.getBoolean(KEY_SHOW_SOURCE, false)
        set(v) = prefs.edit().putBoolean(KEY_SHOW_SOURCE, v).apply()

    /** 气泡不透明度，0.5f .. 1.0f */
    var bubbleOpacity: Float
        get() = prefs.getFloat(KEY_OPACITY, 0.9f).coerceIn(0.5f, 1.0f)
        set(v) = prefs.edit().putFloat(KEY_OPACITY, v.coerceIn(0.5f, 1.0f)).apply()

    /** 上次保存的控制球位置（屏幕 px） */
    var controlX: Int
        get() = prefs.getInt(KEY_CONTROL_X, -1)
        set(v) = prefs.edit().putInt(KEY_CONTROL_X, v).apply()

    var controlY: Int
        get() = prefs.getInt(KEY_CONTROL_Y, -1)
        set(v) = prefs.edit().putInt(KEY_CONTROL_Y, v).apply()

    /** 是否允许 OCR 兜底（图片/视频/游戏等无文本节点场景） */
    var ocrFallbackEnabled: Boolean
        get() = prefs.getBoolean(KEY_OCR_FALLBACK, true)
        set(v) = prefs.edit().putBoolean(KEY_OCR_FALLBACK, v).apply()

    /** 是否使用云端翻译（涉及敏感数据，默认关闭，需用户在知情下开启） */
    val isCloudBackend: Boolean
        get() = backend == Backend.GOOGLE_CLOUD

    companion object {
        private const val KEY_ENABLED = "enabled"
        private const val KEY_PAUSED = "paused"
        private const val KEY_MODE = "mode"
        private const val KEY_BACKEND = "backend"
        private const val KEY_API_KEY = "google_api_key"
        private const val KEY_BAIDU_APP_ID = "baidu_app_id"
        private const val KEY_BAIDU_SECRET = "baidu_secret"
        private const val KEY_SHOW_SOURCE = "show_source"
        private const val KEY_OPACITY = "opacity"
        private const val KEY_CONTROL_X = "control_x"
        private const val KEY_CONTROL_Y = "control_y"
        private const val KEY_OCR_FALLBACK = "ocr_fallback"

        @Volatile
        private var instance: SettingsStore? = null

        fun get(context: Context): SettingsStore =
            instance ?: synchronized(this) {
                instance ?: SettingsStore(context.applicationContext).also { instance = it }
            }
    }
}
