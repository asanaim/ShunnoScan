package com.shunnoscan.app

import android.app.Application
import android.content.ComponentCallbacks2
import com.google.mlkit.common.sdkinternal.MlKitContext

class ShunnoApp : Application() {

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        // ML Kit normally initialises itself from its content provider. Doing it here as well, guarded,
        // makes a missing or failed provider start a handled error instead of a crash on Camera Scan.
        runCatching { MlKitContext.initializeIfNeeded(this) }
        ScanEngine.init(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) ScanEngine.trimMemory()
    }
}
