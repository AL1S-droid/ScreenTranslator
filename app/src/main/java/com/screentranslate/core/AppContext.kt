package com.screentranslate.core

import android.app.Application

/**
 * 全局应用上下文访问器。
 * 由 [com.screentranslate.App.onCreate] 初始化。
 */
object AppContext {
    lateinit var app: Application
        private set

    fun init(application: Application) {
        app = application
    }
}
