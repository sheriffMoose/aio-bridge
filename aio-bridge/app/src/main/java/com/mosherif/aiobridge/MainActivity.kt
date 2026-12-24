package com.mosherif.aiobridge

import com.mosherif.aiobridge.agent.AgentListener
import com.mosherif.aiobridge.pc.PcModule
import com.mosherif.aiobridge.smartthings.StAuth
import com.mosherif.aiobridge.smartthings.StLogin
import com.mosherif.aiobridge.battery.BatteryChecklist
import com.mosherif.aiobridge.battery.EvenBle
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.nsd.NsdManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.mosherif.aiobridge.core.Bridge
import com.mosherif.aiobridge.core.BridgeService
import com.mosherif.aiobridge.hub.Approvals
import com.mosherif.aiobridge.hub.Grant
import com.mosherif.aiobridge.media.MediaListener
import com.mosherif.aiobridge.pair.Check
import com.mosherif.aiobridge.pair.Offer
import com.mosherif.aiobridge.pair.Pairing
import com.mosherif.aiobridge.pair.Qr
import com.mosherif.aiobridge.tv.InvalidCodeException
import com.mosherif.aiobridge.tv.TvController
import com.mosherif.aiobridge.tv.TvState
import kotlin.concurrent.thread

/**
 * An accordion in the phone's own style: one panel per module (name and an on/off switch in the header; Google TV's
 * panel holds the pairing), then Access, where allowed glasses apps can be removed. One panel open at a time.
 */
class MainActivity : Activity() {
    private val tv by lazy { TvController.get(this) }
    private val hub by lazy { Bridge.hub(this) }
    private val registry by lazy { Bridge.registry(this) }
    private val pairing by lazy { Bridge.pairing(this) }
    private val main = Handler(Looper.getMainLooper())
    private val manual = HashSet<String>() // panels showing the typed url/token boxes

    private lateinit var panels: LinearLayout
    private var open: String? = null // the expanded panel's key
    private var justOpened: String? = null // the panel to slide open on the next build
    private val found = LinkedHashMap<String, String>() // TVs on the Wi-Fi: host to name
    private var discovery: NsdManager.DiscoveryListener? = null
    private var pairingHost: Pair<String, String>? = null // host to name, while a code is expected
    private var asking: String? = null // "Asking <TV> for a code…"
    private var tvError: String? = null
    private var shown = "" // what the screen last showed, so it only rebuilds on change
    private val asked = HashSet<String>() // pairing requests already shown as a dialog
    private val code by lazy { codeField() }

    private val refresh =
        object : Runnable {
            override fun run() {
                render()
                devices()
                askPending()
                main.postDelayed(this, 1000)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS", "android.permission.BLUETOOTH_CONNECT"), 1)
        BridgeService.start(this)
        if (tv.tvName == null) open = "tv"

        panels = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        // The title stays put above the scrolling content; the root keeps clear of the status and navigation bars.
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                // Edge-to-edge ignores adjustResize: pad for the keyboard too, so the ScrollView shrinks and scrolls the field into view.
                val ime = insets.getInsets(android.view.WindowInsets.Type.ime())
                v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
                insets
            }
            addView(text("AIO Bridge", android.R.style.TextAppearance_DeviceDefault_Large, 24f).apply {
                setPadding(dp(24), dp(16), dp(24), dp(8))
            })
            addView(ScrollView(context).apply {
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(16), 0, dp(16), dp(32))
                    addView(secondary("Glasses apps can use the features you turn on here.").apply {
                        setPadding(dp(8), 0, dp(8), dp(16))
                    })
                    addView(header, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(24), dp(8), dp(24), 0) })
                    addView(LinearLayout(context).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(8), 0, dp(24))
                        addView(glassesCell.root, LinearLayout.LayoutParams(0, -2, 1f))
                        addView(ringCell.root, LinearLayout.LayoutParams(0, -2, 1f))
                    })
                    addView(panels)
                })
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        })
    }

    override fun onResume() {
        super.onResume()
        shown = ""
        checkPc()
        checkSmartThings()
        registry.rescan()
        main.post(refresh)
        discovery = tv.discover { name, host -> main.post { found[host] = name } }
        pairing.found.onChange = { main.post { shown = "" } }
    }

    /** PC Stats' status only changes when a glasses app asks for stats; ask once here so a paired PC shows Connected. */
    private fun checkPc() {
        if (pairing.saved("pc") == null || !registry.builtinOn("pc")) return
        Thread { runCatching { Bridge.pc?.call("metrics", org.json.JSONObject()) }; main.post { shown = "" } }.start()
    }

    /** Same for SmartThings: ask once so a signed-in phone shows Signed in, or Can't reach. */
    private fun checkSmartThings() {
        if (!StAuth.get(this).signedIn() || !registry.builtinOn("smartthings")) return
        Thread { runCatching { Bridge.smartthings?.call("devices", org.json.JSONObject()) }; main.post { shown = "" } }.start()
    }

    override fun onPause() {
        super.onPause()
        main.removeCallbacks(refresh)
        discovery?.let { tv.stopDiscovery(it) }
        discovery = null
        found.clear()
        pairing.found.onChange = null
    }

    // --- building blocks -------------------------------------------------------------------------------------------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun attr(id: Int) = TypedValue().also { theme.resolveAttribute(id, it, true) }.data

    /** Type scale: titles 16 medium, row titles 16, body and details 14, badges and headings 12. */
    private fun text(t: CharSequence, style: Int = android.R.style.TextAppearance_DeviceDefault_Medium, sp: Float = 16f, medium: Boolean = false) =
        TextView(this).apply {
            text = t
            setTextAppearance(style)
            textSize = sp
            if (medium) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

    private fun secondary(t: CharSequence, sp: Float = 14f) =
        text(t, android.R.style.TextAppearance_DeviceDefault_Small, sp).apply { setTextColor(attr(android.R.attr.textColorSecondary)) }

    private fun heading(t: String) =
        secondary(t.uppercase(), 12f).apply {
            letterSpacing = 0.08f
            setPadding(dp(8), dp(16), dp(8), dp(4))
        }

    private fun spinner() = ProgressBar(this, null, android.R.attr.progressBarStyleSmall).apply { isIndeterminate = true }

    private fun slide(v: View, from: Int, to: Int, end: () -> Unit) =
        ValueAnimator.ofInt(from, to).apply {
            duration = 150
            addUpdateListener {
                v.layoutParams.height = it.animatedValue as Int
                v.requestLayout()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: Animator) = end()
            })
        }.start()

    /** A tonal pill in the phone's accent, so buttons stand out from the panel. */
    private fun button(label: String, onClick: () -> Unit) =
        Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            val accent = attr(android.R.attr.colorAccent)
            text = label
            isAllCaps = false
            setTextColor(accent)
            minWidth = 0
            minHeight = dp(34)
            minimumHeight = dp(34)
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(-2, -2)
            val pill = GradientDrawable().apply {
                setColor(accent and 0x00FFFFFF or 0x33000000)
                cornerRadius = dp(8).toFloat()
            }
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(accent and 0x00FFFFFF or 0x4D000000), pill, null)
            setOnClickListener { onClick() }
        }

    /** The status as a coloured dot (green, grey or amber) and its text, then the device in an outlined pill. */
    private fun badges(status: String, device: String?) =
        LinearLayout(this).apply {
            val grey = attr(android.R.attr.textColorSecondary)
            gravity = Gravity.CENTER_VERTICAL
            val dot =
                when (status) {
                    "Connected", "On", "Signed in", "Ready" -> 0xFF43A047.toInt()
                    "Off", "Not connected", "Not signed in" -> grey
                    else -> 0xFFF9A825.toInt()
                }
            addView(View(context).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(dot) } }, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(6) })
            addView(secondary(status, 12f).apply { setPadding(0, 0, dp(10), 0) })
            device?.let {
                addView(text(it, android.R.style.TextAppearance_DeviceDefault_Small, 12f).apply {
                    setPadding(dp(8), dp(2), dp(8), dp(2))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(999).toFloat()
                        setStroke(dp(1), grey and 0x00FFFFFF or 0x66000000)
                    }
                })
            }
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) }
        }

    /** A panel: a header (icon, title, status and device badges, optional info tooltip and switch, chevron) that opens [body] below it. */
    private fun panel(key: String, icon: Int, title: String, status: String, switch: Switch?, device: String? = null, info: String? = null, expandable: Boolean = true, body: () -> List<View>) =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(attr(android.R.attr.colorBackgroundFloating))
                cornerRadius = dp(20).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
            val card = this
            val expanded = expandable && open == key // nothing to show: no chevron, no tap
            val header =
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(72)
                    setPadding(dp(20), dp(12), dp(12), dp(12))
                    isClickable = expandable
                    if (expandable) background = getDrawable(TypedValue().also { theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true) }.resourceId)
                    contentDescription = if (expandable) "$title, ${if (expanded) "collapse" else "expand"}" else title
                    if (expandable) setOnClickListener {
                        val body = card.getChildAt(1)
                        val flip = {
                            open = if (expanded) null else key
                            justOpened = open
                            shown = ""
                            render()
                        }
                        if (expanded && body != null) slide(body, body.height, 0, flip) else flip()
                    }
                    addView(ImageView(context).apply {
                        setImageResource(icon)
                        imageTintList = android.content.res.ColorStateList.valueOf(attr(android.R.attr.colorAccent))
                    }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(16) })
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(text(title, medium = true))
                        addView(badges(status, device))
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    if (info != null) addView(ImageView(context).apply {
                        setImageResource(R.drawable.ic_info)
                        contentDescription = "About $title"
                        tooltipText = info
                        setOnClickListener { performLongClick() }
                    }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) })
                    if (switch != null) addView(switch)
                    addView(ImageView(context).apply {
                        setImageResource(R.drawable.ic_chevron)
                        rotation = if (expanded) 0f else -90f
                        visibility = if (expandable) View.VISIBLE else View.INVISIBLE
                    }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(8) })
                }
            addView(header)
            if (expanded) addView(LinearLayout(context).apply {
                val box = this
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), 0, dp(20), dp(16))
                body().forEach { addView(it) }
                // Slide open when just tapped: let it lay out, cancel that frame, then grow the height from 0.
                if (justOpened == key) {
                    justOpened = null
                    viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
                        override fun onPreDraw(): Boolean {
                            viewTreeObserver.removeOnPreDrawListener(this)
                            layoutParams.height = 0
                            slide(box, 0, height) { layoutParams.height = -2; requestLayout() }
                            return false
                        }
                    })
                }
            })
        }

    /** The thin rounded outline used around lists and text fields. */
    private fun outline() =
        GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), attr(android.R.attr.textColorSecondary) and 0x00FFFFFF or 0x40000000)
        }

    /** Rows inside a thin rounded outline, with dividers between them. */
    private fun listBox(rows: List<View>) =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = outline()
            rows.forEachIndexed { i, row ->
                if (i > 0) addView(View(context).apply { setBackgroundColor(attr(android.R.attr.textColorSecondary) and 0x00FFFFFF or 0x30000000) }, LinearLayout.LayoutParams(-1, 1).apply { leftMargin = dp(16) })
                addView(row)
            }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        }

    /** A list row: name, a detail line, and an action at the end. */
    private fun listRow(title: String, detail: String?, end: View?, lead: View? = null, leadDp: Int = 16) =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(60)
            setPadding(dp(16), dp(8), dp(12), dp(8))
            if (lead != null) addView(lead, LinearLayout.LayoutParams(dp(leadDp), dp(leadDp)).apply { marginEnd = dp(12) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title))
                if (detail != null) addView(secondary(detail))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (end != null) addView(end)
        }

    /** A panel line: text on the left, its button on the far right (Ring, Media, SmartThings). */
    private fun endRow(text: String, end: View) =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(secondary(text), LinearLayout.LayoutParams(0, -2, 1f))
            addView(end)
        }

    private fun toggle(on: Boolean, label: String, onChange: (Boolean) -> Unit) =
        Switch(this).apply {
            // Samsung's DeviceDefault switch draws dark-on-dark here; paint it from the phone's accent instead.
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            val accent = attr(android.R.attr.colorAccent)
            thumbTintList = android.content.res.ColorStateList(states, intArrayOf(accent, 0xFFF1F1F1.toInt()))
            trackTintList = android.content.res.ColorStateList(states, intArrayOf(accent and 0x00FFFFFF or 0x80000000.toInt(), 0x60888888))
            isChecked = on
            contentDescription = label
            setOnCheckedChangeListener { _, checked ->
                onChange(checked)
                shown = ""
            }
        }

    // --- glasses and ring ------------------------------------------------------------------------------------------

    /** A gauge with a name and a state line under it. */
    private inner class Cell(name: String, picture: Int) {
        val ring = BatteryRing(this@MainActivity).apply { this.picture = getDrawable(picture) }
        val state = secondary("")
        val name = text(name)
        val root =
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(ring, LinearLayout.LayoutParams(dp(96), dp(96)))
                addView(this@Cell.name.apply {
                    setPadding(0, dp(4), 0, 0)
                    gravity = Gravity.CENTER_HORIZONTAL
                })
                addView(state.apply { gravity = Gravity.CENTER_HORIZONTAL })
            }
    }

    private val glassesCell by lazy { Cell("Glasses", picture()) }

    /** Store frames and colours; Android and the Even SDK don't say which pair this is, so the user picks it once. */
    private val frames =
        listOf(
            Triple("g2_b_grey1", R.drawable.g2_b_grey1, "G2 B, Grey"), Triple("g2_b_brown1", R.drawable.g2_b_brown1, "G2 B, Brown"), Triple("g2_b_brown2", R.drawable.g2_b_brown2, "G2 B, Tortoise"), Triple("g2_b_green1", R.drawable.g2_b_green1, "G2 B, Green"),
            Triple("g2_a_grey1", R.drawable.g2_a_grey1, "G2 A, Grey"), Triple("g2_a_brown1", R.drawable.g2_a_brown1, "G2 A, Brown"), Triple("g2_a_brown2", R.drawable.g2_a_brown2, "G2 A, Tortoise"), Triple("g2_a_green1", R.drawable.g2_a_green1, "G2 A, Green"),
        )
    private val prefs by lazy { getSharedPreferences("look", MODE_PRIVATE) }

    private fun frame() = prefs.getString("frame", null)?.takeIf { f -> frames.any { it.first == f } } ?: "g2_b_grey1"

    private fun picture() = frames.first { it.first == frame() }.second

    private val header by lazy {
        ImageView(this).apply {
            adjustViewBounds = true
            setOnClickListener { pickFrame() }
            showFrame()
        }
    }

    private fun ImageView.showFrame() {
        setImageResource(picture())
        contentDescription = "Your glasses: Even ${frames.first { it.first == frame() }.third}. Tap to change"
    }

    private fun pickFrame() {
        val current = frames.indexOfFirst { it.first == frame() }
        AlertDialog.Builder(this)
            .setTitle("Which glasses do you have?")
            .setSingleChoiceItems(frames.map { it.third }.toTypedArray(), current) { d, i ->
                prefs.edit().putString("frame", frames[i].first).apply()
                header.showFrame()
                glassesCell.ring.picture = getDrawable(picture())
                d.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
    private val ringCell by lazy { Cell("Ring", R.drawable.device_ring) }

    /** Connection from Android's Bluetooth list; battery asked for over Bluetooth (EvenBle, cached, never waits). */
    private fun devices() {
        val bonded =
            runCatching { getSystemService(android.bluetooth.BluetoothManager::class.java).adapter.bondedDevices }.getOrNull()
        // isConnected is hidden API but stable since Android 5; it sees links the Even app opened.
        fun connected(prefix: String): Boolean? =
            bonded?.filter { it.name?.startsWith(prefix, ignoreCase = true) == true }
                ?.any { d -> runCatching { d.javaClass.getMethod("isConnected").invoke(d) as Boolean }.getOrDefault(false) }
        val levels = EvenBle.forDevice(this).cached()
        for ((cell, prefix, level) in listOf(Triple(glassesCell, "Even G2", levels.g2), Triple(ringCell, "Even R1", levels.ring))) {
            val on = connected(prefix)
            // "Even G2_32_L_C4B8BA" → "Even G2": the Bluetooth name up to the serial; the user's own rename wins.
            bonded?.firstOrNull { it.name?.startsWith(prefix, ignoreCase = true) == true }?.let { d ->
                val alias = runCatching { d.alias }.getOrNull()
                cell.name.text = alias?.takeIf { it != d.name } ?: d.name.substringBefore('_').split(' ').joinToString(" ") { w ->
                    if (w.equals("even", true)) "Even" else w
                }
            }
            cell.ring.level = level?.percent?.takeIf { on != false }
            cell.state.text =
                when {
                    on == null -> "Allow Nearby devices to see this"
                    !on -> "Not connected"
                    level?.charging == true -> "Charging"
                    else -> "Connected"
                }
        }
    }

    // --- the screen ------------------------------------------------------------------------------------------------

    private fun render() {
        val state = tv.session?.state
        val features = registry.discovered()
        val grants = hub.tokens.list()
        val key =
            listOf(open, state, tv.tvName, registry.builtinOn("tv"), registry.builtinOn("battery"), registry.builtinOn("pc"), registry.builtinOn("smartthings"), Bridge.smartthings?.status, registry.builtinOn("media"), MediaListener.accessGranted(this), StAuth.get(this).signedIn(), AgentListener.status, AgentListener.on(this), Bridge.pc?.status,
                batteryRows().map { it.done }, found, pairingHost,
                pairing.found.list("pc"), pairing.found.list("agent"), pairing.saved("pc"), pairing.saved("agent"), manual, asking, tvError,
                features.joinToString { "${it.pkg}${it.state}${it.problem}" }, grants.joinToString { it.id }).toString()
        if (key == shown) return
        shown = key
        panels.removeAllViews()
        panels.addView(heading("On your glasses"))
        panels.addView(tvPanel(state))
        panels.addView(smartThingsPanel())
        for (m in features) {
            val switch =
                if (m.problem != null) null
                else toggle(m.state == Approvals.State.ENABLED, "Let glasses apps use ${m.title}") { registry.setEnabled(m.pkg, it) }
            val line =
                when {
                    m.problem != null -> "Can't be used"
                    m.state == Approvals.State.PENDING -> "New"
                    m.state == Approvals.State.ENABLED -> "On"
                    else -> "Off"
                }
            panels.addView(panel("module:${m.pkg}", R.drawable.ic_panel_module, m.title, line, switch, info = m.description.takeIf { it.isNotEmpty() }) {
                listOfNotNull(
                    m.problem?.let { secondary("Why: $it.").apply { setTextColor(getColor(android.R.color.holo_red_dark)) } },
                    secondary("Added by the ${m.label} app, version ${m.version}.").apply { setPadding(0, dp(8), 0, 0) },
                    // A module app with its own screen (settings, permissions) gets a way in from here.
                    packageManager.getLaunchIntentForPackage(m.pkg)?.let { open ->
                        button("Open ${m.label}") { startActivity(open) }
                    },
                )
            })
        }
        panels.addView(heading("From your phone"))
        panels.addView(mediaPanel())
        panels.addView(batteryPanel())
        panels.addView(heading("From your computer"))
        panels.addView(pcPanel())
        panels.addView(agentPanel())
        panels.addView(heading("Privacy"))
        panels.addView(accessPanel(grants))
    }

    /** even-agent on the PC: task notifications over Tailscale (not a glasses-app feature, so no access rules). */
    private fun agentPanel(): View {
        val on = AgentListener.on(this)
        val switch = toggle(on, "Show your agent's task notifications") { AgentListener.setOn(this, it) }
        val status =
            if (!on) "Off"
            else AgentListener.status.let { if (it.startsWith("Can't reach")) "Can't reach" else if (it.startsWith("Needs a server")) "Not set up" else it }
        val info = "When your agent finishes a background task, or needs your OK, you get a notification here, and on your glasses. This phone needs Tailscale on."
        return panel("agent", R.drawable.ic_panel_bell, "Agent notifications", status, switch, pairedName("agent"), info) {
            fun field(hint: String, value: String, type: Int) =
                EditText(this).apply {
                    this.hint = hint
                    setText(value)
                    background = outline()
                    setPadding(dp(16), dp(14), dp(16), dp(14))
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
                    inputType = type
                }
            val url = field("Server, e.g. http://100.84.78.41:18789", AgentListener.url(this), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
            val token =
                field(if (AgentListener.hasToken(this)) "Token saved (type to replace)" else "Token (even-agent's token.txt)", "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            pairViews("agent", status, "Start even-agent with AIO_TAILNET=1, or scan the QR from http://<your PC's Tailscale IP>:18789/pair on your PC.") {
                listOf(
                    url,
                    token,
                    button("Save") {
                        AgentListener.save(this, url.text.toString(), token.text.toString())
                        getSharedPreferences("agent", MODE_PRIVATE).edit().remove("paired_host").apply()
                        shown = ""
                    }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(8) },
                )
            }
        }
    }

    /** aio-server on the PC: PC Stats for the glasses, over Tailscale. Always available, like Battery; the status is the last call's. */
    private fun pcPanel(): View {
        val on = registry.builtinOn("pc")
        val status = if (!on) "Off" else (Bridge.pc?.status ?: "Not set up").replace("Can't reach the PC", "Can't reach")
        val switch = toggle(on, "Let glasses apps use PC Stats") { registry.setBuiltinOn("pc", it) }
        return panel("pc", R.drawable.ic_panel_pc, "PC Stats", status, switch, pairedName("pc"), "Shows your PC's stats on the glasses (PC Stats). The PC runs aio-server; this phone needs Tailscale on.") {
            fun field(hint: String, value: String, type: Int) =
                EditText(this).apply {
                    this.hint = hint
                    setText(value)
                    background = outline()
                    setPadding(dp(16), dp(14), dp(16), dp(14))
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
                    inputType = type
                }
            val url = field("Server, e.g. http://100.84.78.41:18795", PcModule.url(this), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
            val token =
                field(if (PcModule.hasToken(this)) "Token saved (type to replace)" else "Token (aio-server's token.txt)", "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            pairViews("pc", status, "Start aio-server with AIO_TAILNET=1, or scan the QR from http://127.0.0.1:18795/pair on your PC.") {
                listOf(
                    url,
                    token,
                    button("Save") {
                        PcModule.save(this, url.text.toString(), token.text.toString())
                        checkPc()
                        getSharedPreferences("pc", MODE_PRIVATE).edit().remove("paired_host").apply()
                        shown = ""
                    }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(8) },
                )
            }
        }
    }

    /** Which account: SmartThings' API gives no email or name, so its homes and how many switches it has. */
    private fun signedInText(): String {
        val (homes, switches) = Bridge.smartthings?.account ?: return "Signed in to your SmartThings account on this phone."
        val where = if (homes.isEmpty()) "your SmartThings account" else homes.joinToString(", ")
        return "Signed in to $where on this phone: $switches ${if (switches == 1) "switch" else "switches"}."
    }

    /** SmartThings: AIO Bridge signs in on this phone (in the browser) and serves the smartthings module. */
    private fun smartThingsPanel(): View {
        val on = registry.builtinOn("smartthings")
        val auth = StAuth.get(this)
        val status =
            when {
                !on -> "Off"
                !auth.signedIn() -> "Not signed in"
                Bridge.smartthings?.status == "Can't reach SmartThings" -> "Can't reach"
                else -> "Signed in"
            }
        val switch = toggle(on, "Let glasses apps use SmartThings") { registry.setBuiltinOn("smartthings", it) }
        return panel("smartthings", R.drawable.ic_panel_home, "SmartThings", status, switch, info = "Turns your SmartThings switches and outlets on and off from the glasses (SmartThings plugin). Sign in once; AIO Bridge keeps you signed in.") {
            listOf(
                endRow(
                    if (auth.signedIn()) signedInText() else "Sign in with your Samsung account. The browser opens SmartThings' own sign-in page.",
                    if (auth.signedIn())
                        button("Sign out") {
                            auth.signOut()
                            shown = ""
                        }
                    else
                        button("Sign in") {
                            StLogin.onDone = { main.post { shown = ""; checkSmartThings() } }
                            try {
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(StLogin.start(this))))
                            } catch (e: Exception) { // port 61973 busy, or no browser
                                Toast.makeText(this, "Couldn't start sign-in: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        },
                ),
            )
        }
    }

    /** Media: notification access lets AIO Bridge see and control the phone's media sessions (YouTube Music Player). */
    private fun mediaPanel(): View {
        val on = registry.builtinOn("media")
        val access = MediaListener.accessGranted(this)
        val status = if (!on) "Off" else if (access) "Ready" else "Notification access off"
        val switch = toggle(on, "Let glasses apps see and control what's playing") { registry.setBuiltinOn("media", it) }
        return panel("media", R.drawable.ic_panel_music, "Media", status, switch, info = "Shows what's playing on this phone on the glasses, with controls, cover and lyrics (YouTube Music Player). Works with YouTube Music and any player the notification panel shows. For lyrics, the title and artist of what music apps play are looked up on music.youtube.com (YouTube Music only) and lrclib.net.") {
            listOf(
                // Android lets only the user switch notification access, in its settings, either way.
                endRow(
                    "Notification access: ${if (access) "On" else "Off"}",
                    button(if (access) "Settings" else "Turn on") { startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                ),
                secondary("If AIO Bridge's switch there is greyed out: open App info for AIO Bridge, tap the three-dot menu, choose Allow restricted settings, then try again.").apply { setPadding(0, dp(8), 0, 0) },
            )
        }
    }

    /** "Paired with <this>" for a panel: the paired host, or the url's host for a typed setup; null when not paired. */
    private fun pairedName(app: String) = pairing.saved(app)?.let { it.pairedHost ?: Uri.parse(it.url).host ?: it.url }

    /** The shared pairing body: found PCs with Pair, Forget when paired, Scan QR code, and Enter manually. */
    private fun pairViews(app: String, status: String, emptyHint: String, manualFields: () -> List<View>): List<View> {
        val saved = pairing.saved(app)
        val rows = mutableListOf<View>()
        if (saved != null) {
            val name = pairedName(app)!!
            rows += listRow(name, status, button("Forget") { confirmForgetPc(app, name) })
        }
        for (o in pairing.found.list(app).filterNot { Pairing.samePc(saved, it) })
            rows += listRow(o.host.ifEmpty { "Your PC" }, Uri.parse(o.url).host, button("Pair") {
                pairing.pair(o)
                checkPc()
                shown = ""
            })
        if (rows.isEmpty()) rows += listRow("Looking for your PC…", emptyHint, null, spinner())
        val views = mutableListOf<View>(listBox(rows))
        views += LinearLayout(this).apply {
            addView(button("Scan QR code") { scan(app) }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
            addView(button("Enter manually") {
                if (!manual.add(app)) manual.remove(app)
                shown = ""
            })
        }
        if (app in manual) views += manualFields()
        return views
    }

    private fun confirmForgetPc(app: String, name: String) =
        AlertDialog.Builder(this)
            .setTitle("Forget $name?")
            .setMessage("This phone stops using it until you pair again.")
            .setPositiveButton("Forget") { _, _ ->
                pairing.forget(app)
                shown = ""
            }
            .setNegativeButton("Cancel", null)
            .show()

    private fun scan(app: String) {
        val noPlay = { Toast.makeText(this, "Scanning needs Google Play services; use Enter manually", Toast.LENGTH_LONG).show() }
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this) != ConnectionResult.SUCCESS) return noPlay()
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        GmsBarcodeScanning.getClient(this, options).startScan()
            .addOnSuccessListener { code ->
                when (val r = Qr.parse(code.rawValue ?: "", app)) {
                    is Check.Ok -> {
                        pairing.pair(r.offer)
                        checkPc()
                        shown = ""
                    }
                    is Check.No ->
                        Toast.makeText(
                            this,
                            if (r.status == 409) "That code is for ${if (app == "pc") "Agent notifications" else "PC Stats"}" else "That isn't an AIO Bridge pairing code",
                            Toast.LENGTH_LONG,
                        ).show()
                }
            }
            .addOnFailureListener { noPlay() }
    }

    private fun tvPanel(state: TvState?): View {
        val on = registry.builtinOn("tv")
        val name = tv.tvName
        val line =
            when {
                !on -> "Off"
                name == null -> "No TV paired"
                else ->
                    when (state) {
                        TvState.CONNECTED -> "Connected"
                        TvState.CONNECTING -> "Connecting"
                        TvState.UNREACHABLE -> "Offline"
                        TvState.NOT_PAIRED -> "Needs pairing"
                        null -> "Not connected"
                    }
            }
        val info =
            if (name != null) "Glasses apps send remote keys to your TV through this phone."
            else "Pick your TV. It shows a code to type here. The TV and this phone need to be on the same Wi-Fi."
        val switch =
            toggle(on, "Let glasses apps use Google TV") {
                registry.setBuiltinOn("tv", it)
                if (it) tv.connect() else tv.disconnect()
            }
        return panel("tv", R.drawable.ic_panel_tv, "Google TV", line, switch, name, info) {
            val views = mutableListOf<View>()
            val rows = mutableListOf<View>()
            if (name != null) rows += listRow(name, line, button("Forget") { confirmForget(name) })
            for ((host, tvName) in found) if (tvName != name) rows += listRow(tvName, host, button("Pair") { startPairing(host, tvName) })
            if (found.isEmpty()) rows += listRow("Looking for TVs on this Wi-Fi…", null, null, spinner())
            views += listBox(rows)
            val ip = EditText(this).apply {
                hint = "Or type the TV's IP address"
                background = outline()
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) }
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                imeOptions = EditorInfo.IME_ACTION_GO
                setOnEditorActionListener { v, _, _ ->
                    v.text.toString().trim().takeIf { it.isNotEmpty() }?.let { startPairing(it, it) }
                    true
                }
            }
            views += ip
            asking?.let { views += secondary(it).apply { setPadding(0, dp(8), 0, 0) } }
            pairingHost?.let { (_, tvName) ->
                views += text("Type the code shown on $tvName").apply { setPadding(0, dp(12), 0, 0) }
                (code.parent as? LinearLayout)?.removeView(code)
                views += code
                views += button("Pair") { finishPairing() }
            }
            tvError?.let { views += secondary(it).apply { setTextColor(getColor(android.R.color.holo_red_dark)) } }
            views
        }
    }

    private fun granted(p: String) = checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** The checklist rows for what Battery Status needs, from the phone's current state. */
    private fun batteryRows(): List<BatteryChecklist.Row> {
        val nearby = granted(android.Manifest.permission.BLUETOOTH_CONNECT)
        val bluetooth = getSystemService(android.bluetooth.BluetoothManager::class.java).adapter?.isEnabled == true
        val ready = nearby && bluetooth
        return BatteryChecklist.rows(
            nearby, bluetooth, ready && EvenBle.glassesConnected(this),
            Build.VERSION.SDK_INT < 33 || granted(android.Manifest.permission.POST_NOTIFICATIONS),
            getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(packageName),
            ready && EvenBle.ringConnected(this),
        )
    }

    /** Asks for [permission], or opens [settings] when Android won't show the prompt any more (denied for good). */
    private fun allow(permission: String, code: Int, askedKey: String, settings: Intent) {
        if (!shouldShowRequestPermissionRationale(permission) && prefs.getBoolean(askedKey, false)) startActivity(settings)
        else {
            prefs.edit().putBoolean(askedKey, true).apply()
            requestPermissions(arrayOf(permission), code)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        shown = ""
    }

    private fun batteryPanel(): View {
        val on = registry.builtinOn("battery")
        val rows = batteryRows()
        val switch = toggle(on, "Let glasses apps use Battery Status") { registry.setBuiltinOn("battery", it) }
        val info = "Shares this phone's battery, and your earbuds' and watch's, with the glasses. Your glasses' and ring's batteries are read over Bluetooth."
        val status = if (!on) "Off" else if (BatteryChecklist.needsSetup(rows)) "Needs setup" else "On"
        val appDetails = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        val bluetoothSettings = Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
        val actions: Map<String, Pair<String, () -> Unit>> =
            mapOf(
                BatteryChecklist.BLUETOOTH to ("Turn on" to { startActivity(bluetoothSettings) }),
                BatteryChecklist.NEARBY to ("Allow" to { allow(android.Manifest.permission.BLUETOOTH_CONNECT, 2, "asked_nearby", appDetails) }),
                BatteryChecklist.NOTIFICATIONS to ("Allow" to {
                    allow(android.Manifest.permission.POST_NOTIFICATIONS, 3, "asked_notifications",
                        Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
                }),
                BatteryChecklist.UNRESTRICTED to ("Open settings" to { startActivity(appDetails) }),
            )
        val ready = rows.first { it.title == BatteryChecklist.BLUETOOTH }.done && rows.first { it.title == BatteryChecklist.NEARBY }.done
        return panel("battery", R.drawable.ic_panel_battery, "Battery Status", status, switch, info = info) {
            listOf(listBox(rows.map { r ->
                val color = if (r.done) 0xFF43A047.toInt() else if (r.optional) attr(android.R.attr.textColorSecondary) else 0xFFF57F17.toInt()
                val mark = TextView(this).apply { text = if (r.done) "✓" else if (r.optional) "•" else "!"; setTextColor(color); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER }
                val device = r.title == BatteryChecklist.GLASSES || r.title == BatteryChecklist.RING
                val end =
                    when {
                        // Glasses and ring use the same status badge as the panel headers once they can be checked.
                        device && ready && (r.done || r.optional) -> badges(if (r.done) "Connected" else "Not connected", null)
                        r.done || r.optional -> null
                        r.title == BatteryChecklist.GLASSES -> if (ready) button("Open Bluetooth") { startActivity(bluetoothSettings) } else null
                        else -> actions[r.title]?.let { (label, go) -> button(label, go) }
                    }
                listRow(r.title, r.detail, end, mark)
            }))
        }
    }

    private fun accessPanel(grants: List<Grant>): View {
        val line = when (grants.size) {
            0 -> "None"
            1 -> "1 app"
            else -> "${grants.size} apps"
        }
        val info = "When an app on your glasses asks to use a feature, you'll be asked to allow it. Allowed apps are listed here."
        return panel("access", R.drawable.ic_panel_shield, "Access", line, null, info = info, expandable = grants.isNotEmpty()) {
            if (grants.isEmpty()) {
                emptyList()
            } else {
                grants.map { g ->
                    LinearLayout(this).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(4), 0, dp(4))
                        addView(LinearLayout(context).apply {
                            orientation = LinearLayout.VERTICAL
                            addView(text(g.name))
                            addView(secondary("Can use ${names(g.modules)}"))
                        }, LinearLayout.LayoutParams(0, -2, 1f))
                        addView(button("Remove") { confirmRevoke(g) })
                    }
                }
            }
        }
    }

    private fun codeField() =
        EditText(this).apply {
            hint = "Code"
            background = outline()
            setPadding(dp(16), dp(14), dp(16), dp(14))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, _, _ -> finishPairing().let { true } }
        }

    /** "Google TV", "Google TV and Phone battery", "A, B and C". */
    private fun names(ids: Set<String>): String {
        val n = ids.sorted().map { registry.title(it) }
        return if (n.size <= 1) n.joinToString() else n.dropLast(1).joinToString(", ") + " and " + n.last()
    }

    // --- dialogs and pairing ---------------------------------------------------------------------------------------

    private fun confirmForget(name: String) =
        AlertDialog.Builder(this)
            .setTitle("Forget $name?")
            .setMessage("Glasses apps won't be able to control it until you pair it again with a code on the TV.")
            .setPositiveButton("Forget") { _, _ ->
                tv.forget()
                shown = ""
            }
            .setNegativeButton("Cancel", null)
            .show()

    private fun confirmRevoke(g: Grant) =
        AlertDialog.Builder(this)
            .setTitle("Remove ${g.name}?")
            .setMessage("It loses access now and asks again the next time you open it on your glasses.")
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

    private fun startPairing(host: String, name: String) {
        tvError = null
        pairingHost = null
        asking = "Asking $name for a code…"
        thread {
            val error = runCatching { tv.startPairing(host) }.exceptionOrNull()
            main.post {
                asking = null
                if (error != null) {
                    tvError = "Couldn't reach $name. Check it's on and on the same Wi-Fi, then try again."
                } else {
                    pairingHost = host to name
                    code.text.clear()
                    main.post { code.requestFocus() }
                }
                render()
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
                        pairingHost = null
                        tvError = null
                    }
                    // Keep the code field: the TV still shows the same code, so a typo can be retyped.
                    is InvalidCodeException -> tvError = "That code doesn't match. Check the TV and type it again."
                    else -> {
                        pairingHost = null
                        tvError = "Pairing didn't finish. Pick the TV again to get a new code."
                    }
                }
                render()
            }
        }
    }
}
