package de.calwidget

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/** Settings screen: asks for calendar access, then offers font size, calendars and placing the widget. */
class MainActivity : Activity() {
    private val settings by lazy { Settings(this) }
    private lateinit var button: Button
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var denied = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            // Keep the widget even if access is refused; it then shows a hint to tap.
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        }

        setContentView(R.layout.settings)
        button = findViewById(R.id.button)
        setUpTextSize()

        if (!hasCalendarPermission(this) && savedInstanceState == null) requestAccess()
    }

    override fun onResume() {
        super.onResume()
        updateScreen()
    }

    /** The home screen is out of sight until now, so one redraw covers every change made here. */
    override fun onPause() {
        super.onPause()
        AgendaWidget.refresh(this)
    }

    private fun setUpTextSize() {
        val value = findViewById<TextView>(R.id.text_size_value)
        fun show(size: Int) {
            value.text = getString(R.string.text_size_value, size)
            value.textSize = size.toFloat()
        }
        findViewById<SeekBar>(R.id.text_size).apply {
            min = Settings.MIN_TEXT_SIZE
            max = Settings.MAX_TEXT_SIZE
            progress = settings.textSizeSp
            show(progress)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, size: Int, fromUser: Boolean) {
                    settings.textSizeSp = size
                    show(size)
                }

                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }
    }

    private fun showCalendars() {
        val list = findViewById<LinearLayout>(R.id.calendars)
        list.removeAllViews()
        val calendars = loadCalendars(this)
        if (calendars.isEmpty()) {
            list.addView(TextView(this).apply { setText(R.string.no_calendars) })
        }
        val gap = (12 * resources.displayMetrics.density).toInt()
        for ((account, group) in calendars.groupBy { it.account }) {
            list.addView(TextView(this).apply {
                text = account
                setPadding(0, gap, 0, 0)
            })
            for (calendar in group) {
                list.addView(CheckBox(this).apply {
                    text = calendar.name
                    textSize = 16f
                    minHeight = 4 * gap
                    buttonTintList = ColorStateList.valueOf(calendar.color)
                    isChecked = settings.isShown(calendar)
                    setOnCheckedChangeListener { _, checked -> settings.setShown(calendar, checked) }
                }, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
        }
    }

    private fun updateScreen() {
        val allowed = hasCalendarPermission(this)
        findViewById<View>(R.id.settings).visibility = if (allowed) View.VISIBLE else View.GONE
        if (allowed) showCalendars()
        when {
            allowed && widgetId != AppWidgetManager.INVALID_APPWIDGET_ID -> {
                button.setText(R.string.done)
                button.setOnClickListener { finish() }
            }
            allowed -> {
                button.setText(R.string.add_widget)
                button.setOnClickListener { pinWidget() }
            }
            denied && !shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR) -> {
                // Android no longer shows the dialog; only the settings page can grant access.
                button.setText(R.string.open_settings)
                button.setOnClickListener {
                    startActivity(
                        Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                    )
                }
            }
            else -> {
                button.setText(R.string.allow)
                button.setOnClickListener { requestAccess() }
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, results: IntArray) {
        denied = !hasCalendarPermission(this)
        updateScreen() // Can arrive after onResume.
    }

    private fun requestAccess() = requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 0)

    private fun pinWidget() {
        val manager = AppWidgetManager.getInstance(this)
        val pinned = manager.isRequestPinAppWidgetSupported &&
            manager.requestPinAppWidget(ComponentName(this, AgendaWidget::class.java), null, null)
        if (!pinned) Toast.makeText(this, R.string.add_manually, Toast.LENGTH_LONG).show()
    }
}
