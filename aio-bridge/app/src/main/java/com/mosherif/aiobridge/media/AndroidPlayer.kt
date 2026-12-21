package com.mosherif.aiobridge.media

import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.SystemClock
import java.io.ByteArrayOutputStream

private const val YT_MUSIC = "com.google.android.apps.youtube.music"
private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")

/** YouTube Music's media id is the video id; other apps' ids mean nothing to the lyrics lookup. */
fun videoIdFor(pkg: String, mediaId: String?): String? = mediaId?.takeIf { pkg == YT_MUSIC && VIDEO_ID.matches(it) }

/** [Player] over one media session. Every getter reads the controller live (binder reads, safe from any thread). */
class AndroidPlayer(private val c: MediaController) : Player {
    private val meta: MediaMetadata? get() = c.metadata

    private fun text(vararg keys: String): String = keys.firstNotNullOfOrNull { meta?.getString(it)?.takeIf(String::isNotEmpty) } ?: ""

    override val track: Track
        get() =
            Track(
                videoIdFor(c.packageName, meta?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)),
                text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                text(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
                text(MediaMetadata.METADATA_KEY_ALBUM),
                (meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0).coerceAtLeast(0), // live streams report -1 or 0
            )

    override val artId: String
        get() = track.let { "%08x".format("${it.title}|${it.artist}|${it.album}".hashCode()) }

    override val playing: Boolean get() = c.playbackState?.state == PlaybackState.STATE_PLAYING

    override val positionMs: Long get() = c.playbackState?.position?.coerceAtLeast(0) ?: 0

    // lastPositionUpdateTime is on the elapsedRealtime clock; plugins compare with wall-clock time.
    override val positionAt: Long
        get() {
            val at = c.playbackState?.lastPositionUpdateTime ?: 0
            val now = System.currentTimeMillis()
            return if (at <= 0) now else now - (SystemClock.elapsedRealtime() - at)
        }

    override val volume: Int get() = c.playbackInfo?.currentVolume ?: 0

    override val maxVolume: Int get() = c.playbackInfo?.maxVolume ?: 0

    override fun artPng(): ByteArray {
        val src = meta?.let { it.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: it.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) }
        val out =
            if (src == null) {
                Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
            } else {
                val soft = if (src.config == Bitmap.Config.HARDWARE) src.copy(Bitmap.Config.ARGB_8888, false) else src
                val s = minOf(soft.width, soft.height)
                val square = Bitmap.createBitmap(soft, (soft.width - s) / 2, (soft.height - s) / 2, s, s)
                Bitmap.createScaledBitmap(square, 100, 100, true)
            }
        return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    override fun prev() = c.transportControls.skipToPrevious()

    override fun toggle() = if (playing) c.transportControls.pause() else c.transportControls.play()

    override fun next() = c.transportControls.skipToNext()

    override fun volDown() = c.adjustVolume(AudioManager.ADJUST_LOWER, 0)

    override fun volUp() = c.adjustVolume(AudioManager.ADJUST_RAISE, 0)
}
