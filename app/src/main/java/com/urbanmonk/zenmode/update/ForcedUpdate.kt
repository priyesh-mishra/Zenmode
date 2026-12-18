package com.urbanmonk.zenmode.update

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * Keeps everyone on the latest release: whenever Play has a newer version, the
 * home screen hands over to Play's full-screen update, which downloads and
 * installs inside the app and restarts it. Declining closes the app, so the
 * old version can't be used once a new one is out.
 *
 * Only the home screen checks. A running focus session is never interrupted;
 * the update waits until the user is back on the home screen.
 *
 * Play only offers this to installs that came from Play. Sideloaded and debug
 * builds see no update and are left alone.
 */
class ForcedUpdate(private val activity: ComponentActivity) {

    private val manager: AppUpdateManager = AppUpdateManagerFactory.create(activity)

    private val launcher: ActivityResultLauncher<IntentSenderRequest> =
        activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            // Success never returns here: Play restarts the app once installed.
            // Anything else means the update was declined or failed, and the old
            // version must not be used: close and offer it again on the next open.
            if (result.resultCode != Activity.RESULT_OK) activity.finish()
        }

    /** Call from onResume: starts a pending update, or resumes one in progress. */
    fun check() {
        manager.appUpdateInfo
            .addOnSuccessListener { info -> if (needsUpdate(info)) start(info) }
            // No Play Store, no network: never lock the user out of the app.
            .addOnFailureListener { }
    }

    private fun needsUpdate(info: AppUpdateInfo): Boolean = when (info.updateAvailability()) {
        UpdateAvailability.UPDATE_AVAILABLE -> info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)
        // Left mid-download (app closed or killed): pick it back up.
        UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS -> true
        else -> false
    }

    private fun start(info: AppUpdateInfo) {
        if (activity.isFinishing) return
        runCatching {
            manager.startUpdateFlowForResult(
                info,
                launcher,
                AppUpdateOptions.defaultOptions(AppUpdateType.IMMEDIATE)
            )
        }
    }
}
