package com.kruz.app

import android.app.Application
import android.content.ComponentCallbacks2
import com.kruz.app.push.KruzNotificationHelper
import com.kruz.app.util.KruzMemoryBudget

class KruzApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        KruzMemoryBudget.init(this)
        KruzNotificationHelper.ensureChannels(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        KruzMemoryBudget.trimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        @Suppress("DEPRECATION")
        KruzMemoryBudget.trimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    }
}
