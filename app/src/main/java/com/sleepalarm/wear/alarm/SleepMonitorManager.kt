package com.sleepalarm.wear.alarm

import android.content.Context
import android.util.Log
import androidx.health.services.client.HealthServices
import androidx.health.services.client.data.PassiveListenerConfig
import androidx.health.services.client.data.UserActivityState
import com.sleepalarm.wear.service.SleepDetectionService
import kotlinx.coroutines.guava.await

class SleepMonitorManager(context: Context) : SleepMonitoring {
    private val passiveMonitoringClient =
        HealthServices.getClient(context.applicationContext).passiveMonitoringClient

    override suspend fun registerSleepListener(): Result<Unit> = runCatching {
        val config = PassiveListenerConfig.builder()
            .setShouldUserActivityInfoBeRequested(true)
            .build()
        passiveMonitoringClient
            .setPassiveListenerServiceAsync(SleepDetectionService::class.java, config)
            .await()
        Unit
    }.onFailure { error ->
        Log.w(TAG, "No se pudo registrar PassiveListenerService", error)
    }

    override suspend fun unregisterSleepListener() {
        try {
            passiveMonitoringClient.clearPassiveListenerServiceAsync().await()
        } catch (error: Exception) {
            Log.w(TAG, "Error al desregistrar PassiveListenerService", error)
        }
    }

    override suspend fun isSleepDetectionSupported(): Boolean = try {
        val capabilities = passiveMonitoringClient.getCapabilitiesAsync().await()
        UserActivityState.USER_ACTIVITY_ASLEEP in capabilities.supportedUserActivityStates
    } catch (error: Exception) {
        Log.w(TAG, "No se pudieron consultar las capacidades de Health Services", error)
        false
    }

    override suspend fun flushPassiveData(): Result<Unit> = runCatching {
        passiveMonitoringClient.flushAsync().await()
        Unit
    }.onFailure { error ->
        Log.w(TAG, "Error al hacer flush en Health Services", error)
    }

    override suspend fun getSupportedUserActivityStates(): Result<List<String>> = runCatching {
        val capabilities = passiveMonitoringClient.getCapabilitiesAsync().await()
        capabilities.supportedUserActivityStates
            .map { state -> state.name }
            .sorted()
    }.onFailure { error ->
        Log.w(TAG, "No se pudieron obtener los estados soportados", error)
    }

    private companion object {
        const val TAG = "SleepMonitorManager"
    }
}
