package com.mosherif.aiobridge

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** A battery gauge like Samsung's widget: a 270° track, the level as a green arc (red at 15% and below), % inside. */
class BatteryRing(context: Context) : View(context) {
    var level: Int? = null // null: not known
        set(v) {
            field = v
            contentDescription = v?.let { "$it percent" } ?: "battery unknown"
            invalidate()
        }

    private val d = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6 * d
        strokeCap = Paint.Cap.ROUND
    }
    private val arc = Paint(track)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val box = RectF()

    override fun onDraw(c: Canvas) {
        val ink = context.obtainStyledAttributes(intArrayOf(android.R.attr.textColorPrimary)).run { getColor(0, 0).also { recycle() } }
        val inset = track.strokeWidth / 2 + d
        box.set(inset, inset, width - inset, height - inset)
        track.color = ink and 0x00FFFFFF or 0x26000000
        c.drawArc(box, 135f, 270f, false, track)
        level?.let {
            arc.color = if (it <= 15) 0xFFE5484D.toInt() else 0xFF2EBF6F.toInt()
            c.drawArc(box, 135f, 270f * it / 100, false, arc)
        }
        label.color = ink
        label.textSize = height * 0.24f
        c.drawText(level?.toString() ?: "–", width / 2f, height / 2f - (label.descent() + label.ascent()) / 2, label)
    }
}
