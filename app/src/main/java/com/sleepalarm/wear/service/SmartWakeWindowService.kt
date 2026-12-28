package com.sleepalarm.wear.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.sleepalarm.wear.R
import com.sleepalarm.wear.SleepAlarmApplication
import com.sleepalarm.wear.domain.LightSleepMovementDetector
import com.sleepalarm.wear.ui.MainActivity
import com.sleepalarm.wear.ui.TimeFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

class SmartWakeWindowService : Service(), SensorEventListener {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val detector = LightSleepMovementDetector()
    private var sensorManager: SensorManager? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var deadlineJob: Job? = null
    private var isListening = false
    private var triggered = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelfCleanly()
                return START_NOT_STICKY
            }

            else -> {
                val deadlineEpochMillis = intent?.getLongExtra(EXTRA_DEADLINE_EPOCH_MILLIS, 0L) ?: 0L
                val nowMs = System.currentTimeMillis()
                if (deadlineEpochMillis <= nowMs) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startSmartWakeMonitoring(deadlineEpochMillis, nowMs)
                return START_NOT_STICKY
            }
        }
    }

    private fun startSmartWakeMonitoring(deadlineEpochMillis: Long, nowMs: Long) {
        val hasActivityPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACTIVITY_RECOGNITION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasActivityPermission) {
            Log.w(TAG, "ACTIVITY_RECOGNITION no concedido; se omite la ventana inteligente")
            stopSelf()
            return
        }

        createNotificationChannel()
        val notification = buildNotification(Instant.ofEpochMilli(deadlineEpochMillis))
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        } else {
            0
        }

        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo iniciar SmartWakeWindowService en primer plano", error)
            stopSelf()
            return
        }

        val manager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accelerometer == null) {
            Log.w(TAG, "Acelerómetro no disponible; se omite la ventana inteligente")
            stopSelfCleanly()
            return
        }

        val remainingMs = (deadlineEpochMillis - nowMs).coerceAtLeast(1_000L)
        acquireWakeLock(remainingMs)
        scheduleDeadlineStop(remainingMs)

        if (isListening) return
        sensorManager = manager
        detector.reset()
        triggered = false
        val registered = manager.registerListener(
            this,
            accelerometer,
            SensorManager.SENSOR_DELAY_NORMAL,
            SENSOR_BATCH_LATENCY_US
        )
        if (!registered) {
            Log.w(TAG, "No se pudo registrar el listener del acelerómetro")
            stopSelfCleanly()
            return
        }
        isListening = true
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (triggered || event.sensor.type != Sensor.TYPE_ACCELEROMETER || event.values.size < 3) {
            return
        }
        val timestampMs = if (event.timestamp > 0L) {
            event.timestamp / 1_000_000L
        } else {
            SystemClock.elapsedRealtime()
        }
        val shouldWake = detector.onSample(
            timestampMs = timestampMs,
            x = event.values[0],
            y = event.values[1],
            z = event.values[2]
        )
        if (shouldWake) {
            triggered = true
            unregisterSensor()
            deadlineJob?.cancel()
            deadlineJob = null
            releaseWakeLock()
            serviceScope.launch {
                val container = (applicationContext as SleepAlarmApplication).container
                withContext(Dispatchers.IO) {
                    container.coordinator.onSmartWakeTriggered()
                }
                stopSelfCleanly()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun scheduleDeadlineStop(remainingMs: Long) {
        deadlineJob?.cancel()
        deadlineJob = serviceScope.launch {
            delay(remainingMs + DEADLINE_GRACE_MS)
            stopSelfCleanly()
        }
    }

    private fun acquireWakeLock(remainingMs: Long) {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (wakeLock == null) {
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "SleepAlarm:SmartWakeWindow"
            ).apply {
                setReferenceCounted(false)
            }
        }
        val timeoutMs = (remainingMs + DEADLINE_GRACE_MS).coerceIn(MIN_WAKE_LOCK_MS, MAX_WAKE_LOCK_MS)
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(timeoutMs)
        }
    }

    private fun unregisterSensor() {
        if (isListening) {
            sensorManager?.unregisterListener(this)
            isListening = false
        }
        sensorManager = null
    }

    private fun releaseWakeLock() {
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

    private fun stopSelfCleanly() {
        unregisterSensor()
        deadlineJob?.cancel()
        deadlineJob = null
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.smart_wake_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(deadline: Instant): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val formattedDeadline = TimeFormatters.formatInstant(deadline)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(getString(R.string.smart_wake_notification_title))
            .setContentText(getString(R.string.smart_wake_notification_text_format, formattedDeadline))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppPendingIntent)
            .build()
    }

    override fun onDestroy() {
        unregisterSensor()
        deadlineJob?.cancel()
        deadlineJob = null
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.sleepalarm.wear.ACTION_SMART_WAKE_SERVICE_START"
        const val ACTION_STOP = "com.sleepalarm.wear.ACTION_SMART_WAKE_SERVICE_STOP"
        const val EXTRA_DEADLINE_EPOCH_MILLIS = "extra_deadline_epoch_millis"

        private const val TAG = "SmartWakeWindowService"
        private const val CHANNEL_ID = "smart_wake_channel"
        private const val NOTIFICATION_ID = 2007
        private const val REQUEST_CODE_OPEN_APP = 2008
        private const val SENSOR_BATCH_LATENCY_US = 1_000_000
        private const val DEADLINE_GRACE_MS = 30_000L
        private const val MIN_WAKE_LOCK_MS = 60_000L
        private const val MAX_WAKE_LOCK_MS = 35 * 60_000L

        fun createStartIntent(context: Context, deadlineEpochMillis: Long): Intent =
            Intent(context, SmartWakeWindowService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_DEADLINE_EPOCH_MILLIS, deadlineEpochMillis)

        fun createStopIntent(context: Context): Intent =
            Intent(context, SmartWakeWindowService::class.java)
                .setAction(ACTION_STOP)
    }
}
