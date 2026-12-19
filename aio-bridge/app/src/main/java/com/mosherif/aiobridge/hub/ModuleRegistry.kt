package com.mosherif.aiobridge.hub

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import com.mosherif.aiobridge.sdk.AioModuleService
import com.mosherif.aiobridge.sdk.Rpc
import com.mosherif.aiobridge.sdk.Signing
import org.json.JSONObject

/**
 * Finds module apps (services with the aio/1 action, protected by BIND_MODULE), reads their manifests, and serves the
 * ones the user enabled. Built-in modules are always served.
 */
class ModuleRegistry(
    private val context: Context,
    private val approvals: Approvals,
    private val builtins: List<Module>,
    private val events: EventHub,
    private val attach: (Module) -> Unit,
) {
    /** A module app as the management screen shows it. */
    data class Found(
        val id: String,
        val pkg: String,
        val label: String,
        val title: String, // the manifest's info.title, what users read
        val description: String,
        val version: String,
        val cert: String,
        val state: Approvals.State,
        val problem: String?,
        val methods: List<String>,
    )

    @Volatile private var found: List<Found> = emptyList()
    private val live = HashMap<String, BinderModule>() // package -> module

    init {
        events.onWait = { id -> synchronized(live) { live.values.firstOrNull { it.id == id } }?.wake() }
    }

    fun discovered(): List<Found> = found

    /** What users call a module, even while it's switched off. */
    fun title(id: String): String =
        builtins.firstOrNull { it.id == id }?.manifest?.optJSONObject("info")?.optString("title")?.takeIf { it.isNotBlank() }
            ?: found.firstOrNull { it.id == id }?.title ?: id

    /** What glasses apps can use: built-ins the user left on, plus enabled module apps. */
    fun modules(): List<Module> = builtins.filter { approvals.builtinOn(it.id) } + synchronized(live) { live.values.toList() }

    fun builtinOn(id: String) = approvals.builtinOn(id)

    fun setBuiltinOn(id: String, on: Boolean) = approvals.setBuiltin(id, on)

    fun setEnabled(pkg: String, enabled: Boolean) {
        found.firstOrNull { it.pkg == pkg }?.let { approvals.set(it.pkg, it.cert, enabled) }
        rescan()
    }

    @Synchronized
    fun rescan() {
        val pm = context.packageManager
        val taken = builtins.map { it.id }.toMutableSet()
        val list = mutableListOf<Found>()
        val enabled = mutableMapOf<String, Triple<ComponentName, Found, JSONObject>>()
        @Suppress("DEPRECATION")
        for (ri in pm.queryIntentServices(Intent(AioModuleService.ACTION), PackageManager.GET_META_DATA)) {
            val si = ri.serviceInfo
            val pkg = si.packageName
            try {
                val label = si.applicationInfo.loadLabel(pm).toString()
                val cert = Signing.certSha256(pm, pkg).sorted().joinToString(",")
                val res = si.metaData?.getInt(AioModuleService.META_MANIFEST, 0) ?: 0
                val manifest =
                    if (res == 0) null
                    else runCatching { JSONObject(pm.getResourcesForApplication(si.applicationInfo).openRawResource(res).bufferedReader().readText()) }.getOrNull()
                val problem =
                    when {
                        si.permission != AioModuleService.PERMISSION -> "service is not protected by BIND_MODULE"
                        manifest == null -> "no readable aio_module.json"
                        else -> problem(manifest, taken)
                    }
                val id = manifest?.optString("x-aio-id").orEmpty()
                val methods = manifest?.optJSONArray("methods")?.let { a -> (0 until a.length()).map { "$id." + a.getJSONObject(it).optString("name") } }.orEmpty()
                val info = manifest?.optJSONObject("info")
                val f = Found(id, pkg, label, info?.optString("title")?.takeIf { it.isNotBlank() } ?: label, info?.optString("description").orEmpty(), info?.optString("version").orEmpty(), cert, approvals.state(pkg, cert), problem, methods)
                list += f
                if (problem == null) {
                    taken += id
                    if (f.state == Approvals.State.ENABLED) enabled[pkg] = Triple(ComponentName(pkg, si.name), f, manifest!!)
                }
            } catch (e: Exception) {
                Log.w(TAG, "skipping $pkg", e)
            }
        }
        found = list
        synchronized(live) {
            (live.keys - enabled.keys).forEach { live.remove(it)?.unbind() }
            for ((pkg, entry) in enabled) {
                val (component, f, manifest) = entry
                if (live[pkg]?.let { it.id == f.id && !stale(it.manifest, manifest) } == true) continue // an update rebuilds it
                live.remove(pkg)?.unbind()
                val m = BinderModule(context, component, f.id, manifest) { events.waitingFor(f.id) }
                attach(m)
                live[pkg] = m
            }
        }
    }

    companion object {
        private const val TAG = "AioRegistry"
        private val ID = Regex("^[a-z][a-z0-9_]*$")
        private val RESERVED = setOf("rpc", "hub", "tv")

        /** True when the live module was built from a different manifest (the app was updated). */
        fun stale(live: JSONObject?, now: JSONObject): Boolean = live?.toString() != now.toString()

        /** Why a manifest can't be served (bad id, reserved, taken, wrong protocol), or null when fine. */
        fun problem(manifest: JSONObject, taken: Set<String>): String? {
            val id = manifest.optString("x-aio-id")
            return when {
                manifest.optString("x-aio-protocol") != Rpc.PROTOCOL -> "speaks ${manifest.optString("x-aio-protocol", "?")}, not ${Rpc.PROTOCOL}"
                !ID.matches(id) -> "module id \"$id\" must be lowercase letters, digits or _"
                id in RESERVED -> "module id \"$id\" is reserved"
                id in taken -> "module id \"$id\" is already used by another module"
                manifest.optJSONArray("methods") == null -> "manifest has no methods"
                else -> null
            }
        }
    }
}
