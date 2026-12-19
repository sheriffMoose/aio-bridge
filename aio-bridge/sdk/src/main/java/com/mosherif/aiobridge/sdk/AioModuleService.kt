package com.mosherif.aiobridge.sdk

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.RemoteCallbackList
import android.util.Log
import org.json.JSONObject

/**
 * Base class for an aio/1 module. Declare it in your manifest with the `com.mosherif.aiobridge.MODULE` action, the
 * `com.mosherif.aiobridge.permission.BIND_MODULE` permission and the `com.mosherif.aiobridge.module` meta-data, then
 * implement [handle]. Only AIO Bridge (checked by signing certificate) gets answers.
 */
abstract class AioModuleService : Service() {
    /** Runs one method (the part after `<module>.`). Return anything JSON-able; throw [AioError] for errors. */
    abstract fun handle(method: String, params: JSONObject): Any?

    /** Called when the hub starts listening for events; start watching whatever feeds them. */
    open fun onSubscribed() {}

    /** Called when nobody listens any more; stop watching. */
    open fun onUnsubscribed() {}

    /** Sends event `<module>.<event>` to every listening plugin. */
    protected fun emit(event: String, params: JSONObject) {
        val note = Rpc.notification(event, params)
        val n = sinks.beginBroadcast()
        try {
            for (i in 0 until n) runCatching { sinks.getBroadcastItem(i).emit(note) }
        } finally {
            sinks.finishBroadcast()
        }
    }

    private val sinks =
        object : RemoteCallbackList<IAioEventSink>() {
            override fun onCallbackDied(callback: IAioEventSink) {
                if (registeredCallbackCount == 0) onUnsubscribed()
            }
        }

    private val dispatcher = Dispatcher { method, params -> handle(method, params) }

    private val binder =
        object : IAioModule.Stub() {
            override fun call(requestJson: String): String {
                if (!callerIsHub()) return Rpc.error(null, Rpc.NOT_AUTHORISED, "not the AIO Bridge hub")
                return dispatcher.dispatch(requestJson)
            }

            override fun subscribe(sink: IAioEventSink) {
                if (!callerIsHub()) return
                val first = sinks.registeredCallbackCount == 0
                if (sinks.register(sink) && first) onSubscribed()
            }
        }

    private fun callerIsHub(): Boolean {
        val pkgs = packageManager.getPackagesForUid(Binder.getCallingUid()) ?: return false
        return pkgs.any { pkg ->
            (allowDebugHub && pkg == Signing.HUB_PACKAGE) ||
                runCatching { Signing.certSha256(packageManager, pkg).any { it in Signing.HUB_CERTS } }.getOrDefault(false)
        }.also { if (!it) Log.w("AioModule", "refused caller ${pkgs.joinToString()}") }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onUnbind(intent: Intent?): Boolean {
        sinks.kill()
        onUnsubscribed()
        return false
    }

    companion object {
        /** Lets a module under development answer a hub signed with another debug key. Never enable in a release. */
        @JvmStatic var allowDebugHub = false

        const val ACTION = "com.mosherif.aiobridge.MODULE"
        const val PERMISSION = "com.mosherif.aiobridge.permission.BIND_MODULE"
        const val META_MANIFEST = "com.mosherif.aiobridge.module"
    }
}
