package com.urbanmonk.zenmode.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import com.urbanmonk.zenmode.R
import com.urbanmonk.zenmode.session.SessionHistory
import com.urbanmonk.zenmode.session.SessionStore
import com.urbanmonk.zenmode.settings.AppLanguage
import com.urbanmonk.zenmode.settings.ZenPrefs
import com.urbanmonk.zenmode.ui.ZenLockActivity
import com.urbanmonk.zenmode.ui.components.formatDuration
import com.urbanmonk.zenmode.ui.formatFocus

/**
 * Home-screen widget: today's focus time and streak, and a one-tap start at
 * the last-used length (or a way back to the Zen screen mid-session).
 */
class ZenWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(providerContext: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, buildViews(providerContext)) }
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, ZenWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = buildViews(context)
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun buildViews(baseContext: Context): RemoteViews {
            val context = AppLanguage.wrap(baseContext)
            val active = SessionStore(context).isActive
            val history = SessionHistory(context)
            val streak = history.streakDays

            val views = RemoteViews(context.packageName, R.layout.widget_zen)
            views.setTextViewText(
                R.id.widget_today,
                context.getString(R.string.widget_today, formatFocus(context, history.todayMillis))
            )
            views.setTextViewText(
                R.id.widget_streak,
                context.resources.getQuantityString(R.plurals.widget_streak, streak, streak)
            )
            views.setTextViewText(
                R.id.widget_action,
                if (active) {
                    context.getString(R.string.widget_action_active)
                } else {
                    context.getString(
                        R.string.widget_action_start,
                        formatDuration(context, ZenPrefs(context).lastDurationSeconds)
                    )
                }
            )

            val target = if (active) ZenLockActivity.intent(context) else ZenSurfaces.quickStartIntent(context)
            val pending = PendingIntent.getActivity(
                context, 0, target,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            return views
        }
    }
}
