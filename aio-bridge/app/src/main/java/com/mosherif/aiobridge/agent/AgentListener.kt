package com.mosherif.aiobridge.agent

import com.mosherif.aiobridge.R
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.mosherif.aiobridge.MainActivity
import com.mosherif.aiobridge.tv.Backoff
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Holds even-agent's `GET /v1/events` stream open (over Tailscale) and turns each event into a phone notification,
 * which the Even app mirrors to the glasses. Runs inside BridgeService; off until a server and token are set.
 */
object AgentListener {
    private const val TAG = "AioAgent"
    private const val CHANNEL = "agent"

    @Volatile var status: String = "Off"
        private set

    @Volatile private var thread: Thread? = null

    private fun prefs(c: Context) = c.getSharedPreferences("agent", Context.MODE_PRIVATE)

    fun url(c: Context): String = prefs(c).getString("url", "") ?: ""

    fun pairedHost(c: Context): String? = prefs(c).getString("paired_host", null)

    fun hasToken(c: Context): Boolean = !prefs(c).getString("token", null).isNullOrEmpty()

    fun on(c: Context): Boolean = prefs(c).getBoolean("on", false)

    fun save(c: Context, url: String, token: String?) {
        prefs(c).edit().putString("url", url.trim().trimEnd('/')).apply { if (!token.isNullOrBlank()) putString("token", token.trim()) }.apply()
        restart(c)
    }

    fun setOn(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("on", on).apply()
        restart(c)
    }

    /** Starts the listener if it's on and set up; called by BridgeService and after settings change. */
    @Synchronized
    fun ensure(c: Context) {
        val app = c.applicationContext
        if (thread?.isAlive == true) return
        if (!on(app)) return run { status = "Off" }
        if (url(app).isEmpty() || !hasToken(app)) return run { status = "Needs a server and token" }
        thread = Thread({ loop(app) }, "agent-events").apply {
            isDaemon = true
            start()
        }
    }

    fun reload(c: Context) = restart(c)

    @Synchronized
    private fun restart(c: Context) {
        thread?.interrupt()
        thread = null
        ensure(c)
    }

    private fun loop(c: Context) {
        val backoff = Backoff()
        val me = Thread.currentThread()
        while (!me.isInterrupted && on(c)) {
            try {
                status = "Connecting"
                listen(c) { backoff.reset() }
            } catch (e: InterruptedException) {
                break
            } catch (e: Exception) {
                status = "Can't reach the agent (${e.javaClass.simpleName})"
                Log.w(TAG, "events stream ended", e)
            }
            try {
                Thread.sleep(maxOf(backoff.next(), 2_000))
            } catch (e: InterruptedException) {
                break
            }
        }
        status = if (on(c)) status else "Off"
    }

    private fun open(c: Context, path: String): HttpURLConnection =
        (URL(url(c) + path).openConnection() as HttpURLConnection).apply {
            setRequestProperty("Authorization", "Bearer ${prefs(c).getString("token", "")}")
            connectTimeout = 10_000
        }

    private fun listen(c: Context, connected: () -> Unit) {
        val conn = open(c, "/v1/events").apply { readTimeout = 60_000 } // the server pings every 25 s
        try {
            if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
            status = "Connected"
            connected()
            val parser = SseParser()
            val reader = conn.inputStream.bufferedReader()
            val buf = CharArray(4096)
            while (!Thread.currentThread().isInterrupted) {
                val n = reader.read(buf)
                if (n < 0) break
                for (data in parser.feed(String(buf, 0, n))) AgentEvent.parse(data)?.let { notify(c, it) }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun notify(c: Context, e: AgentEvent) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Agent tasks", NotificationManager.IMPORTANCE_HIGH))
        val tap = c.packageManager.getLaunchIntentForPackage("com.even.sg") ?: Intent(c, MainActivity::class.java)
        nm.notify(
            e.id.hashCode(),
            Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_glasses)
                .setContentTitle(e.headline())
                .setContentText(e.body())
                .setStyle(Notification.BigTextStyle().bigText(e.body()))
                .setContentIntent(PendingIntent.getActivity(c, e.id.hashCode(), tap, PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build(),
        )
        ack(c, e.id)
    }

    /** Shown: the server won't replay it. A failed ack only means it's shown again after a reconnect. */
    private fun ack(c: Context, id: String) {
        runCatching {
            val conn = open(c, "/v1/events/ack").apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            conn.outputStream.use { it.write(JSONObject().put("ids", JSONArray().put(id)).toString().toByteArray()) }
            conn.responseCode
            conn.disconnect()
        }.onFailure { Log.w(TAG, "ack failed", it) }
    }
}
