package com.mosherif.aiobridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.mosherif.aiobridge.core.Bridge

/**
 * Debug builds only, for unattended tests over adb (only the shell holds DUMP):
 * `adb shell am broadcast -n com.mosherif.aiobridge/.DebugApproveReceiver --es pair all` allows every waiting pairing;
 * `--es enable <package>` turns a module app on.
 */
class DebugApproveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val hub = Bridge.hub(context)
        if (intent.getStringExtra("pair") != null) hub.pairing.pending().forEach { hub.pairing.approve(it.id) }
        intent.getStringExtra("enable")?.let { Bridge.registry(context).run { rescan(); setEnabled(it, true) } }
        Log.i("AioDebug", "pending=${hub.pairing.pending().size} modules=${Bridge.registry(context).discovered().map { "${it.pkg}:${it.state}:${it.problem}" }}")
    }
}
