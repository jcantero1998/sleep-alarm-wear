package com.sleepalarm.wear.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sleepalarm.wear.R
import com.sleepalarm.wear.alarm.BatteryStatus
import com.sleepalarm.wear.di.AppContainer
import com.sleepalarm.wear.domain.AlarmProfile
import com.sleepalarm.wear.domain.SensorDiagnosticEvent
import com.sleepalarm.wear.domain.SleepAlarmState
import com.sleepalarm.wear.domain.SleepHistoryEntry
import com.sleepalarm.wear.domain.WakeUpCalculation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

class MainViewModel(
    private val appContainer: AppContainer
) : ViewModel() {

    val uiState: StateFlow<SleepAlarmState> = appContainer.repository.state.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SleepAlarmState()
    )

    val history: StateFlow<List<SleepHistoryEntry>> = appContainer.repository.history.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val sensorDiagnostics: StateFlow<List<SensorDiagnosticEvent>> =
        appContainer.repository.sensorDiagnostics.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _supportedActivityStates = MutableStateFlow<List<String>>(emptyList())
    val supportedActivityStates: StateFlow<List<String>> = _supportedActivityStates.asStateFlow()

    private val _isIgnoringBatteryOptimizations = MutableStateFlow(false)
    val isIgnoringBatteryOptimizations: StateFlow<Boolean> =
        _isIgnoringBatteryOptimizations.asStateFlow()

    private val _isSleepDetectionSupported = MutableStateFlow<Boolean?>(null)
    val isSleepDetectionSupported: StateFlow<Boolean?> = _isSleepDetectionSupported.asStateFlow()

    private val _batteryStatus = MutableStateFlow(BatteryStatus.Unknown)
    val batteryStatus: StateFlow<BatteryStatus> = _batteryStatus.asStateFlow()

    private val _isAlarmVolumeMuted = MutableStateFlow(false)
    val isAlarmVolumeMuted: StateFlow<Boolean> = _isAlarmVolumeMuted.asStateFlow()

    private val _noticeMessageRes = MutableStateFlow<Int?>(null)
    val noticeMessageRes: StateFlow<Int?> = _noticeMessageRes.asStateFlow()

    init {
        refreshDeviceChecks()
        viewModelScope.launch {
            _isSleepDetectionSupported.value = appContainer.sleepMonitorManager.isSleepDetectionSupported()
        }
    }

    fun refreshDeviceChecks() {
        _batteryStatus.value = appContainer.batteryStatusProvider.getBatteryStatus()
        _isAlarmVolumeMuted.value = appContainer.alarmVolumeProvider.isAlarmVolumeMuted()
        _isIgnoringBatteryOptimizations.value =
            appContainer.batteryStatusProvider.isIgnoringBatteryOptimizations()
    }

    fun refreshDiagnostics() {
        refreshDeviceChecks()
        viewModelScope.launch {
            _supportedActivityStates.value = appContainer.sleepMonitorManager
                .getSupportedUserActivityStates()
                .getOrDefault(emptyList())
            _isSleepDetectionSupported.value =
                appContainer.sleepMonitorManager.isSleepDetectionSupported()
        }
    }

    fun triggerManualFlush() {
        viewModelScope.launch {
            appContainer.coordinator.triggerManualFlush()
        }
    }

    fun clearSensorDiagnostics() {
        viewModelScope.launch {
            appContainer.repository.clearSensorDiagnostics()
        }
    }

    fun openAlarmVolumeSlider() {
        appContainer.alarmVolumeProvider.showAlarmVolumeSlider()
    }

    fun computeSleepNowPreview(state: SleepAlarmState): WakeUpCalculation {
        val now = appContainer.clock.instant()
        val fallbackInstant = appContainer.calculator.calculateFallbackInstant(
            fallbackTime = state.fallbackTime,
            now = now
        )
        return appContainer.calculator.calculateWakeUp(
            sleepStart = now,
            targetDuration = state.targetDuration,
            fallbackInstant = fallbackInstant,
            now = now
        )
    }

    fun calculateRemainingUntil(target: Instant): Duration =
        appContainer.calculator.calculateRemainingUntil(target)

    fun calculateAverageSleptMinutes(entries: List<SleepHistoryEntry>): Int? =
        appContainer.calculator.calculateAverageSleptMinutes(entries)

    fun selectProfile(profile: AlarmProfile) {
        viewModelScope.launch {
            appContainer.repository.selectProfile(profile)
            appContainer.surfaceUpdater.requestUpdate()
        }
    }

    fun setTargetDurationMinutes(minutes: Int) {
        viewModelScope.launch {
            appContainer.repository.updateTargetDurationMinutes(minutes)
            appContainer.surfaceUpdater.requestUpdate()
        }
    }

    fun setFallbackTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            appContainer.repository.updateFallbackTime(hour, minute)
            appContainer.surfaceUpdater.requestUpdate()
        }
    }

    fun setVibrateOnly(enabled: Boolean) {
        viewModelScope.launch {
            appContainer.repository.updateVibrateOnly(enabled)
        }
    }

    fun setGentleWakeUp(enabled: Boolean) {
        viewModelScope.launch {
            appContainer.repository.updateGentleWakeUp(enabled)
        }
    }

    fun cycleSnoozeMinutes() {
        viewModelScope.launch {
            val current = uiState.value.snoozeMinutes
            val options = SleepAlarmState.SNOOZE_OPTIONS
            val nextIndex = (options.indexOf(current) + 1) % options.size
            appContainer.repository.updateSnoozeMinutes(options[nextIndex])
        }
    }

    fun cycleVibrationPattern() {
        viewModelScope.launch {
            val next = uiState.value.vibrationPattern.next()
            appContainer.repository.updateVibrationPattern(next)
        }
    }

    fun cycleSmartWakeWindowMinutes() {
        viewModelScope.launch {
            val current = uiState.value.smartWakeWindowMinutes
            val options = SleepAlarmState.SMART_WAKE_OPTIONS
            val nextIndex = (options.indexOf(current) + 1) % options.size
            appContainer.repository.updateSmartWakeWindowMinutes(options[nextIndex])
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            appContainer.repository.clearHistory()
        }
    }

    fun setBedtimeReminderEnabled(enabled: Boolean) {
        viewModelScope.launch {
            appContainer.coordinator.setBedtimeReminder(enabled)
        }
    }

    fun setBedtimeReminderTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            appContainer.coordinator.updateBedtimeReminderTime(hour, minute)
        }
    }

    fun armAlarm() {
        refreshDeviceChecks()
        viewModelScope.launch {
            _noticeMessageRes.value = null
            val result = appContainer.coordinator.armAlarm()
            if (result.isFailure) {
                _noticeMessageRes.value = R.string.notice_sensor_unavailable
            }
        }
    }

    fun armNap(napMinutes: Int) {
        refreshDeviceChecks()
        viewModelScope.launch {
            _noticeMessageRes.value = null
            val result = appContainer.coordinator.armNap(napMinutes)
            if (result.isFailure) {
                _noticeMessageRes.value = R.string.notice_sensor_unavailable
            }
        }
    }

    fun cancelAlarm() {
        viewModelScope.launch {
            _noticeMessageRes.value = null
            appContainer.coordinator.cancelAlarm()
        }
    }

    fun simulateSleepDetected() {
        viewModelScope.launch {
            val syntheticSleepStart = appContainer.clock.instant().minus(Duration.ofMinutes(10))
            appContainer.coordinator.onSleepDetected(
                sleepStart = syntheticSleepStart,
                allowBeforeArm = true
            )
        }
    }

    fun triggerTestAlarmNow() {
        appContainer.alarmScheduler.triggerAlarmImmediately()
    }

    fun showNotice(@StringRes messageRes: Int) {
        _noticeMessageRes.value = messageRes
    }

    class Factory(private val appContainer: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
                return MainViewModel(appContainer) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
