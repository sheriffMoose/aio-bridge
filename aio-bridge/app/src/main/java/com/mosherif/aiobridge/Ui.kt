package com.mosherif.aiobridge

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The app's look, as plain Android views: a quiet settings screen that follows the phone's light or dark theme. One
 * accent (lens blue) for actions; green, amber and red only for state.
 */
class Ui(private val c: Context) {
    private val night = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    val bg = col(if (night) "#15191E" else "#F2F4F6")
    val surface = col(if (night) "#1E242B" else "#FFFFFF")
    val ink = col(if (night) "#E7EBEF" else "#1D2733")
    val muted = col(if (night) "#9BA5B0" else "#5C6672")
    val line = col(if (night) "#2C343D" else "#E3E7EB")
    val accent = col(if (night) "#86BBD6" else "#2C6E8E")
    val good = col(if (night) "#6FCB9F" else "#2E7D5B")
    val caution = col(if (night) "#E0A458" else "#A35A12")
    val bad = col(if (night) "#F2948C" else "#B3261E")

    fun dp(v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun text(t: CharSequence = "", size: Float = 16f, color: Int = ink, medium: Boolean = false) =
        TextView(c).apply {
            text = t
            textSize = size
            setTextColor(color)
            typeface = if (medium) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
            setLineSpacing(0f, 1.15f)
        }

    /** A section: a sentence-case heading, then one white group whose rows are split by hairlines. */
    fun section(title: String, rows: LinearLayout) =
        LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(28), 0, 0)
            addView(text(title, 14f, muted, medium = true).apply { setPadding(dp(4), 0, 0, dp(8)) })
            addView(rows.apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(surface)
                    cornerRadius = dp(14).toFloat()
                }
                clipToOutline = true
            })
        }

    /** One row: title and an optional line under it on the left, [end] on the right; tappable when [onClick] is set. */
    fun row(title: CharSequence, detail: CharSequence?, end: View? = null, detailColor: Int = muted, onClick: (() -> Unit)? = null) =
        LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(64)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addView(
                LinearLayout(c).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(text(title, 16f))
                    if (!detail.isNullOrEmpty()) addView(text(detail, 14f, detailColor).apply { setPadding(0, dp(2), 0, 0) })
                },
                LinearLayout.LayoutParams(0, -2, 1f),
            )
            if (end != null) addView(end, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(12) })
            if (onClick != null) {
                isClickable = true
                background = RippleDrawable(ColorStateList.valueOf(Color.argb(30, Color.red(ink), Color.green(ink), Color.blue(ink))), null, null)
                setOnClickListener { onClick() }
            }
        }

    /** A hairline between rows, inset to line up with the text. */
    fun divider() = View(c).apply {
        setBackgroundColor(line)
        layoutParams = LinearLayout.LayoutParams(-1, 1).apply { leftMargin = dp(16) }
    }

    /** A text action in the accent colour (or red when it takes something away). */
    fun action(label: String, destructive: Boolean = false, onClick: () -> Unit) =
        text(label, 15f, if (destructive) bad else accent, medium = true).apply {
            setPadding(dp(10), dp(8), dp(10), dp(8))
            isClickable = true
            isFocusable = true
            background = RippleDrawable(ColorStateList.valueOf(Color.argb(40, Color.red(accent), Color.green(accent), Color.blue(accent))), null,
                GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(8).toFloat() })
            setOnClickListener { onClick() }
        }

    /** The one filled button, for the step the screen is waiting on. */
    fun primary(label: String, onClick: () -> Unit) =
        text(label, 16f, if (night) col("#10202A") else Color.WHITE, medium = true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(20), 0, dp(20), 0)
            isClickable = true
            isFocusable = true
            background = RippleDrawable(ColorStateList.valueOf(Color.argb(60, 255, 255, 255)), GradientDrawable().apply {
                setColor(accent)
                cornerRadius = dp(24).toFloat()
            }, null)
            setOnClickListener { onClick() }
        }

    /** Rows joined by hairlines. */
    fun LinearLayout.rows(views: List<View>) {
        removeAllViews()
        views.forEachIndexed { i, v ->
            if (i > 0) addView(divider())
            addView(v)
        }
    }

    private fun col(hex: String) = Color.parseColor(hex)
}
