package com.sleepalarm.wear.alarm

import com.sleepalarm.wear.data.SleepAlarmStore
import com.sleepalarm.wear.domain.AlarmStatus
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

        sleepMonitorManager.unregisterSleepListener()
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
                    store.resetToIdle()
                } else if (!fallbackInstant.isAfter(now)) {
                    alarmScheduler.cancelPreAlarm()
                    alarmScheduler.cancelSmartWakeWindow()
                    sleepMonitorManager.unregisterSleepListener()
                    alarmScheduler.triggerAlarmImmediately()
                } else {
                    alarmScheduler.scheduleAlarm(fallbackInstant)
                    scheduleOrCancelPreAlarm(fallbackInstant)
                    scheduleOrCancelSmartWakeWindow(fallbackInstant, currentState)
                    sleepMonitorManager.registerSleepListener()
                }
                surfaceUpdater.requestUpdate()
            }

            AlarmStatus.SLEEP_DETECTED -> {
                val finalWakeUp = currentState.finalWakeUpInstant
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
