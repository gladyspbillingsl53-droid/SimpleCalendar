package com.simplecalendar.app

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONArray

class CalendarWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val prefs = context.getSharedPreferences("simple_calendar", Context.MODE_PRIVATE)
        val raw = prefs.getString("events", "[]") ?: "[]"
        val events = runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).map { i -> val o = a.getJSONObject(i); CalendarEvent(o.optLong("id"), o.optString("date"), o.optString("title"), o.optString("time"), o.optString("note"), o.optInt("reminder")) }
        }.getOrDefault(emptyList())
        ids.forEach { update(context, manager, it, events) }
    }

    companion object {
        fun update(context: Context, manager: AppWidgetManager, id: Int, events: List<CalendarEvent>) {
            val today = LocalDate.now()
            val upcoming = events.filter { runCatching { LocalDate.parse(it.date).isAfter(today.minusDays(1)) }.getOrDefault(false) }
                .sortedBy { it.date }.take(2)
            val views = RemoteViews(context.packageName, R.layout.calendar_widget)
            views.setTextViewText(R.id.widget_date, today.format(DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)))
            views.setTextViewText(R.id.widget_event_one, upcoming.getOrNull(0)?.let { "${it.date}  ${it.title}" } ?: "暂无近期日程")
            views.setTextViewText(R.id.widget_event_two, upcoming.getOrNull(1)?.let { "${it.date}  ${it.title}" } ?: "")
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (open != null) {
                val pending = android.app.PendingIntent.getActivity(context, 0, open, android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
                views.setOnClickPendingIntent(R.id.widget_root, pending)
            }
            manager.updateAppWidget(id, views)
        }
    }
}
