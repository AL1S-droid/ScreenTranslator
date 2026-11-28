package com.screentranslate

import android.app.Application
import com.screentranslate.core.AppContext
import com.screentranslate.core.Notifications

class App : Application() {

    override fun onCreate() {
        super.onCreate()
        AppContext.init(this)
        Notifications.createChannels(this)
    }
}
