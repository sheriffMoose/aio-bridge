package com.mosherif.aiobridge.pair

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import fi.iki.elonen.NanoHTTPD
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit

/** The first in-tailnet IPv4 of a VPN network. Mobile-data CGNAT also uses 100.64.0.0/10, so non-VPN networks never count. */
fun tailnetAddress(links: List<Pair<Boolean, List<InetAddress>>>): Inet4Address? =
    links.filter { it.first }.flatMap { it.second }.filterIsInstance<Inet4Address>().firstOrNull { Offers.inTailnet(it.hostAddress ?: "") }

/** Receives `POST /v1/offer` from the PC apps on 8772, bound only to this phone's Tailscale address; follows that address as it changes. */
class OfferServer(context: Context, private val handle: (Offer) -> Int) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val links = HashMap<Network, LinkProperties>()
    private val worker = Executors.newSingleThreadScheduledExecutor() // NanoHTTPD start/stop can block, and callbacks arrive on a binder thread
    private var server: Listener? = null

    private val callback =
        object : ConnectivityManager.NetworkCallback() {
            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) = update { links[network] = lp }

            override fun onLost(network: Network) = update { links.remove(network) }
        }

    fun start() {
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_VPN).removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
        cm.registerNetworkCallback(request, callback)
    }

    fun stop() {
        runCatching { cm.unregisterNetworkCallback(callback) }
        post { server?.stop(); server = null }
        worker.shutdown()
    }

    /** A late network callback or retry after stop() is dropped, not a crash. */
    private fun post(task: () -> Unit) {
        try { worker.execute(task) } catch (e: RejectedExecutionException) { /* stopped */ }
    }

    private fun update(change: () -> Unit) = post { change(); rebind(retry = true) }

    private fun rebind(retry: Boolean) {
        if (worker.isShutdown) return
        // Every network here matched the VPN-only request, so each counts as VPN.
        val address = tailnetAddress(links.values.map { true to it.linkAddresses.map { a -> a.address } })
        if (address?.hostAddress == server?.host) return
        server?.stop()
        server = null
        if (address == null) return
        val l = Listener(address.hostAddress!!)
        try {
            l.start(SOCKET_TIMEOUT_MS, false)
            server = l
        } catch (e: Exception) {
            Log.e(TAG, "Could not listen on ${l.host}:$PORT", e)
            // The old listener may still hold the port after a service restart: try once more, no network change needed.
            if (retry) try { worker.schedule({ rebind(retry = false) }, RETRY_MS, TimeUnit.MILLISECONDS) } catch (r: RejectedExecutionException) { /* stopped */ }
        }
    }

    private fun java.io.InputStream.readFully(n: Int): ByteArray {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = read(buf, off, n - off)
            if (r < 0) break
            off += r
        }
        return buf.copyOf(off)
    }

    private inner class Listener(val host: String) : NanoHTTPD(host, PORT) {
        override fun serve(session: IHTTPSession): Response {
            if (session.method != Method.POST || session.uri != "/v1/offer") return reply(404, "not found")
            val length = session.headers["content-length"]?.toIntOrNull() ?: 0
            if (length > MAX_BYTES) return reply(413, "body over 4 KB")
            val body = if (length > 0) String(session.inputStream.readFully(length), Charsets.UTF_8) else ""
            return when (val c = Offers.check(session.remoteIpAddress ?: "", body)) {
                is Check.Ok -> newFixedLengthResponse(if (handle(c.offer) == 202) Response.Status.ACCEPTED else Response.Status.OK, "application/json", """{"ok":true}""")
                is Check.No -> reply(c.status, c.error)
            }
        }

        private fun reply(status: Int, error: String): Response =
            newFixedLengthResponse(
                object : Response.IStatus {
                    override fun getRequestStatus() = status

                    override fun getDescription() = "$status"
                },
                "application/json",
                org.json.JSONObject().put("error", error).toString(),
            )
    }

    companion object {
        private const val TAG = "AioBridge"
        const val PORT = 8772
        private const val MAX_BYTES = 4096
        private const val SOCKET_TIMEOUT_MS = 5_000
        private const val RETRY_MS = 5_000L
    }
}
