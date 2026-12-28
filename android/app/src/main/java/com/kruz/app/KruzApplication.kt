package com.kruz.app

import android.app.Application
import com.kruz.app.push.KruzNotificationHelper

class KruzApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        KruzNotificationHelper.ensureChannels(this)
    }
}
