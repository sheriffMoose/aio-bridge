package com.mosherif.aiobridge.wear

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

/** Opening the app once starts the 15-minute sends; it also sends right away. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = TextView(this).apply {
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 24)
            text = "Sending battery to AIO Bridge…"
        }
        setContentView(text)
        Battery.schedule(this)
        Battery.send(this)
            .addOnSuccessListener { text.text = "Battery sent to AIO Bridge.\nIt updates every 15 minutes." }
            .addOnFailureListener { text.text = "Couldn't reach the phone. Is AIO Bridge installed there?" }
    }
}
