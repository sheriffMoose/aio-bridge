package com.mosherif.aiobridge.battery

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.Base64
import java.io.ByteArrayOutputStream
import org.json.JSONArray
import org.json.JSONObject

/**
 * The Battery Status dashboard widget's data (`GET /widget/battery`): a summary line and four 100x100 gauge images
 * (`g0`..`g3`, blank when unused), the largest images an Even Hub widget takes.
 */
object BatteryWidget {
    data class Entry(val name: String, val percent: Int, val charging: Boolean = false)

    const val SLOTS = 4
    private const val SIZE = 100

    /** Phone, glasses, then the battery module's devices (ring first), with known levels only. */
    fun entries(phone: Entry?, glasses: Int?, devices: JSONArray): List<Entry> {
        val out = mutableListOf<Entry>()
        phone?.let { out += it.copy(name = shortName(it.name)) }
        glasses?.let { out += Entry("Even G2", it) }
        for (i in 0 until devices.length()) {
            val d = devices.getJSONObject(i)
            out += Entry(shortName(d.getString("name")), d.getInt("percent"))
        }
        return out.take(SLOTS)
    }

    fun summary(list: List<Entry>) =
        if (list.isEmpty()) "Open Battery Status on the glasses" else list.joinToString(" · ") { "${it.name} ${it.percent}%" }

    /** "Mostafa's Buds3" → "Buds3", as the glasses plugin shows it. */
    private fun shortName(name: String) = name.replace(Regex("""^.*?['’]s\s+"""), "").trim()

    fun json(list: List<Entry>): String {
        val o = JSONObject().put("summary", summary(list))
        for (i in 0 until SLOTS) o.put("g$i", png(list.getOrNull(i)))
        return o.toString()
    }

    /** A 270° ring open at the bottom, the level as the bright arc, percent inside, name under it; black if empty. */
    private fun png(e: Entry?): String {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.BLACK)
        if (e != null) {
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 6f
                strokeCap = Paint.Cap.ROUND
            }
            val box = RectF(16f, 6f, 84f, 74f)
            stroke.color = Color.rgb(0x22, 0x22, 0x22) // the display lifts dark greys: keep the empty track faint
            c.drawArc(box, 135f, 270f, false, stroke)
            stroke.color = Color.WHITE
            c.drawArc(box, 135f, 270f * e.percent / 100f, false, stroke)
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
                textSize = 20f
            }
            val label = "${e.percent}"
            c.drawText(label, 50f, 47f, text)
            if (e.charging) { // a small bolt left of the number (an emoji would come out in colour)
                val x = 50f - text.measureText(label) / 2 - 8f
                val bolt = android.graphics.Path().apply {
                    moveTo(x + 2, 32f); lineTo(x - 4, 41f); lineTo(x, 41f); lineTo(x - 2, 48f); lineTo(x + 4, 39f); lineTo(x, 39f); close()
                }
                c.drawPath(bolt, text)
            }
            text.isFakeBoldText = false
            text.textSize = 14f
            text.color = Color.rgb(0xbb, 0xbb, 0xbb)
            c.drawText(e.name.take(12), 50f, 94f, text)
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
