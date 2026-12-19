package com.mosherif.aiobridge.tv

/** What the TV last reported: volume and the app on screen (null until it says). */
data class TvInfo(
    val volume: Int? = null,
    val volumeMax: Int? = null,
    val muted: Boolean = false,
    val app: String? = null,
)

/** What the module needs from a TV connection ([RemoteSession] in the app, a fake in tests). */
interface TvLink {
    val state: TvState
    val info: TvInfo get() = TvInfo()

    fun send(keyCode: Int): Boolean
}

object TvKeys {
    val codes =
        mapOf(
            "up" to 19, "down" to 20, "left" to 21, "right" to 22, "ok" to 23,
            "back" to 4, "home" to 3, "playpause" to 85, "volup" to 24, "voldown" to 25, "mute" to 164, "power" to 26,
        )
}
