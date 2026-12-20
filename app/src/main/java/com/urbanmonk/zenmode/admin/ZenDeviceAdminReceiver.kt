package com.urbanmonk.zenmode.admin

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.session.SessionStore
import com.urbanmonk.zenmode.settings.AppLanguage

class ZenDeviceAdminReceiver : DeviceAdminReceiver() {

    /**
     * Shown when the user tries to deactivate device admin. This is the app's
     * escape hatch, and it must stay reachable - Play policy prohibits apps that
     * prevent the user from disabling or uninstalling them. Deactivating here
     * ends enforcement; the text just makes sure that is a deliberate choice.
     */
    override fun onDisableRequested(receiverContext: Context, intent: android.content.Intent): CharSequence {
        val context = AppLanguage.wrap(receiverContext)
        val store = SessionStore(context)
        return if (store.isActive) {
            context.getString(R.string.admin_disable_active)
        } else {
            context.getString(R.string.admin_disable_idle)
        }
    }

    override fun onDisabled(context: Context, intent: android.content.Intent) {
        // Without force-lock there is nothing left to enforce with, so do not
        // leave a session in a state that claims to be running.
        SessionStore(context).abort()
        SessionStore(context).finish()
    }

    companion object {
        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, ZenDeviceAdminReceiver::class.java)

        fun isActive(context: Context): Boolean {
            val dpm = context.getSystemService(DevicePolicyManager::class.java)
            return dpm?.isAdminActive(componentName(context)) == true
        }

        /** Intent that opens the system prompt for activating device admin. */
        fun addAdminIntent(context: Context): android.content.Intent =
            android.content.Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, componentName(context))
                putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    context.getString(R.string.admin_explanation)
                )
            }
    }
}
