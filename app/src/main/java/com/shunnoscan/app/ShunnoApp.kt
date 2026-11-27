package com.shunnoscan.app

import android.app.Application
import android.content.ComponentCallbacks2

class ShunnoApp : Application() {

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        ScanEngine.init(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) ScanEngine.trimMemory()
    }
}
