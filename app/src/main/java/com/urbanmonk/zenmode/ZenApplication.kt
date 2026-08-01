package com.urbanmonk.zenmode

import android.app.Application
import com.urbanmonk.zenmode.session.ZenState

class ZenApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Process death leaves the volatile enforcement flags stale; the durable
        // session state lives in SessionStore, so clearing them here is safe.
        ZenState.reset()
    }
}
