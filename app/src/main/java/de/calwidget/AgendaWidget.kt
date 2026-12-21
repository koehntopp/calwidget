package de.calwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.TypedValue
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.ZoneId

class AgendaWidget : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_REFRESH, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED -> refresh(context)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onDisabled(context: Context) {
        CalendarChangeJob.cancel(context)
        context.getSystemService(AlarmManager::class.java).cancel(refreshIntent(context))
    }

    companion object {
        private const val ACTION_REFRESH = "de.calwidget.REFRESH"

        /** Android 12+ stretches anything shorter unless the app may set exact alarms. */
        private const val ALARM_WINDOW_MILLIS = 10 * 60 * 1000L

        /** Redraws every placed widget and arranges the next refresh. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, AgendaWidget::class.java))
            if (ids.isEmpty()) return

            val events = loadEvents(context)
            manager.updateAppWidget(ids, buildViews(context, events))
            if (Build.VERSION.SDK_INT < 31) {
                @Suppress("DEPRECATION")
                manager.notifyAppWidgetViewDataChanged(ids, R.id.list)
            }

            if (hasCalendarPermission(context)) CalendarChangeJob.schedule(context)
            scheduleRefresh(context, events)
        }

        private fun buildViews(context: Context, events: List<Event>): RemoteViews {
            val allowed = hasCalendarPermission(context)
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, if (allowed) OpenEventActivity::class.java else MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            // Mutable so that each row can fill in its own event.
            val rowTemplate = PendingIntent.getActivity(
                context, 1,
                Intent(context, OpenEventActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
            )
            return RemoteViews(context.packageName, R.layout.widget).apply {
                if (Build.VERSION.SDK_INT >= 31) {
                    // Sent as one update: with a service, newer Androids can put stale views back.
                    val items = RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1)
                    buildRows(context, events).forEachIndexed { i, row -> items.addItem(i.toLong(), row) }
                    setRemoteAdapter(R.id.list, items.build())
                } else {
                    @Suppress("DEPRECATION")
                    setRemoteAdapter(R.id.list, Intent(context, AgendaService::class.java))
                }
                setEmptyView(R.id.list, R.id.empty)
                setTextViewTextSize(
                    R.id.empty, TypedValue.COMPLEX_UNIT_SP, Settings(context).textSizeSp.toFloat(),
                )
                setTextViewText(
                    R.id.empty,
                    context.getString(if (allowed) R.string.no_events else R.string.needs_permission),
                )
                setOnClickPendingIntent(R.id.empty, open)
                setPendingIntentTemplate(R.id.list, rowTemplate)
            }
        }

        /** Wakes when the next event ends, so it drops off the list, or at midnight. */
        private fun scheduleRefresh(context: Context, events: List<Event>) {
            val now = System.currentTimeMillis()
            val midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())
                .toInstant().toEpochMilli()
            val nextEnd = events.filter { !it.allDay && it.endMillis > now }
                .minOfOrNull { it.endMillis } ?: midnight
            context.getSystemService(AlarmManager::class.java)
                .setWindow(
                    AlarmManager.RTC, minOf(midnight, nextEnd) + 1000, ALARM_WINDOW_MILLIS, refreshIntent(context),
                )
        }

        private fun refreshIntent(context: Context) = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, AgendaWidget::class.java).setAction(ACTION_REFRESH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
