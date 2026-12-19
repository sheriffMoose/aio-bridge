package com.mosherif.aiobridge

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** The app's few colours and view builders (plain Android views, no extra dependencies). */
object Ui {
    val BG = Color.parseColor("#0F1115")
    val CARD = Color.parseColor("#1A1D23")
    val TEXT = Color.parseColor("#ECEEF2")
    val MUTED = Color.parseColor("#9AA1AD")
    val GOOD = Color.parseColor("#5FD3A0")
    val WARN = Color.parseColor("#F2B84B")
    val BAD = Color.parseColor("#F07167")
    val ACCENT = Color.parseColor("#7AA7FF")

    fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    fun rounded(color: Int, radius: Float, stroke: Int? = null) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            if (stroke != null) setStroke(2, stroke)
        }

    fun Context.card(title: String, body: LinearLayout.() -> Unit) =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, dp(18).toFloat())
            setPadding(dp(18), dp(16), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
            addView(text(title.uppercase(), 12f, MUTED, bold = true).apply { letterSpacing = 0.12f })
            body()
        }

    fun Context.text(t: CharSequence, size: Float = 15f, color: Int = TEXT, bold: Boolean = false) =
        TextView(this).apply {
            text = t
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    /** A coloured dot and a label, e.g. "● Connected". */
    fun Context.chip(label: String, color: Int) =
        text("●  $label", 13f, color, bold = true).apply {
            background = rounded(Color.argb(40, Color.red(color), Color.green(color), Color.blue(color)), dp(12).toFloat())
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }

    fun Context.button(label: String, primary: Boolean = false, onClick: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTextColor(if (primary) BG else TEXT)
            background = if (primary) rounded(ACCENT, dp(12).toFloat()) else rounded(Color.TRANSPARENT, dp(12).toFloat(), MUTED)
            minHeight = dp(44)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }

    /** Title and subtitle on the left, [end] on the right. */
    fun Context.row(title: String, subtitle: CharSequence, end: View?) =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(text(title, 16f, bold = true))
                    addView(text(subtitle, 13f, MUTED).apply { if (subtitle.isEmpty()) visibility = View.GONE })
                },
                LinearLayout.LayoutParams(0, -2, 1f),
            )
            if (end != null) addView(end)
        }
}
