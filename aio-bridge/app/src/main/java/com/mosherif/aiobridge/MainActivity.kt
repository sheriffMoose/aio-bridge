package com.mosherif.aiobridge

import android.app.Activity
import android.net.nsd.NsdManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.mosherif.aiobridge.core.BridgeService
import com.mosherif.aiobridge.tv.InvalidCodeException
import com.mosherif.aiobridge.tv.TvController
import com.mosherif.aiobridge.tv.TvState
import kotlin.concurrent.thread

/** One screen: bridge status, then the TV: find it on the Wi-Fi, pair with the code it shows, or forget it. */
class MainActivity : Activity() {
    private val tv by lazy { TvController.get(this) }
    private val main = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var found: LinearLayout
    private lateinit var ip: EditText
    private lateinit var code: EditText
    private lateinit var submit: Button
    private lateinit var message: TextView
    private var discovery: NsdManager.DiscoveryListener? = null
    private var pairingHost: Pair<String, String>? = null // host to name

    private val refresh =
        object : Runnable {
            override fun run() {
                showStatus()
                main.postDelayed(this, 1000)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        BridgeService.start(this)

        val pad = (20 * resources.displayMetrics.density).toInt()
        status = TextView(this).apply { textSize = 17f }
        found = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ip = EditText(this).apply { hint = "Or type the TV's IP address" }
        code = EditText(this).apply {
            hint = "Code shown on the TV"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            visibility = View.GONE
        }
        submit = Button(this).apply {
            text = "Pair"
            visibility = View.GONE
            setOnClickListener { finishPairing() }
        }
        message = TextView(this)
        setContentView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, pad, pad, pad)
                addView(status)
                addView(label("Google TVs on this Wi-Fi (tap to pair):"))
                addView(found)
                addView(ip)
                addView(Button(this@MainActivity).apply {
                    text = "Pair with this IP"
                    setOnClickListener { ip.text.toString().trim().takeIf { it.isNotEmpty() }?.let { startPairing(it, it) } }
                })
                addView(code)
                addView(submit)
                addView(message)
                addView(Button(this@MainActivity).apply {
                    text = "Forget TV"
                    setOnClickListener {
                        tv.forget()
                        message.text = "TV forgotten."
                    }
                })
            },
        )
    }

    override fun onResume() {
        super.onResume()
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

    private fun label(t: String) = TextView(this).apply {
        text = t
        setPadding(0, 24, 0, 8)
    }

    private fun addFound(name: String, host: String) {
        if (found.findViewWithTag<View>(host) != null) return
        found.addView(Button(this).apply {
            tag = host
            text = "$name  ($host)"
            setOnClickListener { startPairing(host, name) }
        })
    }

    private fun showStatus() {
        val state =
            when (tv.session?.state) {
                null -> "not paired"
                TvState.CONNECTED -> "connected"
                TvState.CONNECTING -> "connecting…"
                TvState.UNREACHABLE -> "offline (retrying)"
                TvState.NOT_PAIRED -> "needs pairing again"
            }
        status.text = "AIO Bridge on 127.0.0.1:${8770} · v${BuildConfig.VERSION_NAME}\nTV: ${tv.tvName ?: "none"} · $state"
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
