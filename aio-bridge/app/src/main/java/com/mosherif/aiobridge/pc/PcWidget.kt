package com.mosherif.aiobridge.pc

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * PC Stats' dashboard widget data, pushed to the relay at the user's widget refresh rate: for the card, the plugin's whole grid drawn like
 * its grid view (no sparklines) on one 200x200 canvas, sent as four 100x100 quarters (`c0`..`c3` TL, TR, BL, BR); for
 * the expanded view, the same grid as text, one string per column (`x0`..`x3`), and a status line (`status`, empty
 * while the PC answers).
 */
object PcWidget {
    /** As plugins/pc-stats/src/metrics.ts. */
    data class Metric(val key: String, val label: String, val unit: String, val decimals: Int = 0, val hot: (Double) -> Boolean = { false })

    /** As plugins/pc-stats/src/layout.ts: [cells] holds cols*rows metric keys or nulls (empty cells). */
    data class Layout(val cols: Int, val rows: Int, val cells: List<String?>)

    private val atLeast = { n: Int -> { v: Double -> v >= n } }

    val METRICS = listOf(
        Metric("cpu_pct", "CPU", "%", hot = atLeast(95)),
        Metric("cpu_temp", "CPU", "°C", hot = atLeast(90)),
        Metric("cpu_w", "CPU", "W"),
        Metric("ram_pct", "RAM", "%", hot = atLeast(95)),
        Metric("ram_gb", "RAM", "GB", 1),
        Metric("ping_ms", "PING", "ms", hot = atLeast(80)),
        Metric("vram_pct", "VRAM", "%", hot = atLeast(95)),
        Metric("vram_gb", "VRAM", "GB", 1),
        Metric("fps", "FPS", "", hot = { it < 30 }),
        Metric("gpu_pct", "GPU", "%", hot = atLeast(95)),
        Metric("gpu_temp", "GPU", "°C", hot = atLeast(83)),
        Metric("gpu_w", "GPU", "W"),
    )
    val KEYS = METRICS.map { it.key }
    val DEFAULT_LAYOUT = Layout(3, 4, KEYS)
    private const val SIZE = 200
    private const val HALF = SIZE / 2

    /** The plugin's `layout` param, or null when it isn't one: 1-4 cols and rows, cols*rows cells, each a known key or null. */
    fun layout(o: JSONObject?): Layout? {
        val a = o?.optJSONArray("cells") ?: return null
        val cols = o.optInt("cols")
        val rows = o.optInt("rows")
        if (cols !in 1..4 || rows !in 1..4 || a.length() != cols * rows) return null
        val cells = (0 until a.length()).map { a.opt(it) }
        if (cells.any { it != JSONObject.NULL && (it as? String) !in KEYS }) return null
        return Layout(cols, rows, cells.map { it as? String })
    }

    fun json(l: Layout): JSONObject = JSONObject().put("cols", l.cols).put("rows", l.rows).put("cells", JSONArray(l.cells.map { it ?: JSONObject.NULL }))

    /** The widget JSON for [values] (aio-server's `values`; null when offline: every tile shows "--"). */
    fun update(values: JSONObject?, layout: Layout, status: String = ""): String {
        val o = JSONObject().put("status", status)
        grid(layout, values).forEachIndexed { i, png -> o.put("c$i", png) }
        columns(layout, values).forEachIndexed { i, t -> o.put("x$i", t) }
        return o.toString()
    }

    /**
     * The expanded view's four column texts: per grid row a label line then a value line ("41 %", " !" when hot, "--"
     * when missing); an empty cell keeps two blank lines so rows line up across columns.
     */
    // shortcut: the expanded view has 4 fixed column containers, so a grid under 4 cols leaves the right side empty; position containers per grid if that bothers.
    fun columns(l: Layout, values: JSONObject?): List<String> =
        (0 until 4).map { c ->
            if (c >= l.cols) "" else (0 until l.rows).joinToString("\n") { r ->
                val m = METRICS.firstOrNull { it.key == l.cells[r * l.cols + c] } ?: return@joinToString "\n"
                val v = value(values, m.key)
                m.label + "\n" + if (v == null) "--" else "${fmt(m, v)} ${m.unit}".trim() + if (m.hot(v)) " !" else ""
            }
        }

    fun value(values: JSONObject?, k: String): Double? =
        values?.takeUnless { it.isNull(k) }?.optDouble(k)?.takeUnless { it.isNaN() }

    fun fmt(m: Metric, v: Double?) =
        when {
            v == null -> "--"
            m.decimals == 1 -> String.format(Locale.US, "%.1f", v)
            else -> Math.round(v).toString()
        }

    /** Cell [i] of the 200x200 canvas, as the plugin's cellRect: floor sizes, the last col/row absorbs the remainder. */
    fun cellRect(l: Layout, i: Int): Rect {
        val c = i % l.cols
        val r = i / l.cols
        val w = SIZE / l.cols
        val h = SIZE / l.rows
        return Rect(c * w, r * h, if (c == l.cols - 1) SIZE else (c + 1) * w, if (r == l.rows - 1) SIZE else (r + 1) * h)
    }

    /** The grid as draw.ts draws it, minus sparklines; returns the four quarters as base64 PNGs: TL, TR, BL, BR. */
    private fun grid(l: Layout, values: JSONObject?): List<String> {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888) // transparent: unlit
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        l.cells.forEachIndexed { i, k ->
            val r = cellRect(l, i)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1f
            p.color = Color.rgb(0x22, 0x22, 0x22) // the display lifts dark greys: keep separators faint
            c.drawRect(r.left + 0.5f, r.top + 0.5f, r.right - 0.5f, r.bottom - 0.5f, p)
            METRICS.firstOrNull { it.key == k }?.let { tile(c, p, it, value(values, it.key), r) }
        }
        return listOf(0 to 0, HALF to 0, 0 to HALF, HALF to HALF).map { (x, y) ->
            val out = ByteArrayOutputStream()
            Bitmap.createBitmap(bmp, x, y, HALF, HALF).compress(Bitmap.CompressFormat.PNG, 100, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
    }

    /** Label top-left, then the big value + unit sized to the rest of the tile; a thick frame when hot. */
    private fun tile(c: Canvas, p: Paint, m: Metric, v: Double?, r: Rect) {
        val side = minOf(r.width(), r.height())
        val pad = maxOf(4f, side * 0.06f)
        val labelPx = (side * 0.18f).coerceIn(10f, 24f)
        p.style = Paint.Style.FILL
        p.typeface = Typeface.DEFAULT
        p.color = Color.rgb(0xbb, 0xbb, 0xbb)
        p.textSize = labelPx
        c.drawText(m.label, r.left + pad, r.top + pad - p.ascent(), p)

        val num = fmt(m, v)
        val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        fun width(px: Float): Float {
            p.typeface = bold
            p.textSize = px
            val n = p.measureText(num)
            p.typeface = Typeface.DEFAULT
            p.textSize = px * 0.5f
            return n + 3 + p.measureText(m.unit)
        }
        val vy = r.top + pad + labelPx + 1
        var px = r.bottom - pad - vy // all the height left: no sparkline
        while (px > 8 && width(px) > r.width() - 2 * pad) px--
        p.typeface = bold
        p.textSize = px
        p.color = if (v == null) Color.rgb(0x88, 0x88, 0x88) else Color.WHITE
        c.drawText(num, r.left + pad, vy - p.ascent(), p)
        val nw = p.measureText(num)
        p.typeface = Typeface.DEFAULT
        p.textSize = px * 0.5f
        p.color = Color.rgb(0xbb, 0xbb, 0xbb)
        c.drawText(m.unit, r.left + pad + nw + 3, vy + px * 0.4f - p.ascent(), p)

        if (v != null && m.hot(v)) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3f // inside the padding, so it doesn't touch the label on a 50 px tile
            p.color = Color.WHITE
            c.drawRect(r.left + 1.5f, r.top + 1.5f, r.right - 1.5f, r.bottom - 1.5f, p)
        }
    }
}
