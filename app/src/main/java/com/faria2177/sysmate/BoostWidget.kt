package com.faria2177.sysmate

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import android.widget.RemoteViews
import kotlin.concurrent.thread

/** Home-screen widget: RAM usage, one-tap Boost and a Cleaner shortcut. */
class BoostWidget : AppWidgetProvider() {

    companion object {
        const val ACTION_BOOST = "com.faria2177.sysmate.BOOST"

        fun updateAll(ctx: Context, msg: String? = null) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, BoostWidget::class.java))
            ids.forEach { mgr.updateAppWidget(it, views(ctx, msg)) }
        }

        private fun views(ctx: Context, msg: String?): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_boost)
            v.setTextViewText(R.id.widget_ram, msg ?: "RAM ${SysInfo.ram(ctx).percent}% used")
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            v.setOnClickPendingIntent(
                R.id.widget_boost,
                PendingIntent.getBroadcast(
                    ctx, 1, Intent(ctx, BoostWidget::class.java).setAction(ACTION_BOOST), flags
                )
            )
            v.setOnClickPendingIntent(
                R.id.widget_ram,
                PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java), flags)
            )
            v.setOnClickPendingIntent(
                R.id.widget_clean,
                PendingIntent.getActivity(ctx, 3, Intent(ctx, CleanerActivity::class.java), flags)
            )
            return v
        }
    }

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        updateAll(ctx)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == ACTION_BOOST) {
            updateAll(ctx, "Boosting…")
            val pending = goAsync()
            thread {
                try {
                    val freed = SysInfo.boost(ctx)
                    updateAll(
                        ctx,
                        "Freed ${Formatter.formatShortFileSize(ctx, freed)} • RAM ${SysInfo.ram(ctx).percent}%"
                    )
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
