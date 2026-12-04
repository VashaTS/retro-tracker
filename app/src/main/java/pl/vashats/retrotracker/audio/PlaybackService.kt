package pl.vashats.retrotracker.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import pl.vashats.retrotracker.R
import pl.vashats.retrotracker.ui.MainActivity

/** Keeps the music playing with the screen off: a media-playback foreground service with a small notification. */
class PlaybackService : Service(), Radio.Listener {
    companion object {
        const val ACTION_PLAY = "pl.vashats.retrotracker.PLAY"
        const val ACTION_STOP = "pl.vashats.retrotracker.STOP"
        const val ACTION_NEXT = "pl.vashats.retrotracker.NEXT"
        private const val CHANNEL = "playback"
        private const val NOTIFICATION_ID = 1

        fun send(context: Context, action: String) {
            val intent = Intent(context, PlaybackService::class.java).setAction(action)
            if (action == ACTION_STOP) {
                if (Radio.playing) context.startService(intent) else Radio.stop()
            } else {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }

    private lateinit var audioManager: AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var noisyRegistered = false

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> stopPlayback()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> Unit // chip music can stay under a short notification sound
        }
    }

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) stopPlayback()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                }
            )
        }
        Radio.addListener(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopPlayback(); return START_NOT_STICKY }
            ACTION_NEXT -> { goForeground(); Radio.next(); startPlayback() }
            else -> { goForeground(); startPlayback() }
        }
        return START_NOT_STICKY
    }

    private fun goForeground() {
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )
    }

    private fun startPlayback() {
        if (!requestFocus()) {
            stopPlayback()
            return
        }
        if (!noisyRegistered) {
            ContextCompat.registerReceiver(this, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
            noisyRegistered = true
        }
        Radio.start()
        updateNotification()
    }

    private fun stopPlayback() {
        Radio.stop()
        abandonFocus()
        if (noisyRegistered) {
            unregisterReceiver(noisy)
            noisyRegistered = false
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun requestFocus(): Boolean {
        val result = if (Build.VERSION.SDK_INT >= 26) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        if (Build.VERSION.SDK_INT >= 26) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusListener)
        }
    }

    private fun buildNotification(): Notification {
        val track = Radio.current
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun action(a: String, req: Int) = PendingIntent.getService(
            this, req, Intent(this, PlaybackService::class.java).setAction(a),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = track?.song?.info?.title ?: getString(R.string.app_name)
        val text = track?.let {
            val who = getString(R.string.presents, it.song.info.group)
            if (it.mode == Radio.Mode.LIVE) getString(R.string.live_prefix) + " · " + who else who
        } ?: ""
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_note)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, getString(R.string.stop), action(ACTION_STOP, 1))
            .addAction(0, getString(R.string.next), action(ACTION_NEXT, 2))
            .build()
    }

    private fun updateNotification() {
        if (!Radio.playing) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try { nm.notify(NOTIFICATION_ID, buildNotification()) } catch (_: SecurityException) {}
    }

    override fun onTrackChanged(track: Radio.Track?) = updateNotification()

    /** The engine stopped on its own (e.g. no audio output): drop the foreground notification. */
    override fun onPlayingChanged(playing: Boolean) {
        if (!playing) stopPlayback()
    }

    override fun onDestroy() {
        Radio.removeListener(this)
        if (Radio.playing) Radio.stop()
        abandonFocus()
        if (noisyRegistered) { unregisterReceiver(noisy); noisyRegistered = false }
        super.onDestroy()
    }
}
