package com.mosherif.aiobridge.pc

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.util.Locale
import org.json.JSONObject

/**
 * PC Stats' dashboard widget data, pushed to the relay each minute: four 100x100 metric tiles drawn like the plugin's
 * (`c0`..`c3` for the card, the same as `e0`..`e3` for the expanded view), the other eight metrics as text (`more`)
 * and a status line (`status`, empty while the PC answers). Sparklines show the last hour, one point a minute.
 */
class PcWidget {
    /** As plugins/pc-stats/src/metrics.ts. */
    data class Metric(val key: String, val label: String, val unit: String, val decimals: Int = 0, val hot: (Double) -> Boolean = { false })

    private val history = KEYS.associateWith { ArrayDeque<Double?>() }

    /** Records this minute's [values] (aio-server's `values`; null when offline: a gap) and returns the widget JSON. */
    @Synchronized
    fun update(values: JSONObject?, chosen: List<String>, status: String = ""): String {
        for (k in KEYS) history.getValue(k).apply {
            addLast(value(values, k))
            while (size > POINTS) removeFirst()
        }
        val keys = keys(chosen)
        val o = JSONObject().put("more", if (values == null) status else more(values, keys)).put("status", status)
        keys.forEachIndexed { i, k ->
            val png = tile(METRICS.first { it.key == k }, value(values, k), history.getValue(k))
            o.put("c$i", png).put("e$i", png)
        }
        return o.toString()
    }

    companion object {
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
        const val TILES = 4
        const val POINTS = 60 // an hour of minutes
        private const val SIZE = 100

        /** The plugin's first metrics, filled up to four from the default order without repeats. */
        fun keys(chosen: List<String>) = (chosen.filter { it in KEYS } + KEYS).distinct().take(TILES)

        fun value(values: JSONObject?, k: String): Double? =
            values?.takeUnless { it.isNull(k) }?.optDouble(k)?.takeUnless { it.isNaN() }

        fun fmt(m: Metric, v: Double?) =
            when {
                v == null -> "--"
                m.decimals == 1 -> String.format(Locale.US, "%.1f", v)
                else -> Math.round(v).toString()
            }

        /** "RAM 12.3GB · PING 23ms · …" for the metrics not on a tile (unit kept on its number when the line wraps). */
        fun more(values: JSONObject?, keys: List<String>) =
            METRICS.filter { it.key !in keys }.joinToString(" · ") { m -> "${m.label} ${fmt(m, value(values, m.key))}${m.unit}" }

        /** One tile as draw.ts draws a cell: label top-left, big value + unit, sparkline in the bottom third, frame when hot. */
        private fun tile(m: Metric, v: Double?, hist: Collection<Double?>): String {
            val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888) // transparent: unlit
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val pad = 6f
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1f
            p.color = Color.rgb(0x22, 0x22, 0x22) // the display lifts dark greys: keep the frame faint
            c.drawRect(0.5f, 0.5f, SIZE - 0.5f, SIZE - 0.5f, p)

            p.style = Paint.Style.FILL
            p.color = Color.rgb(0xbb, 0xbb, 0xbb)
            p.textSize = 14f
            c.drawText(m.label, pad, pad - p.ascent(), p)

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
            var px = 40f
            while (px > 8 && width(px) > SIZE - 2 * pad) px--
            val vy = pad + 14 + 1
            p.typeface = bold
            p.textSize = px
            p.color = if (v == null) Color.rgb(0x88, 0x88, 0x88) else Color.WHITE
            c.drawText(num, pad, vy - p.ascent(), p)
            val nw = p.measureText(num)
            p.typeface = Typeface.DEFAULT
            p.textSize = px * 0.5f
            p.color = Color.rgb(0xbb, 0xbb, 0xbb)
            c.drawText(m.unit, pad + nw + 3, vy + px * 0.4f - p.ascent(), p)

            // Right-aligned over the hour, like aio-server's null-padded minute; % on 0-100, others min..max.
            val pts = List(POINTS - hist.size) { null } + hist
            val real = pts.filterNotNull()
            if (real.size > 1) {
                val pct = m.key.endsWith("_pct")
                val lo = if (pct) 0.0 else real.min()
                val hi = if (pct) 100.0 else real.max()
                val top = SIZE * 2f / 3
                val bot = SIZE - pad
                val path = Path()
                var pen = false
                pts.forEachIndexed { i, y ->
                    if (y == null) {
                        pen = false
                        return@forEachIndexed
                    }
                    val x = pad + i.toFloat() / (POINTS - 1) * (SIZE - 2 * pad)
                    val yy = bot - ((y - lo) / (if (hi - lo == 0.0) 1.0 else hi - lo)).toFloat() * (bot - top)
                    if (pen) path.lineTo(x, yy) else path.moveTo(x, yy)
                    pen = true
                }
                p.style = Paint.Style.STROKE
                p.strokeWidth = 1.5f
                p.strokeJoin = Paint.Join.ROUND
                p.color = Color.WHITE
                c.drawPath(path, p)
            }

            if (v != null && m.hot(v)) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 4f
                p.color = Color.WHITE
                c.drawRect(2f, 2f, SIZE - 2f, SIZE - 2f, p)
            }
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
    }
}
