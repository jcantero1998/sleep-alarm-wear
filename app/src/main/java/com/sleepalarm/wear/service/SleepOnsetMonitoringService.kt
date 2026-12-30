package com.sleepalarm.wear.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.sleepalarm.wear.R
import com.sleepalarm.wear.SleepAlarmApplication
import com.sleepalarm.wear.domain.SensorDiagnosticEvent
import com.sleepalarm.wear.domain.SleepOnsetDecision
import com.sleepalarm.wear.domain.SleepOnsetDetector
import com.sleepalarm.wear.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SleepOnsetMonitoringService : Service(), SensorEventListener {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var detector: SleepOnsetDetector? = null
    private var sensorManager: SensorManager? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var timeoutJob: Job? = null
    private var screenReceiverRegistered = false
    private var isMonitoring = false
    private var confirmed = false
    private var lastOnBody: Boolean? = null

    private val screenOnReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_ON) {
                detector?.onScreenInteracted(System.currentTimeMillis())
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelfCleanly()
                return START_NOT_STICKY
            }

            else -> {
                val deadlineMillis = intent?.getLongExtra(EXTRA_DEADLINE_EPOCH_MILLIS, 0L) ?: 0L
                val isNapMode = intent?.getBooleanExtra(EXTRA_IS_NAP_MODE, false) ?: false
                val nowMs = System.currentTimeMillis()
                if (deadlineMillis <= nowMs) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startMonitoring(deadlineMillis, nowMs, isNapMode)
                return START_NOT_STICKY
            }
        }
    }

    private fun startMonitoring(deadlineMillis: Long, nowMs: Long, isNapMode: Boolean) {
        val hasActivityPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACTIVITY_RECOGNITION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasActivityPermission) {
            Log.w(TAG, "ACTIVITY_RECOGNITION no concedido; se omite detector en muñeca")
            stopSelf()
            return
        }

        createNotificationChannel()
        val notification = buildNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo iniciar SleepOnsetMonitoringService", error)
            stopSelf()
            return
        }

        val manager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accelerometer == null) {
            Log.w(TAG, "Acelerómetro no disponible; se omite detector en muñeca")
            stopSelfCleanly()
            return
        }

        val remainingMs = (deadlineMillis - nowMs).coerceAtLeast(60_000L)
        val maxWindowMs = if (isNapMode) remainingMs else remainingMs.coerceAtMost(MAX_NIGHT_MONITORING_MS)
        acquireWakeLock(maxWindowMs)
        scheduleAutoStop(maxWindowMs)

        if (isMonitoring) return
        sensorManager = manager
        detector = SleepOnsetDetector(isNapMode = isNapMode)
        confirmed = false
        lastOnBody = null

        val accelRegistered = manager.registerListener(
            this,
            accelerometer,
            SensorManager.SENSOR_DELAY_NORMAL,
            ACCEL_BATCH_LATENCY_US
        )
        if (!accelRegistered) {
            Log.w(TAG, "No se pudo registrar acelerómetro para inicio de sueño")
            stopSelfCleanly()
            return
        }

        val heartRateSensor = manager.getDefaultSensor(Sensor.TYPE_HEART_RATE)
        val hasHrPermission = hasHeartRatePermission()
        val hrRegistered = if (heartRateSensor != null && hasHrPermission) {
            manager.registerListener(
                this,
                heartRateSensor,
                SensorManager.SENSOR_DELAY_NORMAL,
                HR_BATCH_LATENCY_US
            )
        } else {
            false
        }

        val offBodySensor = manager.getDefaultSensor(Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT)
        if (offBodySensor != null) {
            manager.registerListener(this, offBodySensor, SensorManager.SENSOR_DELAY_NORMAL)
        }

        registerScreenOnReceiver()
        isMonitoring = true

        val modeDetail = if (hrRegistered) "accel+hr" else "accel_only"
        val container = (applicationContext as SleepAlarmApplication).container
        serviceScope.launch(Dispatchers.IO) {
            container.repository.recordSensorDiagnostic(
                SensorDiagnosticEvent(
                    receivedAtEpochMillis = container.clock.instant().toEpochMilli(),
                    eventType = "ONSET_START",
                    detail = modeDetail
                )
            )
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (confirmed) return
        val activeDetector = detector ?: return
        val nowMs = System.currentTimeMillis()

        val decision: SleepOnsetDecision? = when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                if (event.values.size < 3) return
                activeDetector.onAccelerometerSample(
                    epochMillis = nowMs,
                    x = event.values[0],
                    y = event.values[1],
                    z = event.values[2]
                )
            }

            Sensor.TYPE_HEART_RATE -> {
                if (event.values.isEmpty()) return
                activeDetector.onHeartRateSample(epochMillis = nowMs, bpm = event.values[0])
            }

            Sensor.TYPE_LOW_LATENCY_OFFBODY_DETECT -> {
                if (event.values.isEmpty()) return
                val onBody = event.values[0] >= 0.5f
                activeDetector.onOffBodyChanged(epochMillis = nowMs, onBody = onBody)
                if (lastOnBody == true && !onBody) {
                    val container = (applicationContext as SleepAlarmApplication).container
                    serviceScope.launch(Dispatchers.IO) {
                        container.repository.recordSensorDiagnostic(
                            SensorDiagnosticEvent(
                                receivedAtEpochMillis = container.clock.instant().toEpochMilli(),
                                eventType = "OFF_BODY"
                            )
                        )
                    }
                }
                lastOnBody = onBody
                null
            }

            else -> null
        }

        if (decision != null) {
            confirmed = true
            cleanupSensorsAndLocks()
            serviceScope.launch {
                val container = (applicationContext as SleepAlarmApplication).container
                withContext(Dispatchers.IO) {
                    container.coordinator.onOnWristSleepDetected(decision)
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun hasHeartRatePermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 36) {
            PERMISSION_READ_HEART_RATE
        } else {
            Manifest.permission.BODY_SENSORS
        }
        return ContextCompat.checkSelfPermission(this, permission) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun registerScreenOnReceiver() {
        if (screenReceiverRegistered) return
        try {
            ContextCompat.registerReceiver(
                this,
                screenOnReceiver,
                IntentFilter(Intent.ACTION_SCREEN_ON),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenReceiverRegistered = true
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo registrar ACTION_SCREEN_ON", error)
        }
    }

    private fun unregisterScreenOnReceiver() {
        if (!screenReceiverRegistered) return
        try {
            unregisterReceiver(screenOnReceiver)
        } catch (_: IllegalArgumentException) {
        }
        screenReceiverRegistered = false
    }

    private fun scheduleAutoStop(durationMs: Long) {
        timeoutJob?.cancel()
        timeoutJob = serviceScope.launch {
            delay(durationMs)
            stopSelfCleanly()
        }
    }

    private fun acquireWakeLock(durationMs: Long) {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (wakeLock == null) {
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "SleepAlarm:SleepOnset"
            ).apply {
                setReferenceCounted(false)
            }
        }
        val timeoutMs = durationMs.coerceIn(60_000L, MAX_NIGHT_MONITORING_MS + 60_000L)
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(timeoutMs)
        }
    }

    private fun cleanupSensorsAndLocks() {
        if (isMonitoring) {
            sensorManager?.unregisterListener(this)
            isMonitoring = false
        }
        sensorManager = null
        unregisterScreenOnReceiver()
        timeoutJob?.cancel()
        timeoutJob = null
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
        cleanupSensorsAndLocks()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.sleep_onset_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(getString(R.string.sleep_onset_notification_title))
            .setContentText(getString(R.string.sleep_onset_notification_text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppPendingIntent)
            .build()
    }

    override fun onDestroy() {
        cleanupSensorsAndLocks()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.sleepalarm.wear.ACTION_SLEEP_ONSET_START"
        const val ACTION_STOP = "com.sleepalarm.wear.ACTION_SLEEP_ONSET_STOP"
        const val EXTRA_DEADLINE_EPOCH_MILLIS = "extra_onset_deadline_epoch_millis"
        const val EXTRA_IS_NAP_MODE = "extra_onset_is_nap_mode"
        const val PERMISSION_READ_HEART_RATE = "android.permission.health.READ_HEART_RATE"

        private const val TAG = "SleepOnsetService"
        private const val CHANNEL_ID = "sleep_onset_channel"
        private const val NOTIFICATION_ID = 2009
        private const val REQUEST_CODE_OPEN_APP = 2010
        private const val ACCEL_BATCH_LATENCY_US = 5_000_000
        private const val HR_BATCH_LATENCY_US = 10_000_000
        private const val MAX_NIGHT_MONITORING_MS = 4 * 60 * 60_000L

        fun createStartIntent(
            context: Context,
            deadlineEpochMillis: Long,
            isNapMode: Boolean
        ): Intent = Intent(context, SleepOnsetMonitoringService::class.java)
            .setAction(ACTION_START)
            .putExtra(EXTRA_DEADLINE_EPOCH_MILLIS, deadlineEpochMillis)
            .putExtra(EXTRA_IS_NAP_MODE, isNapMode)

        fun createStopIntent(context: Context): Intent =
            Intent(context, SleepOnsetMonitoringService::class.java)
                .setAction(ACTION_STOP)
    }
}
