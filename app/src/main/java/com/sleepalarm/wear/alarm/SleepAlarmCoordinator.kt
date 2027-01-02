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

    suspend fun armAlarm(): Result<Unit> {
        val fallbackInstant = mutex.withLock {
            val currentState = store.getCurrentState()
            val now = clock.instant()
            val fallback = calculator.calculateFallbackInstant(currentState.fallbackTime, now)

            alarmScheduler.scheduleAlarm(fallback)
            scheduleOrCancelPreAlarm(fallback)
            scheduleOrCancelSmartWakeWindow(fallback, currentState.copy(isNapMode = false))
            store.saveArmed(fallback, now)
            surfaceUpdater.requestUpdate()
            fallback
        }
        return registerListenerAndScheduleFlush(fallbackInstant, isNapMode = false)
    }

    suspend fun armNap(
        napMinutes: Int,
        bufferMinutes: Int = SleepAlarmState.DEFAULT_NAP_BUFFER_MINUTES
    ): Result<Unit> {
        val fallbackInstant = mutex.withLock {
            val now = clock.instant()
            val fallback = calculator.calculateNapFallbackInstant(napMinutes, bufferMinutes, now)
            alarmScheduler.scheduleAlarm(fallback)
            scheduleOrCancelPreAlarm(fallback)
            alarmScheduler.cancelSmartWakeWindow()
            store.saveArmedNap(napMinutes, fallback, now)
            surfaceUpdater.requestUpdate()
            fallback
        }
        return registerListenerAndScheduleFlush(fallbackInstant, isNapMode = true)
    }

    private suspend fun registerListenerAndScheduleFlush(
        fallbackInstant: Instant,
        isNapMode: Boolean
    ): Result<Unit> {
        // Never hold mutex across Health Services IPC: Health Services can deliver a cached
        // ASLEEP callback before setPassiveListenerServiceAsync() completes, which would deadlock.
        val result = sleepMonitorManager.registerSleepListener()
        val shouldUnregisterAfter = mutex.withLock {
            recordRegistrationDiagnostic(result)
            val stillArmed = store.getCurrentState().status == AlarmStatus.ARMED
            if (result.isSuccess && stillArmed) {
                scheduleOrCancelSleepFlush(fallbackInstant, isNapMode = isNapMode)
                false
            } else {
                alarmScheduler.cancelSleepFlush()
                result.isSuccess && !stillArmed
            }
        }
        if (shouldUnregisterAfter) {
            sleepMonitorManager.unregisterSleepListener()
        }
        return if (result.isSuccess) {
            Result.success(Unit)
        } else {
            Result.failure(result.exceptionOrNull() ?: IllegalStateException("Registration failed"))
        }
    }

    suspend fun onSleepDetected(
        sleepStart: Instant,
        deferUnregister: Boolean = false,
        allowBeforeArm: Boolean = false
    ) {
        val didTransition = mutex.withLock {
            val currentState = store.getCurrentState()
            if (currentState.status != AlarmStatus.ARMED) {
                return@withLock false
            }

            val now = clock.instant()
            val armedAt = currentState.armedAtInstant
            val effectiveSleepStart = if (
                !allowBeforeArm &&
                armedAt != null &&
                sleepStart.isBefore(armedAt)
            ) {
                if (Duration.between(sleepStart, armedAt) > MAX_PRE_ARM_LOOKBACK) {
                    store.recordSensorDiagnostic(
                        SensorDiagnosticEvent(
                            receivedAtEpochMillis = now.toEpochMilli(),
                            eventType = "ASLEEP_STALE",
                            stateChangeEpochMillis = sleepStart.toEpochMilli()
                        )
                    )
                    return@withLock false
                }
                armedAt
            } else {
                sleepStart
            }

            val fallbackInstant = currentState.fallbackInstant
                ?: calculator.calculateFallbackInstant(currentState.fallbackTime)
            val calculation = calculator.calculateWakeUp(
                sleepStart = effectiveSleepStart,
                targetDuration = currentState.effectiveTargetDuration,
                fallbackInstant = fallbackInstant
            )

            val detectionDelayMinutes = Duration.between(effectiveSleepStart, now)
                .toMinutes()
                .coerceAtLeast(0)
                .toInt()

            // Persist and reschedule FIRST (100% local, zero Health Services IPC) so a slow or
            // deadlocked PassiveListenerService unregister can never prevent the alarm from updating.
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
            store.recordSensorDiagnostic(
                SensorDiagnosticEvent(
                    receivedAtEpochMillis = now.toEpochMilli(),
                    eventType = "ALARM_SET",
                    stateChangeEpochMillis = calculation.finalWakeUp.toEpochMilli(),
                    detail = if (calculation.isCappedByFallback) "capped_by_limit" else null
                )
            )
            surfaceUpdater.requestUpdate()
            true
        }

        if (didTransition && !deferUnregister) {
            sleepMonitorManager.unregisterSleepListener()
        }
    }

    suspend fun onPeriodicSleepFlush() {
        val armed = mutex.withLock {
            val currentState = store.getCurrentState()
            if (currentState.status != AlarmStatus.ARMED) {
                alarmScheduler.cancelSleepFlush()
                return@withLock false
            }
            true
        }
        if (!armed) return

        val flushResult = sleepMonitorManager.flushPassiveData()
        mutex.withLock {
            val currentState = store.getCurrentState()
            store.recordSensorDiagnostic(
                SensorDiagnosticEvent(
                    receivedAtEpochMillis = clock.instant().toEpochMilli(),
                    eventType = if (flushResult.isSuccess) "FLUSH_OK" else "FLUSH_ERR",
                    detail = flushResult.exceptionOrNull()?.message
                )
            )

            val fallbackInstant = currentState.fallbackInstant
            if (currentState.status == AlarmStatus.ARMED && fallbackInstant != null) {
                scheduleOrCancelSleepFlush(fallbackInstant, currentState.isNapMode)
            } else {
                alarmScheduler.cancelSleepFlush()
            }
        }
    }

    suspend fun triggerManualFlush(): Result<Unit> {
        val flushResult = sleepMonitorManager.flushPassiveData()
        mutex.withLock {
            store.recordSensorDiagnostic(
                SensorDiagnosticEvent(
                    receivedAtEpochMillis = clock.instant().toEpochMilli(),
                    eventType = if (flushResult.isSuccess) "MANUAL_FLUSH_OK" else "MANUAL_FLUSH_ERR",
                    detail = flushResult.exceptionOrNull()?.message
                )
            )
        }
        return flushResult
    }

    suspend fun onSmartWakeTriggered() = mutex.withLock {
        val currentState = store.getCurrentState()
        if (currentState.status == AlarmStatus.IDLE) {
            return@withLock
        }
        alarmScheduler.triggerAlarmImmediately()
    }

    suspend fun cancelAlarm() {
        mutex.withLock {
            alarmScheduler.cancelAlarm()
            alarmScheduler.cancelPreAlarm()
            alarmScheduler.cancelSmartWakeWindow()
            alarmScheduler.cancelSleepFlush()
            store.resetToIdle()
            surfaceUpdater.requestUpdate()
        }
        sleepMonitorManager.unregisterSleepListener()
    }

    suspend fun dismissRingingAlarm() {
        finishActiveAlarmSession()
    }

    suspend fun onAlarmAutoSilenced() {
        finishActiveAlarmSession()
    }

    private suspend fun finishActiveAlarmSession() {
        mutex.withLock {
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
            store.resetToIdle()
            surfaceUpdater.requestUpdate()
        }
        sleepMonitorManager.unregisterSleepListener()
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

    suspend fun restoreAfterBoot() {
        var registerRequest: Pair<Instant, Boolean>? = null
        var shouldUnregister = false

        mutex.withLock {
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
                        shouldUnregister = true
                    } else {
                        alarmScheduler.scheduleAlarm(fallbackInstant)
                        scheduleOrCancelPreAlarm(fallbackInstant)
                        scheduleOrCancelSmartWakeWindow(fallbackInstant, currentState)
                        registerRequest = fallbackInstant to currentState.isNapMode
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
                        shouldUnregister = true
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

        val pendingRegister = registerRequest
        if (pendingRegister != null) {
            @Suppress("UNUSED_VARIABLE")
            val ignored = registerListenerAndScheduleFlush(
                fallbackInstant = pendingRegister.first,
                isNapMode = pendingRegister.second
            )
        } else if (shouldUnregister) {
            sleepMonitorManager.unregisterSleepListener()
        }
    }

    private suspend fun handleExpiredOnBoot(expiredTarget: Instant, now: Instant) {
        alarmScheduler.cancelPreAlarm()
        alarmScheduler.cancelSmartWakeWindow()
        alarmScheduler.cancelSleepFlush()
        if (Duration.between(expiredTarget, now) <= MAX_BOOT_TRIGGER_DELAY) {
            try {
                alarmScheduler.triggerAlarmImmediately()
            } catch (_: Exception) {
                alarmScheduler.scheduleAlarm(now.plusSeconds(2))
            }
        } else {
            alarmScheduler.cancelAlarm()
            store.resetToIdle()
        }
    }

    private companion object {
        val MAX_BOOT_TRIGGER_DELAY: Duration = Duration.ofMinutes(15)
        val MAX_PRE_ARM_LOOKBACK: Duration = Duration.ofHours(2)
    }
}
