package com.mosherif.aiobridge

import android.app.Activity
import android.app.AlertDialog
import android.graphics.drawable.GradientDrawable
import android.net.nsd.NsdManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.mosherif.aiobridge.core.Bridge
import com.mosherif.aiobridge.core.BridgeService
import com.mosherif.aiobridge.hub.Approvals
import com.mosherif.aiobridge.hub.Grant
import com.mosherif.aiobridge.hub.ModuleRegistry
import com.mosherif.aiobridge.tv.InvalidCodeException
import com.mosherif.aiobridge.tv.TvController
import com.mosherif.aiobridge.tv.TvState
import kotlin.concurrent.thread

/** One settings-style screen: what's ready, the TV, phone features (modules), and the glasses apps allowed to use them. */
class MainActivity : Activity() {
    private val tv by lazy { TvController.get(this) }
    private val hub by lazy { Bridge.hub(this) }
    private val registry by lazy { Bridge.registry(this) }
    private val main = Handler(Looper.getMainLooper())
    private lateinit var ui: Ui

    private lateinit var statusBar: View
    private lateinit var statusTitle: TextView
    private lateinit var statusDetail: TextView
    private val tvRows by lazy { LinearLayout(this) }
    private val finderRows by lazy { LinearLayout(this) }
    private val featureRows by lazy { LinearLayout(this) }
    private val appRows by lazy { LinearLayout(this) }
    private lateinit var finder: View
    private lateinit var codeBox: LinearLayout
    private lateinit var codeHint: TextView
    private lateinit var code: EditText
    private lateinit var tvMessage: TextView

    private val found = LinkedHashMap<String, String>() // host to name, as discovery finds them
    private var discovery: NsdManager.DiscoveryListener? = null
    private var pairingHost: Pair<String, String>? = null // host to name
    private var findingOther = false // "Pair a different TV" opened the finder while a TV is paired
    private var typingIp = false
    private var shown = "" // what the screen last showed, so it only rebuilds on change
    private val asked = HashSet<String>() // pairing requests already shown as a dialog

    private val refresh =
        object : Runnable {
            override fun run() {
                render()
                askPending()
                main.postDelayed(this, 1000)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        BridgeService.start(this)
        ui = Ui(this)

        statusBar = View(this).apply { background = GradientDrawable().apply { cornerRadius = ui.dp(2).toFloat() } }
        statusTitle = ui.text(size = 22f, medium = true)
        statusDetail = ui.text(size = 15f, color = ui.muted).apply { setPadding(0, ui.dp(4), 0, 0) }
        val status =
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, ui.dp(20), 0, 0)
                addView(statusBar, LinearLayout.LayoutParams(ui.dp(4), -1).apply { rightMargin = ui.dp(14) })
                addView(
                    LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(statusTitle)
                        addView(statusDetail)
                    },
                    LinearLayout.LayoutParams(0, -2, 1f),
                )
            }

        code = field("Code", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).apply {
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, _, _ -> finishPairing().let { true } }
        }
        codeHint = ui.text(size = 15f)
        codeBox =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16))
                background = GradientDrawable().apply {
                    setColor(ui.surface)
                    cornerRadius = ui.dp(14).toFloat()
                }
                visibility = View.GONE
                addView(codeHint)
                addView(code)
                addView(ui.primary("Pair") { finishPairing() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(12) })
            }
        tvMessage = ui.text(size = 14f, color = ui.bad).apply {
            setPadding(ui.dp(4), ui.dp(10), ui.dp(4), 0)
            visibility = View.GONE
        }
        finder = ui.section("TVs on this Wi-Fi", finderRows)

        val page =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(ui.dp(20), ui.dp(32), ui.dp(20), ui.dp(40))
                addView(ui.text("AIO Bridge", 30f, medium = true))
                addView(status)
                addView(ui.section("TV", tvRows))
                addView(codeBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(12) })
                addView(tvMessage)
                addView(finder)
                addView(ui.section("Phone features", featureRows))
                addView(ui.section("Glasses apps", appRows))
                addView(
                    ui.text("Glasses apps reach AIO Bridge only on this phone, and only after you allow them. Nothing is sent to the internet.", 13f, ui.muted)
                        .apply { setPadding(ui.dp(4), ui.dp(28), ui.dp(4), 0) },
                )
            }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(ui.bg)
            addView(page)
        })
    }

    override fun onResume() {
        super.onResume()
        shown = ""
        registry.rescan()
        main.post(refresh)
        discovery = tv.discover { name, host ->
            main.post {
                found[host] = name
                shown = ""
            }
        }
    }

    override fun onPause() {
        super.onPause()
        main.removeCallbacks(refresh)
        discovery?.let { tv.stopDiscovery(it) }
        discovery = null
        found.clear()
    }

    private fun field(hint: String, type: Int) =
        EditText(this).apply {
            this.hint = hint
            inputType = type
            textSize = 18f
            setTextColor(ui.ink)
            setHintTextColor(ui.muted)
        }

    /** A row whose title is an action (accent colour), e.g. "Pair a different TV". */
    private fun linkRow(title: String, onClick: () -> Unit) =
        ui.row(title, null, onClick = onClick).apply { ((getChildAt(0) as LinearLayout).getChildAt(0) as TextView).setTextColor(ui.accent) }

    private fun render() {
        val state = tv.session?.state
        val features = registry.discovered()
        val grants = hub.tokens.list()
        val key =
            listOf(state, tv.tvName, findingOther, typingIp, found, pairingHost,
                features.joinToString { "${it.pkg}${it.state}${it.problem}" }, grants.joinToString { it.id }).toString()
        if (key == shown) return
        shown = key
        renderStatus(state, grants.isNotEmpty())
        renderTv(state)
        renderFeatures(features)
        renderApps(grants)
    }

    private fun renderStatus(state: TvState?, anyApps: Boolean) {
        val name = tv.tvName
        val (title, detail, color) =
            when {
                name == null -> Triple("Pair your TV to get started", "Pick your TV below. It will show a code to type here.", ui.caution)
                state == TvState.NOT_PAIRED -> Triple("Pair $name again", "The TV no longer recognises this phone. Forget it, then pair it again.", ui.bad)
                state == TvState.UNREACHABLE -> Triple("$name is offline", "Turn the TV on, or check it's on the same Wi-Fi. AIO Bridge keeps trying.", ui.caution)
                !anyApps -> Triple("Ready for your glasses", "Open TV Remote on your glasses. You'll be asked here to allow it.", ui.good)
                else -> Triple("Ready for your glasses", "Your glasses can control $name.", ui.good)
            }
        statusTitle.text = title
        statusDetail.text = detail
        (statusBar.background as GradientDrawable).setColor(color)
    }

    private fun renderTv(state: TvState?) {
        val name = tv.tvName
        val rows = mutableListOf<View>()
        if (name == null) {
            rows += ui.row("No TV paired yet", "Your TV and this phone need to be on the same Wi-Fi.")
        } else {
            val (label, color) =
                when (state) {
                    TvState.CONNECTED -> "Connected" to ui.good
                    TvState.CONNECTING -> "Connecting…" to ui.muted
                    TvState.UNREACHABLE -> "Offline, trying again" to ui.caution
                    TvState.NOT_PAIRED -> "Needs pairing again" to ui.bad
                    null -> "Not connected. The next button press reconnects." to ui.muted
                }
            rows += ui.row(name, label, ui.action("Forget", destructive = true) { confirmForget(name) }, detailColor = color)
            if (!findingOther) rows += linkRow("Pair a different TV") {
                findingOther = true
                shown = ""
            }
        }
        with(ui) { tvRows.rows(rows) }

        finder.visibility = if (name == null || findingOther) View.VISIBLE else View.GONE
        val list = mutableListOf<View>()
        for ((host, tvName) in found) list += ui.row(tvName, host, onClick = { startPairing(host, tvName) })
        if (found.isEmpty()) list += ui.row("Looking for TVs…", "Make sure the TV is on. This can take a few seconds.")
        list +=
            if (typingIp) {
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(16))
                    val ip = field("TV's IP address, e.g. 192.168.1.20", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
                    addView(ip)
                    addView(
                        ui.primary("Ask the TV for a code") { ip.text.toString().trim().takeIf { it.isNotEmpty() }?.let { startPairing(it, it) } },
                        LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(8) },
                    )
                }
            } else {
                linkRow("Type an IP address instead") {
                    typingIp = true
                    shown = ""
                }
            }
        with(ui) { finderRows.rows(list) }
    }

    private fun renderFeatures(features: List<ModuleRegistry.Found>) {
        val rows = mutableListOf<View>()
        rows += ui.row("Google TV", "Built into AIO Bridge", ui.text("Always on", 14f, ui.muted))
        for (m in features) {
            rows +=
                if (m.problem != null) {
                    ui.row(m.title, "Can't be used: ${m.problem}.", detailColor = ui.bad)
                } else {
                    val detail = if (m.state == Approvals.State.PENDING) "New from ${m.label}. Turn on to let glasses apps ask for it." else "From ${m.label}"
                    ui.row(m.title, detail, Switch(this).apply {
                        isChecked = m.state == Approvals.State.ENABLED
                        contentDescription = "Let glasses apps use ${m.title}"
                        setOnCheckedChangeListener { _, on ->
                            registry.setEnabled(m.pkg, on)
                            shown = ""
                        }
                    })
                }
        }
        if (features.isEmpty()) rows += ui.row("Add more", "Apps made for AIO Bridge add features here once installed.")
        with(ui) { featureRows.rows(rows) }
    }

    private fun renderApps(grants: List<Grant>) {
        val rows =
            grants.map { g -> ui.row(g.name, "Can use ${names(g.modules)}", ui.action("Remove access", destructive = true) { confirmRevoke(g) }) }
                .ifEmpty { listOf(ui.row("No glasses apps yet", "When an app on your glasses asks to use a feature, you decide here.")) }
        with(ui) { appRows.rows(rows) }
    }

    /** "Google TV", "Google TV and Phone battery", "A, B and C". */
    private fun names(ids: Set<String>): String {
        val n = ids.sorted().map { hub.title(it) }
        return if (n.size <= 1) n.joinToString() else n.dropLast(1).joinToString(", ") + " and " + n.last()
    }

    private fun confirmForget(name: String) =
        AlertDialog.Builder(this)
            .setTitle("Forget $name?")
            .setMessage("Your glasses won't be able to control it until you pair it again with a code on the TV.")
            .setPositiveButton("Forget") { _, _ ->
                tv.forget()
                shown = ""
            }
            .setNegativeButton("Cancel", null)
            .show()

    private fun confirmRevoke(g: Grant) =
        AlertDialog.Builder(this)
            .setTitle("Remove access for ${g.name}?")
            .setMessage("It will ask again the next time you open it on your glasses.")
            .setPositiveButton("Remove") { _, _ ->
                hub.tokens.revoke(g.id)
                shown = ""
            }
            .setNegativeButton("Cancel", null)
            .show()

    /** A pairing request while the app is open also gets a dialog (the notification covers the rest of the time). */
    private fun askPending() {
        for (r in hub.pairing.pending()) {
            if (!asked.add(r.id)) continue
            val from = r.origin?.substringAfter("://") ?: "an app that didn't say where it's from"
            AlertDialog.Builder(this)
                .setTitle("Allow ${r.name} to use ${names(r.modules)}?")
                .setMessage("Only allow apps you just opened on your glasses.\n\nAsked from $from.")
                .setPositiveButton("Allow") { _, _ ->
                    hub.pairing.approve(r.id)
                    shown = ""
                }
                .setNegativeButton("Don't allow") { _, _ -> hub.pairing.deny(r.id) }
                .setCancelable(false)
                .show()
        }
    }

    private fun showError(text: String?) {
        tvMessage.text = text
        tvMessage.visibility = if (text == null) View.GONE else View.VISIBLE
    }

    private fun startPairing(host: String, name: String) {
        showError(null)
        codeHint.text = "Asking $name for a code…"
        code.visibility = View.GONE
        codeBox.visibility = View.VISIBLE
        thread {
            val error = runCatching { tv.startPairing(host) }.exceptionOrNull()
            main.post {
                if (error != null) {
                    codeBox.visibility = View.GONE
                    showError("Couldn't reach $name. Check it's on and on the same Wi-Fi, then try again.")
                } else {
                    pairingHost = host to name
                    codeHint.text = "Type the code shown on $name"
                    code.text.clear()
                    code.visibility = View.VISIBLE
                    code.requestFocus()
                }
            }
        }
    }

    private fun finishPairing() {
        val (host, name) = pairingHost ?: return
        val typed = code.text.toString().trim()
        if (typed.isEmpty()) return
        thread {
            val error = runCatching { tv.finishPairing(host, name, typed) }.exceptionOrNull()
            main.post {
                when (error) {
                    null -> {
                        codeBox.visibility = View.GONE
                        pairingHost = null
                        findingOther = false
                        typingIp = false
                        showError(null)
                        shown = ""
                    }
                    // Keep the code field: the TV still shows the same code, so a typo can be retyped.
                    is InvalidCodeException -> showError("That code doesn't match. Check the TV and type it again.")
                    else -> {
                        codeBox.visibility = View.GONE
                        pairingHost = null
                        showError("Pairing didn't finish. Tap the TV again to get a new code.")
                    }
                }
            }
        }
    }
}
