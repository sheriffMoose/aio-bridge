package com.mosherif.aiobridge.battery

/** What Battery Status needs to work, as rows the screen draws; no Android in here so it can be tested. */
object BatteryChecklist {
    data class Row(val title: String, val done: Boolean, val optional: Boolean, val detail: String?)

    fun rows(nearby: Boolean, bluetooth: Boolean, glasses: Boolean, notifications: Boolean, unrestricted: Boolean, ring: Boolean): List<Row> {
        val ready = nearby && bluetooth
        val needs = "Needs Nearby devices and Bluetooth"
        return listOf(
            Row("Nearby devices", nearby, false, if (nearby) null else "Needed to read your glasses', ring's and earbuds' batteries"),
            Row("Bluetooth", bluetooth, false, if (bluetooth) null else "Bluetooth is off"),
            Row("Glasses connected", ready && glasses, false, if (!ready) needs else if (glasses) "Connected" else "Connect your G2 in the Even app"),
            Row("Notifications", notifications, false, if (notifications) null else "AIO Bridge's always-on notification keeps it running"),
            Row("Battery unrestricted", unrestricted, false, if (unrestricted) null else "The phone may stop AIO Bridge in the background (Samsung: Battery → Unrestricted)"),
            Row("Ring connected", ready && ring, true, if (!ready) needs else if (ring) "Connected" else "Not connected"),
        )
    }

    fun needsSetup(rows: List<Row>) = rows.any { !it.optional && !it.done }
}
