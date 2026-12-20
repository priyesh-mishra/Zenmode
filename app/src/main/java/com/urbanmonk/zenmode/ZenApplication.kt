package com.urbanmonk.zenmode

import android.app.Application
import android.content.Context
import com.urbanmonk.zenmode.session.ZenState
import com.urbanmonk.zenmode.settings.AppLanguage

class ZenApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        // Process death leaves the volatile enforcement flags stale; the durable
        // session state lives in SessionStore, so clearing them here is safe.
        ZenState.reset()
        // A resumed lock session may open an island before Home connects to Play.
        com.urbanmonk.zenmode.billing.RankProtection.load(this)
        // A new install starts in its country's language (changeable in Settings).
        AppLanguage.applyFirstRunDefault(this)
    }
}
