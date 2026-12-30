package com.sleepalarm.wear.alarm

import com.sleepalarm.wear.data.SleepAlarmStore
import com.sleepalarm.wear.domain.AlarmStatus
import com.sleepalarm.wear.domain.SensorDiagnosticEvent
import com.sleepalarm.wear.domain.SleepAlarmState
import com.sleepalarm.wear.domain.SleepHistoryEntry
import com.sleepalarm.wear.domain.SleepOnsetDecision
import com.sleepalarm.wear.domain.WakeUpTimeCalculator
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Duration
import java.time.Instant

class SleepAlarmCoordinator(
    private val store: SleepAlarmStore,
    private val alarmScheduler: AlarmScheduling,
    private val sleepMonitorManager: SleepMonitoring,
    private val calculator: WakeUpTimeCalculator,
    private val clock: Clock,
    private val surfaceUpdater: WearSurfaceUpdater = WearSurfaceUpdater.NoOp,
    private val sleepOnsetMonitor: SleepOnsetMonitoring = SleepOnsetMonitoring.NoOp
) {
    private val mutex = Mutex()

    suspend fun armAlarm(): Result<Unit> = mutex.withLock {
        val currentState = store.getCurrentState()
        val fallbackInstant = calculator.calculateFallbackInstant(currentState.fallbackTime)

        alarmScheduler.scheduleAlarm(fallbackInstant)
        scheduleOrCancelPreAlarm(fallbackInstant)
        scheduleOrCancelSmartWakeWindow(fallbackInstant, currentState.copy(isNapMode = false))
        store.saveArmed(fallbackInstant)

        val result = sleepMonitorManager.registerSleepListener()
        recordRegistrationDiagnostic(result)
        if (result.isSuccess) {
            scheduleOrCancelSleepFlush(fallbackInstant, isNapMode = false)
        } else {
            alarmScheduler.cancelSleepFlush()
        }
        sleepOnsetMonitor.startMonitoring(fallbackInstant, isNapMode = false)
        surfaceUpdater.requestUpdate()
        result
    }

    suspend fun armNap(
        napMinutes: Int,
        bufferMinutes: Int = SleepAlarmState.DEFAULT_NAP_BUFFER_MINUTES
    ): Result<Unit> = mutex.withLock {
        val fallbackInstant = calculator.calculateNapFallbackInstant(napMinutes, bufferMinutes)
        alarmScheduler.scheduleAlarm(fallbackInstant)
        scheduleOrCancelPreAlarm(fallbackInstant)
        alarmScheduler.cancelSmartWakeWindow()
        store.saveArmedNap(napMinutes, fallbackInstant)

        val result = sleepMonitorManager.registerSleepListener()
        recordRegistrationDiagnostic(result)
        if (result.isSuccess) {
            scheduleOrCancelSleepFlush(fallbackInstant, isNapMode = true)
        } else {
            alarmScheduler.cancelSleepFlush()
        }
        sleepOnsetMonitor.startMonitoring(fallbackInstant, isNapMode = true)
        surfaceUpdater.requestUpdate()
        result
    }

    suspend fun onSleepDetected(sleepStart: Instant) = mutex.withLock {
        val currentState = store.getCurrentState()
        if (currentState.status != AlarmStatus.ARMED) {
            return@withLock
        }

        val fallbackInstant = currentState.fallbackInstant
            ?: calculator.calculateFallbackInstant(currentState.fallbackTime)
        val calculation = calculator.calculateWakeUp(
            sleepStart = sleepStart,
            targetDuration = currentState.effectiveTargetDuration,
            fallbackInstant = fallbackInstant
        )

        val now = clock.instant()
        val detectionDelayMinutes = Duration.between(sleepStart, now)
            .toMinutes()
            .coerceAtLeast(0)
            .toInt()

        sleepOnsetMonitor.stopMonitoring()
        sleepMonitorManager.unregisterSleepListener()
        alarmScheduler.cancelSleepFlush()
        store.saveSleepDetected(
            sleepStart = calculation.sleepStart,
            finalWakeUp = calculation.finalWakeUp,
            detectionDelayMinutes = detectionDelayMinutes
        )

        if (calculation.shouldTriggerImmediately) {
            alarmScheduler.cancelPreAlarm()
            alarmScheduler.cancelSmartWakeWindow()
            alarmScheduler.triggerAlarmImmediately()
        } else {
            alarmScheduler.scheduleAlarm(calculation.finalWakeUp)
            scheduleOrCancelPreAlarm(calculation.finalWakeUp)
            scheduleOrCancelSmartWakeWindow(calculation.finalWakeUp, currentState)
        }
        surfaceUpdater.requestUpdate()
    }

    suspend fun onOnWristSleepDetected(decision: SleepOnsetDecision) = mutex.withLock {
        val currentState = store.getCurrentState()
        if (currentState.status != AlarmStatus.ARMED) {
            sleepOnsetMonitor.stopMonitoring()
            return@withLock
        }

        val fallbackInstant = currentState.fallbackInstant
            ?: calculator.calculateFallbackInstant(currentState.fallbackTime)
        val calculation = calculator.calculateWakeUp(
            sleepStart = decision.sleepStart,
            targetDuration = currentState.effectiveTargetDuration,
            fallbackInstant = fallbackInstant
        )

        val now = clock.instant()
        val detectionDelayMinutes = Duration.between(decision.sleepStart, now)
            .toMinutes()
            .coerceAtLeast(0)
            .toInt()

        val detail = if (decision.baselineHrBpm != null && decision.confirmedHrBpm != null) {
            "base=${decision.baselineHrBpm}->${decision.confirmedHrBpm}bpm ${decision.stillMinutes}m"
        } else {
            "${decision.stillMinutes}m quietud"
        }
        store.recordSensorDiagnostic(
            SensorDiagnosticEvent(
                receivedAtEpochMillis = now.toEpochMilli(),
                eventType = decision.method,
                stateChangeEpochMillis = decision.sleepStart.toEpochMilli(),
                detail = detail
            )
        )

        // Stop on-wrist sensors and periodic flushes immediately to return to ~0% battery draw.
        // Keep PassiveListenerService registered passively until dismiss/cancel so diagnostics
        // can observe if Health Services ever emits USER_ACTIVITY_ASLEEP later in the night.
        sleepOnsetMonitor.stopMonitoring()
        alarmScheduler.cancelSleepFlush()
        store.saveSleepDetected(
            sleepStart = calculation.sleepStart,
            finalWakeUp = calculation.finalWakeUp,
            detectionDelayMinutes = detectionDelayMinutes
        )

        if (calculation.shouldTriggerImmediately) {
            alarmScheduler.cancelPreAlarm()
            alarmScheduler.cancelSmartWakeWindow()
            alarmScheduler.triggerAlarmImmediately()
        } else {
            alarmScheduler.scheduleAlarm(calculation.finalWakeUp)
            scheduleOrCancelPreAlarm(calculation.finalWakeUp)
            scheduleOrCancelSmartWakeWindow(calculation.finalWakeUp, currentState)
        }
        surfaceUpdater.requestUpdate()
    }

    suspend fun onPeriodicSleepFlush() = mutex.withLock {
        val currentState = store.getCurrentState()
        if (currentState.status != AlarmStatus.ARMED) {
            alarmScheduler.cancelSleepFlush()
            return@withLock
        }

        val flushResult = sleepMonitorManager.flushPassiveData()
        store.recordSensorDiagnostic(
            SensorDiagnosticEvent(
                receivedAtEpochMillis = clock.instant().toEpochMilli(),
                eventType = if (flushResult.isSuccess) "FLUSH_OK" else "FLUSH_ERR",
                detail = flushResult.exceptionOrNull()?.message
            )
        )

        val fallbackInstant = currentState.fallbackInstant
        if (fallbackInstant != null) {
            scheduleOrCancelSleepFlush(fallbackInstant, currentState.isNapMode)
        } else {
            alarmScheduler.cancelSleepFlush()
        }
    }

    suspend fun triggerManualFlush(): Result<Unit> = mutex.withLock {
        val flushResult = sleepMonitorManager.flushPassiveData()
        store.recordSensorDiagnostic(
            SensorDiagnosticEvent(
                receivedAtEpochMillis = clock.instant().toEpochMilli(),
                eventType = if (flushResult.isSuccess) "MANUAL_FLUSH_OK" else "MANUAL_FLUSH_ERR",
                detail = flushResult.exceptionOrNull()?.message
            )
        )
        flushResult
    }

    suspend fun onSmartWakeTriggered() = mutex.withLock {
        val currentState = store.getCurrentState()
        if (currentState.status == AlarmStatus.IDLE) {
            return@withLock
        }
        alarmScheduler.triggerAlarmImmediately()
    }

    suspend fun cancelAlarm() = mutex.withLock {
        alarmScheduler.cancelAlarm()
        alarmScheduler.cancelPreAlarm()
        alarmScheduler.cancelSmartWakeWindow()
        alarmScheduler.cancelSleepFlush()
        sleepOnsetMonitor.stopMonitoring()
        sleepMonitorManager.unregisterSleepListener()
        store.resetToIdle()
        surfaceUpdater.requestUpdate()
    }

    suspend fun dismissRingingAlarm() = mutex.withLock {
        finishActiveAlarmSession()
    }

    suspend fun onAlarmAutoSilenced() = mutex.withLock {
        finishActiveAlarmSession()
    }

    private suspend fun finishActiveAlarmSession() {
        val currentState = store.getCurrentState()
        if (currentState.status != AlarmStatus.IDLE) {
            val now = clock.instant()
            val sleepStart = currentState.sleepStartInstant
            val sleptMinutes = calculator.calculateSleptDuration(sleepStart, now)
                ?.toMinutes()
                ?.toInt()
            store.recordSleepSession(
                SleepHistoryEntry(
                    sleepStartEpochMillis = sleepStart?.toEpochMilli(),
                    wakeUpEpochMillis = now.toEpochMilli(),
                    sleptMinutes = sleptMinutes,
                    wasFallback = sleepStart == null,
                    detectionDelayMinutes = currentState.sleepDetectionDelayMinutes
                )
            )
        }
        alarmScheduler.cancelAlarm()
        alarmScheduler.cancelPreAlarm()
        alarmScheduler.cancelSmartWakeWindow()
        alarmScheduler.cancelSleepFlush()
        sleepOnsetMonitor.stopMonitoring()
        sleepMonitorManager.unregisterSleepListener()
        store.resetToIdle()
        surfaceUpdater.requestUpdate()
    }

    suspend fun snoozeRingingAlarm(duration: Duration? = null) = mutex.withLock {
        val resolvedDuration = duration
            ?: Duration.ofMinutes(store.getCurrentState().snoozeMinutes.toLong())
        val snoozeInstant = calculator.calculateSnoozeInstant(resolvedDuration)
        store.saveSnoozed(snoozeInstant)
        alarmScheduler.scheduleAlarm(snoozeInstant)
        scheduleOrCancelPreAlarm(snoozeInstant)
        alarmScheduler.cancelSmartWakeWindow()
        alarmScheduler.cancelSleepFlush()
        sleepOnsetMonitor.stopMonitoring()
        surfaceUpdater.requestUpdate()
    }

    suspend fun setBedtimeReminder(enabled: Boolean) = mutex.withLock {
        store.updateBedtimeReminderEnabled(enabled)
        scheduleNextBedtimeReminderInternal()
    }

    suspend fun updateBedtimeReminderTime(hour: Int, minute: Int) = mutex.withLock {
        store.updateBedtimeReminderTime(hour, minute)
        scheduleNextBedtimeReminderInternal()
    }

    suspend fun scheduleNextBedtimeReminderIfEnabled() = mutex.withLock {
        scheduleNextBedtimeReminderInternal()
    }

    private suspend fun scheduleNextBedtimeReminderInternal() {
        val state = store.getCurrentState()
        if (state.bedtimeReminderEnabled) {
            val nextTrigger = calculator.calculateFallbackInstant(state.bedtimeReminderTime)
            alarmScheduler.scheduleBedtimeReminder(nextTrigger)
        } else {
            alarmScheduler.cancelBedtimeReminder()
        }
    }

    private fun scheduleOrCancelPreAlarm(wakeUpInstant: Instant) {
        val preAlarm = calculator.calculatePreAlarmInstant(wakeUpInstant)
        if (preAlarm != null) {
            alarmScheduler.schedulePreAlarm(preAlarm)
        } else {
            alarmScheduler.cancelPreAlarm()
        }
    }

    private fun scheduleOrCancelSmartWakeWindow(wakeUpInstant: Instant, state: SleepAlarmState) {
        if (state.isNapMode || !state.isSmartWakeEnabled) {
            alarmScheduler.cancelSmartWakeWindow()
            return
        }
        val windowStart = calculator.calculateSmartWakeWindowStart(
            wakeUpInstant = wakeUpInstant,
            windowMinutes = state.smartWakeWindowMinutes
        )
        if (windowStart != null) {
            alarmScheduler.scheduleSmartWakeWindow(windowStart, wakeUpInstant)
        } else {
            alarmScheduler.cancelSmartWakeWindow()
        }
    }

    private suspend fun recordRegistrationDiagnostic(result: Result<Unit>) {
        store.recordSensorDiagnostic(
            SensorDiagnosticEvent(
                receivedAtEpochMillis = clock.instant().toEpochMilli(),
                eventType = if (result.isSuccess) "REGISTER_OK" else "REGISTER_ERR",
                detail = result.exceptionOrNull()?.message
            )
        )
    }

    private fun scheduleOrCancelSleepFlush(fallbackInstant: Instant, isNapMode: Boolean) {
        val nextFlush = calculator.calculateNextSleepFlushInstant(
            fallbackInstant = fallbackInstant,
            isNapMode = isNapMode
        )
        if (nextFlush != null) {
            alarmScheduler.scheduleSleepFlush(nextFlush)
        } else {
            alarmScheduler.cancelSleepFlush()
        }
    }

    suspend fun restoreAfterBoot() = mutex.withLock {
        val currentState = store.getCurrentState()
        val now = clock.instant()

        when (currentState.status) {
            AlarmStatus.IDLE -> Unit

            AlarmStatus.ARMED -> {
                val fallbackInstant = currentState.fallbackInstant
                if (fallbackInstant == null) {
                    alarmScheduler.cancelPreAlarm()
                    alarmScheduler.cancelSmartWakeWindow()
                    alarmScheduler.cancelSleepFlush()
                    sleepOnsetMonitor.stopMonitoring()
                    store.resetToIdle()
                } else if (!fallbackInstant.isAfter(now)) {
                    alarmScheduler.cancelPreAlarm()
                    alarmScheduler.cancelSmartWakeWindow()
                    alarmScheduler.cancelSleepFlush()
                    sleepOnsetMonitor.stopMonitoring()
                    sleepMonitorManager.unregisterSleepListener()
                    alarmScheduler.triggerAlarmImmediately()
                } else {
                    alarmScheduler.scheduleAlarm(fallbackInstant)
                    scheduleOrCancelPreAlarm(fallbackInstant)
                    scheduleOrCancelSmartWakeWindow(fallbackInstant, currentState)
                    val registerResult = sleepMonitorManager.registerSleepListener()
                    recordRegistrationDiagnostic(registerResult)
                    if (registerResult.isSuccess) {
                        scheduleOrCancelSleepFlush(fallbackInstant, currentState.isNapMode)
                    } else {
                        alarmScheduler.cancelSleepFlush()
                    }
                    sleepOnsetMonitor.startMonitoring(fallbackInstant, currentState.isNapMode)
                }
                surfaceUpdater.requestUpdate()
            }

            AlarmStatus.SLEEP_DETECTED -> {
                val finalWakeUp = currentState.finalWakeUpInstant
                alarmScheduler.cancelSleepFlush()
                sleepOnsetMonitor.stopMonitoring()
                if (finalWakeUp == null) {
                    alarmScheduler.cancelPreAlarm()
                    alarmScheduler.cancelSmartWakeWindow()
                    store.resetToIdle()
                } else if (!finalWakeUp.isAfter(now)) {
                    alarmScheduler.cancelPreAlarm()
                    alarmScheduler.cancelSmartWakeWindow()
                    alarmScheduler.triggerAlarmImmediately()
                } else {
                    alarmScheduler.scheduleAlarm(finalWakeUp)
                    scheduleOrCancelPreAlarm(finalWakeUp)
                    scheduleOrCancelSmartWakeWindow(finalWakeUp, currentState)
                }
                surfaceUpdater.requestUpdate()
            }
        }

        scheduleNextBedtimeReminderInternal()
    }
}
