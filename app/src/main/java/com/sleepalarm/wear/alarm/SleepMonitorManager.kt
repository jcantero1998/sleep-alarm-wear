package com.sleepalarm.wear.alarm

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.health.services.client.HealthServices
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.PassiveListenerConfig
import androidx.health.services.client.data.UserActivityState
import com.sleepalarm.wear.service.SleepDetectionService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withTimeout

class SleepMonitorManager(context: Context) : SleepMonitoring {
    private val appContext = context.applicationContext
    private val passiveMonitoringClient =
        HealthServices.getClient(appContext).passiveMonitoringClient

    override suspend fun registerSleepListener(): Result<String> = runCatching {
        val includeHeartRate = canRequestBackgroundHeartRate()
        if (includeHeartRate) {
            val withHrConfig = PassiveListenerConfig.builder()
                .setShouldUserActivityInfoBeRequested(true)
                .setDataTypes(setOf(DataType.HEART_RATE_BPM))
                .build()
            try {
                passiveMonitoringClient
                    .setPassiveListenerServiceAsync(SleepDetectionService::class.java, withHrConfig)
                    .await()
                return@runCatching MODE_WITH_HR
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo registrar HEART_RATE_BPM pasivo; usando solo UserActivityInfo", error)
            }
        }

        val config = PassiveListenerConfig.builder()
            .setShouldUserActivityInfoBeRequested(true)
            .build()
        passiveMonitoringClient
            .setPassiveListenerServiceAsync(SleepDetectionService::class.java, config)
            .await()
        MODE_ACTIVITY_ONLY
    }.onFailure { error ->
        if (error is CancellationException) throw error
        Log.w(TAG, "No se pudo registrar PassiveListenerService", error)
    }

    override suspend fun unregisterSleepListener() {
        try {
            withTimeout(IPC_TIMEOUT_MS) {
                passiveMonitoringClient.clearPassiveListenerServiceAsync().await()
            }
        } catch (error: CancellationException) {
            if (error !is kotlinx.coroutines.TimeoutCancellationException) throw error
            Log.w(TAG, "Timeout al desregistrar PassiveListenerService", error)
        } catch (error: Exception) {
            Log.w(TAG, "Error al desregistrar PassiveListenerService", error)
        }
    }

    override suspend fun isSleepDetectionSupported(): Boolean = try {
        val capabilities = passiveMonitoringClient.getCapabilitiesAsync().await()
        UserActivityState.USER_ACTIVITY_ASLEEP in capabilities.supportedUserActivityStates
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Log.w(TAG, "No se pudieron consultar las capacidades de Health Services", error)
        false
    }

    override suspend fun flushPassiveData(): Result<Unit> = runCatching {
        withTimeout(IPC_TIMEOUT_MS) {
            passiveMonitoringClient.flushAsync().await()
        }
        Unit
    }.onFailure { error ->
        if (error is CancellationException) throw error
        Log.w(TAG, "Error al hacer flush en Health Services", error)
    }

    override suspend fun getSupportedUserActivityStates(): Result<List<String>> = runCatching {
        val capabilities = passiveMonitoringClient.getCapabilitiesAsync().await()
        capabilities.supportedUserActivityStates
            .map { state -> state.name }
            .sorted()
    }.onFailure { error ->
        if (error is CancellationException) throw error
        Log.w(TAG, "No se pudieron obtener los estados soportados", error)
    }

    private suspend fun canRequestBackgroundHeartRate(): Boolean {
        val hasFgHr = if (Build.VERSION.SDK_INT >= 36) {
            hasPermission(PERMISSION_READ_HEART_RATE)
        } else {
            hasPermission(Manifest.permission.BODY_SENSORS)
        }
        val hasBgHr = if (Build.VERSION.SDK_INT >= 36) {
            hasPermission(PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(Manifest.permission.BODY_SENSORS_BACKGROUND)
        } else {
            true
        }
        if (!hasFgHr || !hasBgHr) return false
        return try {
            val capabilities = passiveMonitoringClient.getCapabilitiesAsync().await()
            DataType.HEART_RATE_BPM in capabilities.supportedDataTypesPassiveMonitoring
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val TAG = "SleepMonitorManager"
        const val IPC_TIMEOUT_MS = 5_000L
        const val MODE_WITH_HR = "with_hr"
        const val MODE_ACTIVITY_ONLY = "activity_only"
        const val PERMISSION_READ_HEART_RATE = "android.permission.health.READ_HEART_RATE"
        const val PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND =
            "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
    }
}
