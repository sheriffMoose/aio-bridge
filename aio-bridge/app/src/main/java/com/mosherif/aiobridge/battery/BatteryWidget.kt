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
    /** [kind]: phone, glasses, ring, audio, watch or other, which picks the icon. */
    data class Entry(val name: String, val percent: Int, val kind: String, val charging: Boolean = false)

    const val SLOTS = 4
    private const val SIZE = 100

    /** Phone, glasses, then the battery module's devices (ring first), with known levels only. */
    fun entries(phone: Entry?, glasses: Int?, devices: JSONArray): List<Entry> {
        val out = mutableListOf<Entry>()
        phone?.let { out += it.copy(name = shortName(it.name)) }
        glasses?.let { out += Entry("Even G2", it, "glasses") }
        for (i in 0 until devices.length()) {
            val d = devices.getJSONObject(i)
            out += Entry(shortName(d.getString("name")), d.getInt("percent"), d.optString("kind", "other"))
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

    /**
     * Drawn like the glasses plugin's gauges: a 270° track open at the bottom, the level as the bright arc, the
     * device's line icon inside, the percent in the gap and the name under it; black if the slot is empty.
     */
    private fun png(e: Entry?): String {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.BLACK)
        if (e != null) {
            val cx = 50f
            val cy = 40f
            val r = 30f
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 5f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val box = RectF(cx - r, cy - r, cx + r, cy + r)
            stroke.color = Color.rgb(0x22, 0x22, 0x22) // the display lifts dark greys: keep the empty track faint
            c.drawArc(box, 135f, 270f, false, stroke)
            stroke.color = Color.WHITE
            c.drawArc(box, 135f, 270f * e.percent / 100f, false, stroke)
            c.save()
            c.translate(cx, cy - 2f)
            c.scale(r / 34f, r / 34f) // the icons are drawn for the plugin's 34 px ring
            stroke.strokeWidth = 2.2f
            c.drawPath(icon(e.kind), stroke)
            c.restore()
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
                textSize = 16f
            }
            val label = "${e.percent}"
            c.drawText(label, cx, cy + r + 6f, text)
            if (e.charging) { // a small bolt left of the number (an emoji would come out in colour)
                val x = cx - text.measureText(label) / 2 - 7f
                val y = cy + r
                val bolt = android.graphics.Path().apply {
                    moveTo(x + 2, y - 6); lineTo(x - 3, y + 1); lineTo(x, y + 1); lineTo(x - 2, y + 7); lineTo(x + 3, y - 1); lineTo(x, y - 1); close()
                }
                c.drawPath(bolt, text)
            }
            text.isFakeBoldText = false
            text.textSize = 13f
            text.color = Color.rgb(0xbb, 0xbb, 0xbb)
            c.drawText(e.name.take(12), cx, 95f, text)
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** The plugin's line icons (draw.ts), centred on (0, 0), about 26 px. */
    private fun icon(kind: String) =
        android.graphics.Path().apply {
            fun circle(x: Float, y: Float, r: Float) = addCircle(x, y, r, android.graphics.Path.Direction.CW)
            when (kind) {
                "phone" -> {
                    addRoundRect(RectF(-7f, -12f, 7f, 12f), 3f, 3f, android.graphics.Path.Direction.CW)
                    moveTo(-2f, 8f); lineTo(2f, 8f)
                }
                "glasses" -> {
                    circle(-8f, 1f, 6f); circle(8f, 1f, 6f)
                    moveTo(-2f, 0f); quadTo(0f, -3f, 2f, 0f)
                    moveTo(-14f, 0f); lineTo(-15f, -4f)
                    moveTo(14f, 0f); lineTo(15f, -4f)
                }
                "ring" -> {
                    addOval(RectF(-11f, -7f, 11f, 7f), android.graphics.Path.Direction.CW)
                    addOval(RectF(-7f, -3f, 7f, 5f), android.graphics.Path.Direction.CW)
                }
                "audio" -> for (dx in listOf(-6f, 6f)) {
                    circle(dx, -5f, 4f)
                    moveTo(dx, -1f); lineTo(dx, 9f)
                }
                "watch" -> {
                    addRoundRect(RectF(-8f, -8f, 8f, 8f), 4f, 4f, android.graphics.Path.Direction.CW)
                    moveTo(-4f, -8f); lineTo(-3f, -13f); lineTo(3f, -13f); lineTo(4f, -8f)
                    moveTo(-4f, 8f); lineTo(-3f, 13f); lineTo(3f, 13f); lineTo(4f, 8f)
                }
                else -> circle(0f, 0f, 3f)
            }
        }
}
