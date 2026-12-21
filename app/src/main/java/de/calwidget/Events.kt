package de.calwidget

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Instances
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val DAYS_AHEAD = 60L
private const val MAX_EVENTS = 50

data class Event(
    val id: Long,
    val title: String,
    val location: String,
    val color: Int,
    val allDay: Boolean,
    val beginMillis: Long,
    val endMillis: Long,
    val start: LocalDateTime,
    /** Exclusive: an all-day event on the 21st ends on the 22nd at 00:00. */
    val end: LocalDateTime,
) {
    val lastDay: LocalDate
        get() = if (end > start) end.minusNanos(1).toLocalDate() else start.toLocalDate()
}

fun hasCalendarPermission(context: Context) =
    context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

/** Current and upcoming events from the calendars chosen in [Settings], earliest start first. */
fun loadEvents(context: Context): List<Event> {
    if (!hasCalendarPermission(context)) return emptyList()

    val zone = ZoneId.systemDefault()
    val now = LocalDateTime.now(zone)
    // All-day events are stored in UTC, so query a day more on each side and filter in local time.
    val from = now.minusDays(1).atZone(zone).toInstant().toEpochMilli()
    val lastStart = now.plusDays(DAYS_AHEAD)
    val to = lastStart.plusDays(1).atZone(zone).toInstant().toEpochMilli()

    val uri = Instances.CONTENT_URI.buildUpon()
        .also { ContentUris.appendId(it, from) }
        .also { ContentUris.appendId(it, to) }
        .build()
    val columns = arrayOf(
        Instances.EVENT_ID, Instances.TITLE, Instances.EVENT_LOCATION, Instances.DISPLAY_COLOR,
        Instances.ALL_DAY, Instances.BEGIN, Instances.END,
    )
    val selection = Settings(context).instanceSelection() + " AND " +
        "(${Instances.SELF_ATTENDEE_STATUS} IS NULL OR " +
        "${Instances.SELF_ATTENDEE_STATUS} != ${Attendees.ATTENDEE_STATUS_DECLINED})"

    val events = mutableListOf<Event>()
    context.contentResolver.query(uri, columns, selection, null, null)?.use { c ->
        while (c.moveToNext()) {
            val allDay = c.getInt(4) == 1
            val eventZone = if (allDay) ZoneOffset.UTC else zone
            val begin = c.getLong(5)
            val end = c.getLong(6)
            events += Event(
                id = c.getLong(0),
                title = c.getString(1).orEmpty().trim().ifEmpty { context.getString(R.string.no_title) },
                location = c.getString(2).orEmpty().replace(Regex("\\s+"), " ").trim(),
                color = c.getInt(3) or 0xFF000000.toInt(),
                allDay = allDay,
                beginMillis = begin,
                endMillis = end,
                start = LocalDateTime.ofInstant(Instant.ofEpochMilli(begin), eventZone),
                end = LocalDateTime.ofInstant(Instant.ofEpochMilli(end), eventZone),
            )
        }
    }
    return events
        .filter { it.start < lastStart && (it.end > now || it.start >= now) }
        .sortedWith(compareBy({ it.start }, { !it.allDay }, { it.title }))
        .take(MAX_EVENTS)
}

/** "21.12.", "30.11.–21.12." or "18.12. 18:00", in the order and clock the device uses. */
class DateLabels(context: Context) {
    private val locale: Locale = context.resources.configuration.locales[0]
    private val day = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dM"), locale)
    private val time = DateTimeFormatter.ofPattern(
        DateFormat.getBestDateTimePattern(locale, if (DateFormat.is24HourFormat(context)) "Hm" else "hm"),
        locale,
    )

    fun of(event: Event): String {
        val first = day.format(event.start)
        return when {
            !event.allDay && event.end <= event.start.plusDays(1) -> "$first ${time.format(event.start)}"
            event.lastDay > event.start.toLocalDate() -> "$first–${day.format(event.lastDay)}"
            else -> first
        }
    }
}
