package com.mosherif.aiobridge.tv

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Owns the TV side of the app: the paired TV (host + name, in prefs), the client certificate, the live [RemoteSession],
 * pairing, and Wi-Fi discovery. One instance per process ([get]).
 */
class TvController private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("tv", Context.MODE_PRIVATE)
    private val certs = CertStore(File(context.filesDir, "tv"))
    private val nsd = context.getSystemService(NsdManager::class.java)
    private var pairing: PairingClient? = null

    @Volatile var session: RemoteSession? = null
        private set

    val tvName: String? get() = prefs.getString(NAME, null)

    val tvHost: String? get() = prefs.getString(HOST, null)

    /** The aio/1 `tv` module; a key press reconnects if needed, so a disconnect lasts until the next key press. */
    val module =
        TvRpcModule(
            { session },
            { tvName },
            ::disconnect,
            ::connect,
            object : TvPairing {
                override fun find(ms: Long): List<Pair<String, String>> {
                    val found = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String>>()
                    val listener = discover { name, host -> found += name to host }
                    try {
                        Thread.sleep(ms)
                    } finally {
                        stopDiscovery(listener)
                    }
                    return found.toList()
                }

                override fun start(host: String) = startPairing(host)

                override fun finish(host: String, name: String, code: String) = finishPairing(host, name, code)

                override fun paired() = this@TvController.paired()

                override fun active() = tvHost

                override fun use(host: String) = this@TvController.use(host)

                override fun forget(host: String?) = this@TvController.forget(host)
            },
        )

    /** Connects to the paired TV if there is no session yet (first start, or after [disconnect]). Safe to call repeatedly. */
    @Synchronized
    fun connect() {
        val host = tvHost ?: return
        if (session != null) return // a rejected (NOT_PAIRED) session stays until the user pairs again: no retry storm
        session = RemoteSession(host, certs.loadOrCreate()).also {
            it.onState = module::changed
            it.start()
        }
        module.changed()
    }

    /** Blocking (call off the main thread). The TV then shows a code. */
    fun startPairing(host: String) {
        pairing = PairingClient(certs.loadOrCreate()).also { it.start(host) }
    }

    /** Blocking. On success remembers the TV and connects to it; throws [InvalidCodeException] / [PairingFailed]. */
    fun finishPairing(host: String, name: String, code: String) {
        val p = pairing ?: throw PairingFailed("Pairing not started")
        p.finish(code)
        pairing = null
        synchronized(this) {
            save(paired().filter { it.second != host } + (name to host))
            activate(host, name)
        }
    }

    /** Every paired TV as (name, host). A TV paired before the list existed is read from the old single entry. */
    @Synchronized
    fun paired(): List<Pair<String, String>> {
        val saved = prefs.getString(TVS, null) ?: return listOfNotNull(tvHost?.let { (tvName ?: it) to it })
        val a = JSONArray(saved)
        return (0 until a.length()).map { a.getJSONObject(it).let { o -> o.getString("name") to o.getString("host") } }
    }

    /** Switches keys to a paired TV, without a code; false when [host] isn't paired. */
    @Synchronized
    fun use(host: String): Boolean {
        val (name, _) = paired().firstOrNull { it.second == host } ?: return false
        if (host != tvHost) activate(host, name) else connect()
        return true
    }

    private fun save(tvs: List<Pair<String, String>>) =
        prefs.edit().putString(TVS, JSONArray(tvs.map { (n, h) -> JSONObject().put("name", n).put("host", h) }).toString()).apply()

    private fun activate(host: String, name: String) {
        prefs.edit().putString(HOST, host).putString(NAME, name).apply()
        session?.stop()
        session = null
        connect()
    }

    @Synchronized
    fun disconnect() {
        session?.stop()
        session = null
        module.changed()
    }

    /** Forgets [host] (the active TV when null). The shared certificate goes only with the last TV. */
    @Synchronized
    fun forget(host: String? = null) {
        val h = host ?: tvHost ?: return
        val left = paired().filter { it.second != h }
        save(left)
        if (h == tvHost) {
            session?.stop()
            session = null
            prefs.edit().remove(HOST).remove(NAME).apply()
        }
        if (left.isEmpty()) {
            certs.clear()
            prefs.edit().clear().apply()
        }
        module.changed()
    }

    /** Finds Google TVs on the Wi-Fi; [found] gets (name, host) for each one, on a background thread. */
    fun discover(found: (String, String) -> Unit): NsdManager.DiscoveryListener {
        val listener =
            object : NsdManager.DiscoveryListener {
                override fun onServiceFound(info: NsdServiceInfo) = resolve(info, found)

                override fun onDiscoveryStarted(type: String) = Unit

                override fun onDiscoveryStopped(type: String) = Unit

                override fun onServiceLost(info: NsdServiceInfo) = Unit

                override fun onStartDiscoveryFailed(type: String, code: Int) = Log.w(TAG, "discovery failed $code").let {}

                override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
            }
        nsd.discoverServices(SERVICE, NsdManager.PROTOCOL_DNS_SD, listener)
        return listener
    }

    fun stopDiscovery(listener: NsdManager.DiscoveryListener) {
        runCatching { nsd.stopServiceDiscovery(listener) }
    }

    @Suppress("DEPRECATION") // resolveService is deprecated on 34+, but its replacement doesn't exist below 34.
    private fun resolve(info: NsdServiceInfo, found: (String, String) -> Unit) {
        nsd.resolveService(
            info,
            object : NsdManager.ResolveListener {
                override fun onServiceResolved(r: NsdServiceInfo) {
                    val host =
                        if (Build.VERSION.SDK_INT >= 34) r.hostAddresses.firstOrNull()?.hostAddress else r.host?.hostAddress
                    if (host != null) found(r.serviceName, host)
                }

                override fun onResolveFailed(i: NsdServiceInfo, code: Int) = Unit
            },
        )
    }

    companion object {
        private const val TAG = "AioBridgeTv"
        private const val SERVICE = "_androidtvremote2._tcp"
        private const val HOST = "host"
        private const val NAME = "name"
        private const val TVS = "tvs" // JSON [{name, host}], every paired TV; HOST/NAME stay the active one

        @Volatile private var instance: TvController? = null

        fun get(context: Context): TvController =
            instance ?: synchronized(this) { instance ?: TvController(context.applicationContext).also { instance = it } }
    }
}
