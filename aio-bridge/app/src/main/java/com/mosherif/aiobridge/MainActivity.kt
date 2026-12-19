package com.mosherif.aiobridge

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.mosherif.aiobridge.core.BridgeService

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        BridgeService.start(this)

        val pad = (24 * resources.displayMetrics.density).toInt()
        setContentView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, pad, pad, pad)
                addView(TextView(this@MainActivity).apply {
                    text = "AIO Bridge running on 127.0.0.1:8770\nVersion ${BuildConfig.VERSION_NAME}"
                    textSize = 18f
                })
                addView(Button(this@MainActivity).apply {
                    text = "Start"
                    setOnClickListener { BridgeService.start(this@MainActivity) }
                })
            },
        )
    }
}
