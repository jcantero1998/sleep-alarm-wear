package com.sleepalarm.wear.alarm

import com.sleepalarm.wear.data.SleepAlarmStore
import com.sleepalarm.wear.domain.AlarmStatus
import com.sleepalarm.wear.domain.SensorDiagnosticEvent
import com.sleepalarm.wear.domain.SleepAlarmState
import com.sleepalarm.wear.domain.SleepHistoryEntry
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
    private val surfaceUpdater: WearSurfaceUpdater = WearSurfaceUpdater.NoOp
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
        surfaceUpdater.requestUpdate()
        result.map { Unit }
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
        surfaceUpdater.requestUpdate()
        result.map { Unit }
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

    private suspend fun recordRegistrationDiagnostic(result: Result<String>) {
        store.recordSensorDiagnostic(
            SensorDiagnosticEvent(
                receivedAtEpochMillis = clock.instant().toEpochMilli(),
                eventType = if (result.isSuccess) "REGISTER_OK" else "REGISTER_ERR",
                detail = if (result.isSuccess) result.getOrNull() else result.exceptionOrNull()?.message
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
                    store.resetToIdle()
                } else if (!fallbackInstant.isAfter(now)) {
                    handleExpiredOnBoot(fallbackInstant, now)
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
                }
                surfaceUpdater.requestUpdate()
            }

            AlarmStatus.SLEEP_DETECTED -> {
                val finalWakeUp = currentState.finalWakeUpInstant
                alarmScheduler.cancelSleepFlush()
                if (finalWakeUp == null) {
                    alarmScheduler.cancelPreAlarm()
                    alarmScheduler.cancelSmartWakeWindow()
                    store.resetToIdle()
                } else if (!finalWakeUp.isAfter(now)) {
                    handleExpiredOnBoot(finalWakeUp, now)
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

    private suspend fun handleExpiredOnBoot(expiredTarget: Instant, now: Instant) {
        alarmScheduler.cancelPreAlarm()
        alarmScheduler.cancelSmartWakeWindow()
        alarmScheduler.cancelSleepFlush()
        sleepMonitorManager.unregisterSleepListener()
        if (Duration.between(expiredTarget, now) <= MAX_BOOT_TRIGGER_DELAY) {
            runCatching { alarmScheduler.triggerAlarmImmediately() }
                .onFailure { alarmScheduler.scheduleAlarm(now.plusSeconds(2)) }
        } else {
            alarmScheduler.cancelAlarm()
            store.resetToIdle()
        }
    }

    private companion object {
        val MAX_BOOT_TRIGGER_DELAY: Duration = Duration.ofMinutes(15)
    }
}
