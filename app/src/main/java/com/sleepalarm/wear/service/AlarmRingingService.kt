package com.sleepalarm.wear.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.sleepalarm.wear.R
import com.sleepalarm.wear.SleepAlarmApplication
import com.sleepalarm.wear.domain.SleepAlarmState
import com.sleepalarm.wear.domain.VibrationPattern
import com.sleepalarm.wear.ui.AlarmRingActivity
import com.sleepalarm.wear.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AlarmRingingService : Service() {

    // All mutable alert state (isRinging, mediaPlayer, vibrator, audioFocus, wakeLock, jobs)
    // is confined to Dispatchers.Main.immediate to eliminate cross-thread race conditions.
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var startJob: Job? = null
    private var fadeInJob: Job? = null
    private var vibrationEscalationJob: Job? = null
    private var autoSilenceJob: Job? = null
    private var isRinging = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISMISS -> {
                stopAlertEffects()
                serviceScope.launch {
                    val container = (applicationContext as SleepAlarmApplication).container
                    withContext(Dispatchers.IO) {
                        container.coordinator.dismissRingingAlarm()
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            ACTION_SNOOZE -> {
                stopAlertEffects()
                serviceScope.launch {
                    val container = (applicationContext as SleepAlarmApplication).container
                    withContext(Dispatchers.IO) {
                        container.coordinator.snoozeRingingAlarm()
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }

            else -> {
                startAlarm()
                return START_STICKY
            }
        }
    }

    private fun startAlarm() {
        createNotificationChannel()
        val notification = buildAlarmNotification()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )

        if (isRinging) return
        isRinging = true
        val container = (applicationContext as SleepAlarmApplication).container
        container.ringingStateHolder.setRinging(true)
        acquireWakeLock()
        scheduleAutoSilence()

        startJob?.cancel()
        startJob = serviceScope.launch {
            val state = withContext(Dispatchers.IO) {
                container.repository.getCurrentState()
            }
            if (!isRinging) return@launch

            if (state.snoozeMinutes != SleepAlarmState.DEFAULT_SNOOZE_MINUTES) {
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                try {
                    manager.notify(NOTIFICATION_ID, buildAlarmNotification(state.snoozeMinutes))
                } catch (e: SecurityException) {
                    Log.w(TAG, "Sin permiso para actualizar la notificación de alarma", e)
                }
            }

            if (!state.vibrateOnly) {
                startAlarmSound(gentleWakeUp = state.gentleWakeUp)
            }
            startAlarmVibration(
                pattern = state.vibrationPattern,
                gentleWakeUp = state.gentleWakeUp
            )
        }
    }

    private fun scheduleAutoSilence() {
        autoSilenceJob?.cancel()
        autoSilenceJob = serviceScope.launch {
            delay(AUTO_SILENCE_TIMEOUT_MS)
            stopAlertEffects()
            val container = (applicationContext as SleepAlarmApplication).container
            withContext(Dispatchers.IO) {
                container.coordinator.onAlarmAutoSilenced()
            }
            postMissedAlarmNotification()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val alarmChannel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.alarm_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.alarm_channel_description)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }
        manager.createNotificationChannel(alarmChannel)

        val missedChannel = NotificationChannel(
            MISSED_CHANNEL_ID,
            getString(R.string.missed_alarm_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(missedChannel)
    }

    private fun postMissedAlarmNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_CODE_MISSED_OPEN,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, MISSED_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(getString(R.string.missed_alarm_title))
            .setContentText(getString(R.string.missed_alarm_text))
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent)
            .build()

        try {
            manager.notify(NOTIFICATION_ID_MISSED, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Sin permiso para mostrar notificación de alarma perdida", e)
        }
    }

    private fun buildAlarmNotification(
        snoozeMinutes: Int = 5
    ): Notification {
        val fullScreenIntent = Intent(this, AlarmRingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_CODE_FULL_SCREEN,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissPendingIntent = PendingIntent.getService(
            this,
            REQUEST_CODE_DISMISS,
            createDismissIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozePendingIntent = PendingIntent.getService(
            this,
            REQUEST_CODE_SNOOZE,
            createSnoozeIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(getString(R.string.alarm_notification_title))
            .setContentText(getString(R.string.alarm_notification_text))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .addAction(0, getString(R.string.action_dismiss), dismissPendingIntent)
            .addAction(0, getString(R.string.action_snooze_format, snoozeMinutes), snoozePendingIntent)
            .build()
    }

    private fun acquireWakeLock() {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (wakeLock == null) {
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "SleepAlarm:AlarmRinging"
            ).apply {
                setReferenceCounted(false)
            }
        }
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(MAX_WAKE_LOCK_MS)
        }
    }

    private fun requestAlarmAudioFocus(audioAttributes: AudioAttributes) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(audioAttributes)
            .setWillPauseWhenDucked(false)
            .build()
        audioFocusRequest = focusRequest
        audioManager.requestAudioFocus(focusRequest)
    }

    private fun abandonAlarmAudioFocus() {
        val request = audioFocusRequest ?: return
        audioFocusRequest = null
        try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.abandonAudioFocusRequest(request)
        } catch (_: Exception) {
        }
    }

    private fun startAlarmSound(gentleWakeUp: Boolean) {
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: return

        try {
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            requestAlarmAudioFocus(audioAttributes)

            val initialVolume = if (gentleWakeUp) FADE_IN_START_VOLUME else 1.0f
            val player = MediaPlayer().apply {
                setAudioAttributes(audioAttributes)
                setDataSource(this@AlarmRingingService, alarmUri)
                isLooping = true
                setVolume(initialVolume, initialVolume)
                prepare()
                start()
            }
            mediaPlayer = player

            if (gentleWakeUp) {
                fadeInJob?.cancel()
                fadeInJob = serviceScope.launch {
                    val stepDelta = (1.0f - FADE_IN_START_VOLUME) / FADE_IN_STEPS
                    for (step in 1..FADE_IN_STEPS) {
                        delay(FADE_IN_STEP_MS)
                        val vol = (FADE_IN_START_VOLUME + stepDelta * step).coerceAtMost(1.0f)
                        try {
                            mediaPlayer?.setVolume(vol, vol)
                        } catch (_: IllegalStateException) {
                            break
                        }
                    }
                }
            }
        } catch (error: Exception) {
            Log.e(TAG, "Error al reproducir el sonido de la alarma", error)
        }
    }

    private fun startAlarmVibration(pattern: VibrationPattern, gentleWakeUp: Boolean) {
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            manager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator = vib

        if (!vib.hasVibrator()) return

        if (gentleWakeUp && vib.hasAmplitudeControl()) {
            triggerVibration(
                vib,
                VibrationEffect.createWaveform(pattern.timings, pattern.gentleAmplitudes, 0)
            )
            vibrationEscalationJob?.cancel()
            vibrationEscalationJob = serviceScope.launch {
                delay(VIBRATION_ESCALATION_DELAY_MS)
                val currentVib = vibrator ?: return@launch
                if (!isRinging) return@launch
                triggerVibration(
                    currentVib,
                    VibrationEffect.createWaveform(pattern.timings, pattern.fullAmplitudes, 0)
                )
            }
        } else {
            triggerVibration(vib, VibrationEffect.createWaveform(pattern.timings, 0))
        }
    }

    private fun triggerVibration(vib: Vibrator, effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_ALARM)
                .build()
            vib.vibrate(effect, attrs)
        } else {
            @Suppress("DEPRECATION")
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            @Suppress("DEPRECATION")
            vib.vibrate(effect, audioAttrs)
        }
    }

    private fun stopAlertEffects() {
        isRinging = false
        (applicationContext as? SleepAlarmApplication)?.container?.ringingStateHolder?.setRinging(false)
        startJob?.cancel()
        startJob = null
        fadeInJob?.cancel()
        fadeInJob = null
        vibrationEscalationJob?.cancel()
        vibrationEscalationJob = null
        autoSilenceJob?.cancel()
        autoSilenceJob = null

        try {
            mediaPlayer?.let { player ->
                if (player.isPlaying) {
                    player.stop()
                }
                player.release()
            }
        } catch (_: Exception) {
        }
        mediaPlayer = null
        abandonAlarmAudioFocus()

        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }
        vibrator = null

        try {
            wakeLock?.let { lock ->
                if (lock.isHeld) {
                    lock.release()
                }
            }
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    override fun onDestroy() {
        stopAlertEffects()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.sleepalarm.wear.ACTION_ALARM_START"
        const val ACTION_DISMISS = "com.sleepalarm.wear.ACTION_ALARM_DISMISS"
        const val ACTION_SNOOZE = "com.sleepalarm.wear.ACTION_ALARM_SNOOZE"

        private const val TAG = "AlarmRingingService"
        private const val CHANNEL_ID = "alarm_ring_channel"
        private const val MISSED_CHANNEL_ID = "missed_alarm_channel"
        private const val NOTIFICATION_ID = 2001
        private const val NOTIFICATION_ID_MISSED = 2005
        private const val REQUEST_CODE_FULL_SCREEN = 2002
        private const val REQUEST_CODE_DISMISS = 2003
        private const val REQUEST_CODE_SNOOZE = 2004
        private const val REQUEST_CODE_MISSED_OPEN = 2006
        private const val AUTO_SILENCE_TIMEOUT_MS = 10 * 60 * 1000L
        private const val MAX_WAKE_LOCK_MS = 11 * 60 * 1000L
        private const val FADE_IN_START_VOLUME = 0.08f
        private const val FADE_IN_STEPS = 30
        private const val FADE_IN_STEP_MS = 1_000L
        private const val VIBRATION_ESCALATION_DELAY_MS = 15_000L

        fun createStartIntent(context: Context): Intent =
            Intent(context, AlarmRingingService::class.java).setAction(ACTION_START)

        fun createDismissIntent(context: Context): Intent =
            Intent(context, AlarmRingingService::class.java).setAction(ACTION_DISMISS)

        fun createSnoozeIntent(context: Context): Intent =
            Intent(context, AlarmRingingService::class.java).setAction(ACTION_SNOOZE)
    }
}
