package com.mosherif.aiobridge.battery

/** What Battery Status needs to work, as rows the screen draws; no Android in here so it can be tested. */
object BatteryChecklist {
    data class Row(val title: String, val done: Boolean, val optional: Boolean, val detail: String?)

    fun rows(nearby: Boolean, bluetooth: Boolean, glasses: Boolean, notifications: Boolean, unrestricted: Boolean, ring: Boolean): List<Row> {
        val ready = nearby && bluetooth
        val needs = "Needs Nearby devices and Bluetooth"
        // In the order they are fixed: Bluetooth and its permission, then the devices, then keeping the app alive.
        return listOf(
            Row(BLUETOOTH, bluetooth, false, if (bluetooth) null else "Bluetooth is off"),
            Row(NEARBY, nearby, false, if (nearby) null else "Needed to read your glasses', ring's and earbuds' batteries"),
            Row(GLASSES, ready && glasses, false, if (!ready) needs else if (glasses) null else "Connect your G2 in the Even app"),
            Row(RING, ready && ring, true, if (!ready) needs else null),
            Row(NOTIFICATIONS, notifications, false, if (notifications) null else "AIO Bridge's always-on notification keeps it running"),
            Row(UNRESTRICTED, unrestricted, false, if (unrestricted) null else "The phone may stop AIO Bridge in the background (Samsung: Battery → Unrestricted)"),
        )
    }

    fun needsSetup(rows: List<Row>) = rows.any { !it.optional && !it.done }

    const val BLUETOOTH = "Bluetooth"
    const val NEARBY = "Nearby devices"
    const val GLASSES = "Glasses"
    const val RING = "Ring"
    const val NOTIFICATIONS = "Notifications"
    const val UNRESTRICTED = "Battery unrestricted"
}
