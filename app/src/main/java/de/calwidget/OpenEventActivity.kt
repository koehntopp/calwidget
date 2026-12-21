package de.calwidget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Intent
import android.os.Bundle
import android.provider.CalendarContract
import android.widget.Toast

/**
 * Invisible hop from the widget to the calendar app. Android 14+ forbids mutable pending intents
 * without an explicit target, so rows cannot point at the calendar app directly.
 */
class OpenEventActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra(EXTRA_EVENT_ID, -1)
        val view = Intent(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (id >= 0) {
            view.data = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)
            for (key in listOf(CalendarContract.EXTRA_EVENT_BEGIN_TIME, CalendarContract.EXTRA_EVENT_END_TIME)) {
                view.putExtra(key, intent.getLongExtra(key, 0))
            }
        } else {
            view.data = ContentUris.withAppendedId(
                CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build(),
                System.currentTimeMillis(),
            )
        }
        try {
            startActivity(view)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_calendar_app, Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    companion object {
        const val EXTRA_EVENT_ID = "event_id"
    }
}
