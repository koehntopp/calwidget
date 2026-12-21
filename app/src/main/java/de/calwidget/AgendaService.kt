package de.calwidget

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.provider.CalendarContract
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import kotlin.math.ceil

/** Turns events into the widget's rows. */
fun buildRows(context: Context, events: List<Event>): List<RemoteViews> {
    val labels = DateLabels(context)
    val dates = events.map(labels::of)
    val textSize = Settings(context).textSizeSp.toFloat()
    // One width for all rows lines the titles up without cutting off any date.
    val paint = Paint()
    paint.typeface = Typeface.create(context.getString(R.string.event_font), Typeface.NORMAL)
    paint.textSize =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSize, context.resources.displayMetrics)
    val dateWidth = ceil(dates.maxOfOrNull(paint::measureText) ?: 0f).toInt()

    return events.zip(dates) { event, date ->
        val text = SpannableStringBuilder(event.title)
        if (event.location.isNotEmpty()) {
            text.append(
                " " + event.location,
                ForegroundColorSpan(context.getColor(R.color.text_secondary)),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        RemoteViews(context.packageName, R.layout.widget_row).apply {
            setInt(R.id.color, "setBackgroundColor", event.color)
            setInt(R.id.date, "setMinWidth", dateWidth)
            setTextViewTextSize(R.id.date, TypedValue.COMPLEX_UNIT_SP, textSize)
            setTextViewTextSize(R.id.title, TypedValue.COMPLEX_UNIT_SP, textSize)
            setTextViewText(R.id.date, date)
            setTextViewText(R.id.title, text)
            setOnClickFillInIntent(
                R.id.row,
                Intent()
                    .putExtra(OpenEventActivity.EXTRA_EVENT_ID, event.id)
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.beginMillis)
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.endMillis),
            )
        }
    }
}

/** Supplies the rows on Android 11 and older; newer versions get them with the widget update. */
class AgendaService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = AgendaFactory(applicationContext)
}

private class AgendaFactory(private val context: Context) : RemoteViewsService.RemoteViewsFactory {
    private var rows: List<RemoteViews> = emptyList()

    override fun onCreate() = Unit
    override fun onDestroy() = Unit
    override fun onDataSetChanged() {
        rows = buildRows(context, loadEvents(context))
    }

    override fun getCount() = rows.size
    override fun getViewAt(position: Int): RemoteViews? = rows.getOrNull(position)
    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount() = 1
    override fun getItemId(position: Int) = position.toLong()
    override fun hasStableIds() = false
}
