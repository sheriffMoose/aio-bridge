package com.mosherif.aiobridge

import android.app.Activity
import android.app.AlertDialog
import android.net.nsd.NsdManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.mosherif.aiobridge.Ui.button
import com.mosherif.aiobridge.Ui.card
import com.mosherif.aiobridge.Ui.chip
import com.mosherif.aiobridge.Ui.dp
import com.mosherif.aiobridge.Ui.row
import com.mosherif.aiobridge.Ui.text
import com.mosherif.aiobridge.core.Bridge
import com.mosherif.aiobridge.core.BridgeService
import com.mosherif.aiobridge.hub.Approvals
import com.mosherif.aiobridge.tv.InvalidCodeException
import com.mosherif.aiobridge.tv.TvController
import com.mosherif.aiobridge.tv.TvState
import kotlin.concurrent.thread

/** Three cards: the TV (find, pair, forget), module apps (enable or disable), and glasses apps (revoke). */
class MainActivity : Activity() {
    private val tv by lazy { TvController.get(this) }
    private val hub by lazy { Bridge.hub(this) }
    private val registry by lazy { Bridge.registry(this) }
    private val main = Handler(Looper.getMainLooper())

    private lateinit var tvStatus: LinearLayout
    private lateinit var found: LinearLayout
    private lateinit var ip: EditText
    private lateinit var code: EditText
    private lateinit var submit: View
    private lateinit var message: TextView
    private lateinit var modules: LinearLayout
    private lateinit var apps: LinearLayout
    private var discovery: NsdManager.DiscoveryListener? = null
    private var pairingHost: Pair<String, String>? = null // host to name
    private var shown = "" // what the lists last showed, so they only rebuild on change
    private val asked = HashSet<String>() // pairing requests already shown as a dialog

    private val refresh =
        object : Runnable {
            override fun run() {
                showTv()
                showLists()
                askPending()
                main.postDelayed(this, 1000)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        BridgeService.start(this)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG

        tvStatus = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        found = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ip = field("Or type the TV's IP address", InputType.TYPE_CLASS_TEXT)
        code = field("Code shown on the TV", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS).apply { visibility = View.GONE }
        submit = button("Pair", primary = true) { finishPairing() }.apply { visibility = View.GONE }
        message = text("", 14f, Ui.WARN).apply { setPadding(0, dp(8), 0, 0) }
        modules = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        apps = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val page =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(28), dp(18), dp(28))
                addView(text("AIO Bridge", 28f, bold = true))
                addView(text("The hub between your Even G2 glasses apps and this phone · v${BuildConfig.VERSION_NAME}", 14f, Ui.MUTED))
                addView(card("Google TV") {
                    addView(tvStatus)
                    addView(text("Google TVs on this Wi-Fi", 13f, Ui.MUTED).apply { setPadding(0, dp(14), 0, 0) })
                    addView(found)
                    addView(ip)
                    addView(button("Pair with this IP") { ip.text.toString().trim().takeIf { it.isNotEmpty() }?.let { startPairing(it, it) } })
                    addView(code)
                    addView(submit)
                    addView(message)
                })
                addView(card("Modules") { addView(modules) })
                addView(card("Glasses apps") { addView(apps) })
                addView(text("Glasses apps reach the hub only on this phone (127.0.0.1:8770), and only after you allow them here.", 12f, Ui.MUTED).apply {
                    setPadding(dp(4), dp(16), dp(4), 0)
                })
            }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            addView(page)
        })
    }

    override fun onResume() {
        super.onResume()
        shown = ""
        registry.rescan()
        main.post(refresh)
        discovery = tv.discover { name, host -> main.post { addFound(name, host) } }
    }

    override fun onPause() {
        super.onPause()
        main.removeCallbacks(refresh)
        discovery?.let { tv.stopDiscovery(it) }
        discovery = null
        found.removeAllViews()
    }

    private fun field(hint: String, type: Int) =
        EditText(this).apply {
            this.hint = hint
            inputType = type
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.MUTED)
        }

    private fun addFound(name: String, host: String) {
        if (found.findViewWithTag<View>(host) != null) return
        found.addView(button("$name  ·  $host") { startPairing(host, name) }.apply { tag = host })
    }

    private fun showTv() {
        val (label, color) =
            when (tv.session?.state) {
                null -> if (tv.tvName == null) "Not paired" to Ui.MUTED else "Disconnected" to Ui.MUTED
                TvState.CONNECTED -> "Connected" to Ui.GOOD
                TvState.CONNECTING -> "Connecting…" to Ui.WARN
                TvState.UNREACHABLE -> "Offline, retrying" to Ui.WARN
                TvState.NOT_PAIRED -> "Pair again" to Ui.BAD
            }
        val key = "$label|${tv.tvName}"
        if (tvStatus.tag == key) return
        tvStatus.tag = key
        tvStatus.removeAllViews()
        val forget = tv.tvName?.let { name -> button("Forget") { tv.forget(); message.text = "Forgot $name." } }?.apply {
            layoutParams = LinearLayout.LayoutParams(-2, -2)
        }
        tvStatus.addView(row(tv.tvName ?: "No TV yet", "", forget))
        tvStatus.addView(LinearLayout(this).apply {
            setPadding(0, dp(8), 0, 0)
            addView(chip(label, color))
        })
    }

    private fun showLists() {
        val found = registry.discovered()
        val grants = hub.tokens.list()
        val key = found.joinToString { "${it.pkg}${it.state}${it.problem}${it.version}" } + "|" + grants.joinToString { it.id }
        if (key == shown) return
        shown = key

        modules.removeAllViews()
        modules.addView(row("Google TV", "tv · built in · ${hub.rpcMethods("tv")} methods", chip("On", Ui.GOOD)))
        for (m in found) {
            val end =
                if (m.problem != null) chip("Can't load", Ui.BAD)
                else Switch(this).apply {
                    isChecked = m.state == Approvals.State.ENABLED
                    setOnCheckedChangeListener { _, on -> registry.setEnabled(m.pkg, on); shown = "" }
                }
            val sub = buildString {
                append(if (m.id.isEmpty()) m.pkg else "${m.id} · v${m.version} · ${m.methods.size} methods")
                if (m.problem != null) append("\n${m.problem}")
                else if (m.state == Approvals.State.PENDING) append("\nNew: turn on to let glasses apps use it")
            }
            modules.addView(row(m.label, sub, end))
        }
        if (found.isEmpty()) modules.addView(text("Install a module app and it appears here.", 13f, Ui.MUTED).apply { setPadding(0, dp(10), 0, 0) })

        apps.removeAllViews()
        for (g in grants) {
            apps.addView(row(g.name, "Uses ${g.modules.sorted().joinToString()} · ${g.origin ?: "unknown origin"}", button("Revoke") {
                hub.tokens.revoke(g.id)
                shown = ""
            }.apply { layoutParams = LinearLayout.LayoutParams(-2, -2) }))
        }
        if (grants.isEmpty()) apps.addView(text("None yet. Open a glasses app: it asks you here before it can use anything.", 13f, Ui.MUTED).apply { setPadding(0, dp(10), 0, 0) })
    }

    /** A pairing request while the app is open also gets a dialog (the notification stays for when it isn't). */
    private fun askPending() {
        for (r in hub.pairing.pending()) {
            if (!asked.add(r.id)) continue
            AlertDialog.Builder(this)
                .setTitle("Allow ${r.name}?")
                .setMessage("It wants to use: ${r.modules.sorted().joinToString()}\nFrom: ${r.origin ?: "unknown origin"}")
                .setPositiveButton("Allow") { _, _ -> hub.pairing.approve(r.id); shown = "" }
                .setNegativeButton("Deny") { _, _ -> hub.pairing.deny(r.id) }
                .show()
        }
    }

    private fun startPairing(host: String, name: String) {
        message.text = "Asking $name to show a code…"
        thread {
            val error = runCatching { tv.startPairing(host) }.exceptionOrNull()
            main.post {
                if (error != null) {
                    message.text = "Couldn't reach $host: ${error.message}"
                } else {
                    pairingHost = host to name
                    message.text = "Type the code shown on $name."
                    code.text.clear()
                    code.visibility = View.VISIBLE
                    submit.visibility = View.VISIBLE
                    code.requestFocus()
                }
            }
        }
    }

    private fun finishPairing() {
        val (host, name) = pairingHost ?: return
        val typed = code.text.toString()
        thread {
            val error = runCatching { tv.finishPairing(host, name, typed) }.exceptionOrNull()
            main.post {
                when (error) {
                    null -> {
                        message.text = "Paired with $name."
                        code.visibility = View.GONE
                        submit.visibility = View.GONE
                        pairingHost = null
                    }
                    // Keep the code field: the TV still shows the same code, so a typo can be retyped.
                    is InvalidCodeException -> message.text = "Code doesn't match, try again."
                    else -> {
                        message.text = "Pairing failed: ${error.message}. Tap the TV again to get a new code."
                        code.visibility = View.GONE
                        submit.visibility = View.GONE
                        pairingHost = null
                    }
                }
            }
        }
    }
}
