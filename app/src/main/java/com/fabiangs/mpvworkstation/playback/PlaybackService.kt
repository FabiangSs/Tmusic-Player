package com.fabiangs.mpvworkstation.playback

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.media.session.MediaButtonReceiver
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import com.fabiangs.mpvworkstation.MainActivity
import com.fabiangs.mpvworkstation.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Keeps libmpv playing while the app is in the background and publishes the
 * system media notification / MediaSession.
 *
 * The engine itself is owned by [PlaybackEngine]; this service never creates a
 * second player, it only mirrors its state.
 */
class PlaybackService : android.app.Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaSessionCompat? = null
    private var foregroundStarted = false

    private val sessionCallback = object : MediaSessionCompat.Callback() {
        override fun onPlay() = PlaybackEngine.resume()
        override fun onPause() = PlaybackEngine.pause()
        override fun onStop() = PlaybackEngine.stop()
        override fun onSkipToNext() = PlaybackEngine.next()
        override fun onSkipToPrevious() = PlaybackEngine.previous()
        override fun onSeekTo(pos: Long) = PlaybackEngine.seekTo(pos / 1000.0)
        override fun onSetRepeatMode(repeatMode: Int) = Unit
    }

    override fun onCreate() {
        super.onCreate()
        PlaybackEngine.initialize(this)
        createChannel()
        session = MediaSessionCompat(this, SESSION_TAG).apply {
            setCallback(sessionCallback)
            setActive(true)
        }
        scope.launch {
            PlaybackEngine.state.collectLatest { state ->
                updateSession(state)
                if (foregroundStarted) {
                    notify(state)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForeground()
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> PlaybackEngine.togglePlayPause()
            ACTION_NEXT -> PlaybackEngine.next()
            ACTION_PREVIOUS -> PlaybackEngine.previous()
            ACTION_STOP -> {
                PlaybackEngine.stop()
                stopPlaybackService()
            }
            else -> Unit
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        session?.setActive(false)
        session?.release()
        session = null
        foregroundStarted = false
        super.onDestroy()
    }

    private fun ensureForeground() {
        if (foregroundStarted) return
        val notification = buildNotification(PlaybackEngine.state.value)
        runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                },
            )
            foregroundStarted = true
        }
    }

    private fun notify(state: PlaybackState) {
        // On Android 13+ notifications are simply not shown without the runtime
        // permission; the foreground service keeps running either way.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(state))
        }
    }

    private fun stopPlaybackService() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foregroundStarted = false
        stopSelf()
    }

    private fun buildNotification(state: PlaybackState): Notification {
        val token = session?.sessionToken
        val toggleIcon = if (state.paused) {
            android.R.drawable.ic_media_play
        } else {
            android.R.drawable.ic_media_pause
        }
        val toggleAction = if (state.paused) {
            PlaybackStateCompat.ACTION_PLAY
        } else {
            PlaybackStateCompat.ACTION_PAUSE
        }

        // Note: MediaStyle declares its own `apply(...)` method, which shadows the
        // Kotlin stdlib extension, so the style is configured explicitly.
        val style = MediaStyle().setShowActionsInCompactView(0, 1, 2)
        token?.let { style.setMediaSession(it) }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(state.current?.title ?: getString(R.string.player_nothing_playing))
            .setContentText(state.current?.displaySubtitle?.takeIf { it.isNotBlank() } ?: "MPV Audio Workstation")
            .setContentIntent(contentIntent())
            .setDeleteIntent(servicePendingIntent(ACTION_STOP, 4))
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(!state.paused)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                android.R.drawable.ic_media_previous,
                getString(R.string.player_prev),
                MediaButtonReceiver.buildMediaButtonPendingIntent(this, PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS),
            )
            .addAction(
                toggleIcon,
                getString(if (state.paused) R.string.player_play else R.string.player_pause),
                MediaButtonReceiver.buildMediaButtonPendingIntent(this, toggleAction),
            )
            .addAction(
                android.R.drawable.ic_media_next,
                getString(R.string.player_next),
                MediaButtonReceiver.buildMediaButtonPendingIntent(this, PlaybackStateCompat.ACTION_SKIP_TO_NEXT),
            )
            .setStyle(style)

        return builder.build()
    }

    private fun updateSession(state: PlaybackState) {
        val session = this.session ?: return
        val playingState = when {
            state.engineStatus != EngineStatus.READY -> PlaybackStateCompat.STATE_NONE
            state.paused -> PlaybackStateCompat.STATE_PAUSED
            else -> PlaybackStateCompat.STATE_PLAYING
        }
        session.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY or
                        PlaybackStateCompat.ACTION_PAUSE or
                        PlaybackStateCompat.ACTION_PLAY_PAUSE or
                        PlaybackStateCompat.ACTION_STOP or
                        PlaybackStateCompat.ACTION_SEEK_TO or
                        PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                        PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS,
                )
                .setState(playingState, (state.positionSec * 1000).toLong(), if (state.paused) 0f else 1f)
                .build(),
        )
        val track = state.current
        session.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, track?.title ?: "")
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, track?.artist ?: "")
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, track?.album ?: "")
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, (state.durationSec * 1000).toLong())
                .build(),
        )
    }

    private fun contentIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .setAction(Intent.ACTION_MAIN),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, PlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_playback),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_channel_playback_desc)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
    }

    companion object {
        private const val SESSION_TAG = "MpvWorkstation"
        private const val CHANNEL_ID = "playback"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.fabiangs.mpvworkstation.action.START"
        const val ACTION_PLAY_PAUSE = "com.fabiangs.mpvworkstation.action.PLAY_PAUSE"
        const val ACTION_NEXT = "com.fabiangs.mpvworkstation.action.NEXT"
        const val ACTION_PREVIOUS = "com.fabiangs.mpvworkstation.action.PREVIOUS"
        const val ACTION_STOP = "com.fabiangs.mpvworkstation.action.STOP"

        /** Starts (or nudges) the foreground service. Safe to call repeatedly. */
        fun start(context: Context) {
            val intent = Intent(context, PlaybackService::class.java).setAction(ACTION_START)
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { PlaybackEngine.emitDiagnostic("service: ${it.message}") }
        }
    }
}
