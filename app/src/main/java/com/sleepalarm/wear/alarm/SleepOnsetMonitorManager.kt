package com.sleepalarm.wear.alarm

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import com.sleepalarm.wear.service.SleepOnsetMonitoringService
import java.time.Instant

class SleepOnsetMonitorManager(context: Context) : SleepOnsetMonitoring {
    private val appContext = context.applicationContext

    override fun startMonitoring(deadline: Instant, isNapMode: Boolean): Boolean = try {
        ContextCompat.startForegroundService(
            appContext,
            SleepOnsetMonitoringService.createStartIntent(
                context = appContext,
                deadlineEpochMillis = deadline.toEpochMilli(),
                isNapMode = isNapMode
            )
        )
        true
    } catch (error: Exception) {
        Log.w(TAG, "No se pudo iniciar SleepOnsetMonitoringService", error)
        false
    }

    override fun stopMonitoring() {
        try {
            appContext.stopService(SleepOnsetMonitoringService.createStopIntent(appContext))
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo detener SleepOnsetMonitoringService", error)
        }
    }

    private companion object {
        const val TAG = "SleepOnsetMonitorMgr"
    }
}
