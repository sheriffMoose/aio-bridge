package com.mosherif.aiobridge.media

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import com.mosherif.aiobridge.core.Bridge

/**
 * Holds notification access, which is what lets AIO Bridge see the phone's media sessions. Watches every active session
 * and keeps [current] on the one the notification panel would show; any change re-picks and tells the media module.
 * Notifications themselves are ignored.
 */
class MediaListener : NotificationListenerService() {
    private val main = Handler(Looper.getMainLooper())
    private var watched: List<Pair<MediaController, MediaController.Callback>> = emptyList() // main thread only

    // Local volume changes (buttons, our own −/+) never reach onAudioInfoChanged, which only fires when the playback
    // type changes (phone ↔ cast); the system's volume broadcast does.
    private val volumeChanged =
        object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = repick()
        }

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }

    override fun onListenerConnected() {
        val msm = getSystemService(MediaSessionManager::class.java)
        val me = ComponentName(this, MediaListener::class.java)
        // SecurityException if access is revoked while connecting: treat as no sessions.
        registerReceiver(volumeChanged, IntentFilter(VOLUME_CHANGED), Context.RECEIVER_EXPORTED) // a system broadcast
        watch(runCatching { msm.addOnActiveSessionsChangedListener(sessionsChanged, me, main); msm.getActiveSessions(me) }.getOrDefault(emptyList()))
    }

    override fun onListenerDisconnected() {
        runCatching { unregisterReceiver(volumeChanged) }
        getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessionsChanged)
        watch(emptyList())
    }

    override fun onDestroy() {
        watch(emptyList())
        super.onDestroy()
    }

    private fun watch(controllers: List<MediaController>) {
        watched.forEach { (c, cb) -> c.unregisterCallback(cb) }
        watched =
            controllers.map { c ->
                val cb =
                    object : MediaController.Callback() {
                        override fun onPlaybackStateChanged(state: PlaybackState?) = repick()

                        override fun onMetadataChanged(metadata: MediaMetadata?) = repick()

                        override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) = repick() // cast volume, phone ↔ cast

                        override fun onSessionDestroyed() = watch(watched.map { it.first } - c) // gone before the sessions list says so
                    }
                c.registerCallback(cb, main)
                c to cb
            }
        repick()
    }

    private fun repick() {
        val list = watched.map { it.first }
        current = pickSession(list.map { it.playbackState?.state == PlaybackState.STATE_PLAYING })?.let(list::get)
        Bridge.media?.changed()
    }

    companion object {
        private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION" // hidden AudioManager constant

        /** The session the media module serves; null when there is none or access is off. */
        @Volatile var current: MediaController? = null
            private set

        /** Whether the user gave AIO Bridge notification access (how NotificationManagerCompat checks it, by package). */
        fun accessGranted(c: Context): Boolean =
            Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty().split(':').any {
                ComponentName.unflattenFromString(it)?.packageName == c.packageName
            }
    }
}
