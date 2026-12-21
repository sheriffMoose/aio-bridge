package com.mosherif.aiobridge.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.mosherif.aiobridge.BuildConfig
import com.mosherif.aiobridge.MainActivity
import android.content.IntentFilter
import com.mosherif.aiobridge.battery.BatteryStatusModule
import com.mosherif.aiobridge.hub.Approvals
import com.mosherif.aiobridge.hub.Hub
import com.mosherif.aiobridge.hub.ModuleRegistry
import com.mosherif.aiobridge.hub.Pairing
import com.mosherif.aiobridge.hub.PrefsKeyValue
import com.mosherif.aiobridge.pc.PcModule
import com.mosherif.aiobridge.tv.TvController

/** The process-wide hub: built-in modules plus approved module apps, behind `POST /rpc`. */
object Bridge {
    @Volatile private var hub: Hub? = null
    @Volatile private var registry: ModuleRegistry? = null
    @Volatile var pc: PcModule? = null
        private set

    @Volatile private var relays: List<com.mosherif.aiobridge.battery.WidgetRelay>? = null

    fun hub(context: Context): Hub = hub ?: init(context).let { hub!! }

    fun registry(context: Context): ModuleRegistry = registry ?: init(context).let { registry!! }

    fun relays(context: Context): List<com.mosherif.aiobridge.battery.WidgetRelay> = relays ?: init(context).let { relays!! }

    @Synchronized
    private fun init(context: Context) {
        if (hub != null) return
        val app = context.applicationContext
        val kv = PrefsKeyValue(app.getSharedPreferences("hub", Context.MODE_PRIVATE))
        val battery = BatteryStatusModule(app)
        val pcModule = PcModule.create(app).also { pc = it }
        val builtins = listOf(TvController.get(app).module, battery, pcModule)
        var reg: ModuleRegistry? = null
        val h = Hub(BuildConfig.VERSION_NAME, { reg?.modules() ?: builtins }, kv) { PairingPrompt.show(app, it) }
        builtins.forEach(h::attach)
        h.front.widgets["battery"] = { battery.widget() }
        relays = listOf(
            com.mosherif.aiobridge.battery.WidgetRelay({ h.tokens.hashes("battery") }, battery::widget),
            com.mosherif.aiobridge.battery.WidgetRelay({ h.tokens.hashes("pc") }, { pcModule.widget() }, com.mosherif.aiobridge.battery.WidgetRelay.PC_URL_BASE),
        )
        reg = ModuleRegistry(app, Approvals(kv), builtins, h.events, h::attach)
        registry = reg
        hub = h
        reg.rescan()
        // Module apps installed, updated or removed: look again.
        app.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) = reg.rescan()
            },
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            },
        )
    }
}

/** Keeps the localhost server alive while the phone is on (foreground service, started from the app or at boot). */
class BridgeService : Service() {
    private var server: BridgeServer? = null
    private var secure: BridgeServer? = null
    private var relayTimer: java.util.concurrent.ScheduledExecutorService? = null
    private var offers: com.mosherif.aiobridge.pair.OfferServer? = null

    /** The same front door over HTTPS on 8771, with a self-signed certificate for 127.0.0.1: Even Hub widgets need HTTPS. */
    private fun secureServer(hub: com.mosherif.aiobridge.hub.Hub): BridgeServer {
        val keys = com.mosherif.aiobridge.tv.CertStore(filesDir, "server.p12", "localhost", ip = "127.0.0.1").loadOrCreate()
        val kmf = javax.net.ssl.KeyManagerFactory.getInstance(javax.net.ssl.KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(keys, com.mosherif.aiobridge.tv.CertStore.PASSWORD)
        return BridgeServer(hub.front, port = 8771).apply {
            makeSecure(fi.iki.elonen.NanoHTTPD.makeSSLSocketFactory(keys, kmf.keyManagers), null)
            start(SOCKET_TIMEOUT_MS, false)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, notification(), foregroundType())
        val hub = Bridge.hub(this)
        if (Bridge.registry(this).builtinOn("tv")) TvController.get(this).connect() // switched off: stay disconnected
        com.mosherif.aiobridge.agent.AgentListener.ensure(this) // even-agent task notifications, when set up
        if (relayTimer == null) {
            val (battery, pc) = Bridge.relays(this)
            // One thread each: PC Stats' push waits ~5 s for aio-server, which mustn't delay Battery's.
            relayTimer = java.util.concurrent.Executors.newScheduledThreadPool(2).apply {
                scheduleWithFixedDelay({ runCatching(battery::push) }, 5, 60, java.util.concurrent.TimeUnit.SECONDS) // the widget refreshes each minute
                // PC Stats: the plugin's widget refresh, read again after every push; runCatching so the loop never dies.
                fun pcLoop(delay: Long) {
                    runCatching {
                        schedule({
                            runCatching(pc::push)
                            pcLoop(runCatching { Bridge.pc?.widgetRefresh() }.getOrNull() ?: 60)
                        }, delay, java.util.concurrent.TimeUnit.SECONDS)
                    } // rejected after shutdownNow: stop
                }
                pcLoop(5)
            }
        }
        if (offers == null) offers = com.mosherif.aiobridge.pair.OfferServer(this, ::applyOffer).also { it.start() }
        if (secure == null) secure = runCatching { secureServer(hub) }.onFailure { Log.e(TAG, "No HTTPS on 8771", it) }.getOrNull()
        if (server == null) {
            val s = BridgeServer(hub.front)
            try {
                s.start(SOCKET_TIMEOUT_MS, false)
                server = s
            } catch (e: Exception) {
                Log.e(TAG, "Could not start server on 127.0.0.1:8770", e) // retried on the next start command
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        offers?.stop()
        offers = null
        relayTimer?.shutdownNow()
        relayTimer = null
        server?.stop()
        server = null
        secure?.stop()
        secure = null
    }

    /** A PC app's offer: save it like the panel's Save does, switch the panel on, and remember who it came from. */
    private fun applyOffer(o: com.mosherif.aiobridge.pair.Offer) {
        val prefs = getSharedPreferences(o.app, Context.MODE_PRIVATE)
        if (o.app == "pc") {
            PcModule.save(this, o.url, o.token)
            Bridge.registry(this).setBuiltinOn("pc", true)
        } else {
            com.mosherif.aiobridge.agent.AgentListener.save(this, o.url, o.token)
            com.mosherif.aiobridge.agent.AgentListener.setOn(this, true)
        }
        prefs.edit().putString("paired_host", o.host.ifEmpty { "your PC" }).apply()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun foregroundType() =
        if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel("bridge") // was LOW (status bar icon); a channel's importance can't be lowered in place
        // MIN: no status bar icon, folded into the silent section. Android requires the notification itself.
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Running in the background", NotificationManager.IMPORTANCE_MIN))
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("Glasses Connected!")
            .setContentText("Tap to choose what your glasses apps can use")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "AioBridge"
        private const val CHANNEL = "bridge_quiet"
        private const val NOTIFICATION_ID = 1
        private const val SOCKET_TIMEOUT_MS = 30_000 // above hub.events' 25 s long-poll

        fun start(context: Context) = context.startForegroundService(Intent(context, BridgeService::class.java))
    }
}

/** "Allow TV Remote to use: TV?" as a heads-up notification with Allow and Deny. */
object PairingPrompt {
    private const val CHANNEL = "pairing"

    fun show(context: Context, r: Pairing.Request) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Glasses app requests", NotificationManager.IMPORTANCE_HIGH))
        val n = r.id.hashCode()
        fun action(allow: Boolean) =
            PendingIntent.getBroadcast(
                context,
                n * 2 + if (allow) 1 else 0,
                Intent(context, PairingReceiver::class.java).putExtra("id", r.id).putExtra("allow", allow).putExtra("n", n),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val from = r.origin?.substringAfter("://") ?: "an app that didn't say where it's from"
        val what = Bridge.registry(context).let { h -> r.modules.sorted().map { h.title(it) } }.let { n ->
            if (n.size <= 1) n.joinToString() else n.dropLast(1).joinToString(", ") + " and " + n.last()
        }
        nm.notify(
            n,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Allow ${r.name} to use $what?")
                .setContentText("Asked from $from. Only allow apps you just opened on your glasses.")
                .setStyle(Notification.BigTextStyle().bigText("Only allow apps you just opened on your glasses. Asked from $from."))
                .setContentIntent(PendingIntent.getActivity(context, n, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
                .setTimeoutAfter(Pairing.WAIT_MS)
                .setAutoCancel(true)
                .addAction(Notification.Action.Builder(null, "Don't allow", action(false)).build())
                .addAction(Notification.Action.Builder(null, "Allow", action(true)).build())
                .build(),
        )
    }

    fun dismiss(context: Context, n: Int) = context.getSystemService(NotificationManager::class.java).cancel(n)
}

/** The notification's Allow/Deny buttons (not exported: only our own PendingIntents reach it). */
class PairingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        val pairing = Bridge.hub(context).pairing
        if (intent.getBooleanExtra("allow", false)) pairing.approve(id) else pairing.deny(id)
        PairingPrompt.dismiss(context, intent.getIntExtra("n", 0))
    }
}
