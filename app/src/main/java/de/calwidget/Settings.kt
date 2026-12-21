package de.calwidget

import android.content.Context
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Instances

data class CalendarInfo(val id: Long, val name: String, val account: String, val color: Int, val visible: Boolean)

/** What the user picked on the settings screen. Shared by all placed widgets. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var textSizeSp: Int
        get() = prefs.getInt(TEXT_SIZE, DEFAULT_TEXT_SIZE).coerceIn(MIN_TEXT_SIZE, MAX_TEXT_SIZE)
        set(value) = prefs.edit().putInt(TEXT_SIZE, value).apply()

    fun isShown(calendar: CalendarInfo) = when (calendar.id) {
        in ids(SHOWN) -> true
        in ids(HIDDEN) -> false
        else -> calendar.visible
    }

    /** Stores only departures from the calendar app, so all other calendars keep following it. */
    fun setShown(calendar: CalendarInfo, show: Boolean) {
        val shown = ids(SHOWN) - calendar.id
        val hidden = ids(HIDDEN) - calendar.id
        val differs = show != calendar.visible
        prefs.edit()
            .putStringSet(SHOWN, (if (differs && show) shown + calendar.id else shown).toStrings())
            .putStringSet(HIDDEN, (if (differs && !show) hidden + calendar.id else hidden).toStrings())
            .apply()
    }

    /** The same rule as [isShown], as a condition for querying event instances. */
    fun instanceSelection(): String {
        val shown = ids(SHOWN).joinToString(",")
        val hidden = ids(HIDDEN).joinToString(",")
        return "(${Instances.CALENDAR_ID} IN ($shown) OR " +
            "(${Instances.VISIBLE} = 1 AND ${Instances.CALENDAR_ID} NOT IN ($hidden)))"
    }

    private fun ids(key: String): Set<Long> =
        prefs.getStringSet(key, null).orEmpty().mapNotNull(String::toLongOrNull).toSet()

    private fun Set<Long>.toStrings() = map(Long::toString).toSet()

    companion object {
        const val MIN_TEXT_SIZE = 10
        const val MAX_TEXT_SIZE = 30

        /** Matches event_text_size, which the static widget preview uses. */
        private const val DEFAULT_TEXT_SIZE = 17

        private const val TEXT_SIZE = "text_size"
        private const val SHOWN = "shown_calendars"
        private const val HIDDEN = "hidden_calendars"
    }
}

/** Every calendar that can have events on this device, grouped by account. */
fun loadCalendars(context: Context): List<CalendarInfo> {
    if (!hasCalendarPermission(context)) return emptyList()

    val columns = arrayOf(
        Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME,
        Calendars.CALENDAR_COLOR, Calendars.VISIBLE,
    )
    // Calendars that are not synced have no events; local ones never sync but do.
    val selection = "${Calendars.SYNC_EVENTS} = 1 OR ${Calendars.VISIBLE} = 1 OR " +
        "${Calendars.ACCOUNT_TYPE} = 'LOCAL'"

    val calendars = mutableListOf<CalendarInfo>()
    context.contentResolver.query(Calendars.CONTENT_URI, columns, selection, null, null)?.use { c ->
        while (c.moveToNext()) {
            val account = c.getString(2).orEmpty()
            calendars += CalendarInfo(
                id = c.getLong(0),
                name = c.getString(1).orEmpty().ifBlank { account },
                account = account,
                color = c.getInt(3) or 0xFF000000.toInt(),
                visible = c.getInt(4) == 1,
            )
        }
    }
    return calendars.sortedWith(compareBy({ it.account }, { it.name.lowercase() }))
}
