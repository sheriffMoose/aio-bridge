package com.mosherif.aiobridge.hub

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Log
import com.mosherif.aiobridge.sdk.AioError
import com.mosherif.aiobridge.sdk.IAioEventSink
import com.mosherif.aiobridge.sdk.IAioModule
import com.mosherif.aiobridge.sdk.Rpc
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONObject

/**
 * A module app reached over Binder. Binds on first use (a call, or a plugin waiting for its events) and unbinds after
 * [IDLE_MS] without either, so a module only runs while a plugin is using it.
 */
class BinderModule(
    private val context: Context,
    private val component: ComponentName,
    override val id: String,
    override val manifest: JSONObject,
    private val wanted: () -> Boolean, // a plugin is long-polling this module's events
) : Module {
    @Volatile private var remote: IAioModule? = null
    @Volatile private var connected = CountDownLatch(1)
    @Volatile private var lastUse = 0L
    @Volatile private var sink: ((String, JSONObject) -> Unit)? = null
    @Volatile private var died = false

    /** False after the module's process died, until it is bound again (the system restarts it). */
    override val available get() = !died

    private val events =
        object : IAioEventSink.Stub() {
            override fun emit(notificationJson: String) {
                val n = runCatching { JSONObject(notificationJson) }.getOrNull() ?: return
                val event = n.optString("method").takeIf { it.isNotEmpty() } ?: return
                sink?.invoke(event, n.optJSONObject("params") ?: JSONObject())
            }
        }

    private val connection =
        object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                val m = IAioModule.Stub.asInterface(binder)
                runCatching { m.subscribe(events) }
                remote = m
                died = false
                connected.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName) {
                remote = null // the system rebinds when the app restarts; calls meanwhile get MODULE_UNAVAILABLE
                died = true
                connected = CountDownLatch(1)
            }

            override fun onBindingDied(name: ComponentName) = unbind()

            override fun onNullBinding(name: ComponentName) = unbind()
        }

    private var bound = false

    override fun call(method: String, params: JSONObject): Any? {
        lastUse = System.currentTimeMillis()
        val m = ensureBound() ?: throw HubError(Rpc.MODULE_UNAVAILABLE, "$id did not start")
        val req = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params).toString()
        val out =
            try {
                JSONObject(m.call(req))
            } catch (e: Exception) {
                Log.w(TAG, "$id call failed", e)
                throw HubError(Rpc.MODULE_UNAVAILABLE, "$id stopped responding")
            }
        lastUse = System.currentTimeMillis()
        out.optJSONObject("error")?.let { throw AioError(it.optInt("code"), it.optString("message"), it.opt("data")) }
        return out.opt("result").takeIf { it != JSONObject.NULL }
    }

    override fun setEventSink(sink: ((String, JSONObject) -> Unit)?) {
        this.sink = sink
    }

    /** Binds now (e.g. a plugin started waiting for this module's events). */
    fun wake() {
        lastUse = System.currentTimeMillis()
        if (!bound) ensureBound()
    }

    @Synchronized
    private fun ensureBound(): IAioModule? {
        remote?.let { return it }
        if (!bound) {
            connected = CountDownLatch(1)
            bound = context.bindService(Intent().setComponent(component), connection, Context.BIND_AUTO_CREATE)
            if (!bound) return null
            scheduleIdleCheck()
        }
        connected.await(BIND_WAIT_MS, TimeUnit.MILLISECONDS)
        return remote
    }

    @Synchronized
    fun unbind() {
        if (bound) runCatching { context.unbindService(connection) }
        bound = false
        remote = null
        died = false // the next call binds again (after an update or a force-stop)
    }

    private fun scheduleIdleCheck() {
        timer.schedule(
            {
                if (!bound) return@schedule
                if (!wanted() && System.currentTimeMillis() - lastUse > IDLE_MS) unbind() else scheduleIdleCheck()
            },
            IDLE_CHECK_MS,
            TimeUnit.MILLISECONDS,
        )
    }

    private companion object {
        const val TAG = "AioBinderModule"
        const val IDLE_MS = 60_000L
        const val IDLE_CHECK_MS = 15_000L
        const val BIND_WAIT_MS = 3_000L
        val timer = Executors.newSingleThreadScheduledExecutor()
    }
}
