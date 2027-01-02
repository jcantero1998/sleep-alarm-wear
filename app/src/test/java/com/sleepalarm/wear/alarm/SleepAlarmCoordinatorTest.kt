package com.sleepalarm.wear.alarm

import com.sleepalarm.wear.data.SleepAlarmStore
import com.sleepalarm.wear.domain.AlarmProfile
import com.sleepalarm.wear.domain.AlarmStatus
import com.sleepalarm.wear.domain.SensorDiagnosticEvent
import com.sleepalarm.wear.domain.SleepAlarmState
import com.sleepalarm.wear.domain.SleepHistoryEntry
import com.sleepalarm.wear.domain.VibrationPattern
import com.sleepalarm.wear.domain.WakeUpTimeCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class SleepAlarmCoordinatorTest {

    private val zoneId: ZoneId = ZoneId.of("Europe/Madrid")
    private val day1: LocalDate = LocalDate.of(2026, 12, 28)
    private val day2: LocalDate = day1.plusDays(1)

    private fun instantAt(date: LocalDate, time: LocalTime): Instant =
        ZonedDateTime.of(date, time, zoneId).toInstant()

    private fun buildFixture(now: Instant, initialState: SleepAlarmState = SleepAlarmState()): Fixture {
        val store = FakeSleepAlarmStore(initialState)
        val scheduler = FakeAlarmScheduler()
        val monitor = FakeSleepMonitor()
        val updater = FakeSurfaceUpdater()
        val clock = Clock.fixed(now, zoneId)
        val coordinator = SleepAlarmCoordinator(
            store = store,
            alarmScheduler = scheduler,
            sleepMonitorManager = monitor,
            calculator = WakeUpTimeCalculator(clock),
            clock = clock,
            surfaceUpdater = updater
        )
        return Fixture(coordinator, store, scheduler, monitor, updater)
    }

    @Test
    fun armAlarm_schedulesFallbackSavesArmedAndRegistersListener() = runTest {
        val f = buildFixture(now = instantAt(day1, LocalTime.of(23, 30)))

        val result = f.coordinator.armAlarm()

        assertTrue(result.isSuccess)
        val expectedFallback = instantAt(day2, LocalTime.of(7, 30))
        assertEquals(listOf(expectedFallback), f.scheduler.scheduled)
        assertEquals(AlarmStatus.ARMED, f.store.current.status)
        assertEquals(expectedFallback, f.store.current.fallbackInstant)
        assertEquals(1, f.monitor.registerCalls)
        assertEquals(1, f.updater.updateCalls)
    }

    @Test
    fun onSleepDetected_whenArmed_calculatesWakeUpUnregistersAndSchedules() = runTest {
        val fallback = instantAt(day2, LocalTime.of(8, 30))
        val f = buildFixture(
            now = instantAt(day1, LocalTime.of(23, 40)),
            initialState = SleepAlarmState(
                status = AlarmStatus.ARMED,
                targetDurationMinutes = 480,
                fallbackInstant = fallback
            )
        )
        val sleepStart = instantAt(day1, LocalTime.of(23, 0))

        f.coordinator.onSleepDetected(sleepStart)

        val expectedWake = instantAt(day2, LocalTime.of(7, 0))
        assertEquals(1, f.monitor.unregisterCalls)
        assertEquals(AlarmStatus.SLEEP_DETECTED, f.store.current.status)
        assertEquals(sleepStart, f.store.current.sleepStartInstant)
        assertEquals(expectedWake, f.store.current.finalWakeUpInstant)
        assertEquals(40, f.store.current.sleepDetectionDelayMinutes)
        assertEquals(listOf(expectedWake), f.scheduler.scheduled)
        assertEquals(1, f.updater.updateCalls)
    }

    @Test
    fun onSleepDetected_whenAlreadyDetected_ignoresMicroAwakening() = runTest {
        val originalStart = instantAt(day1, LocalTime.of(23, 0))
        val originalWake = instantAt(day2, LocalTime.of(7, 0))
        val f = buildFixture(
            now = instantAt(day2, LocalTime.of(3, 15)),
            initialState = SleepAlarmState(
                status = AlarmStatus.SLEEP_DETECTED,
                sleepStartInstant = originalStart,
                finalWakeUpInstant = originalWake
            )
        )

        f.coordinator.onSleepDetected(instantAt(day2, LocalTime.of(3, 10)))

        assertEquals(originalStart, f.store.current.sleepStartInstant)
        assertEquals(originalWake, f.store.current.finalWakeUpInstant)
        assertEquals(0, f.monitor.unregisterCalls)
        assertTrue(f.scheduler.scheduled.isEmpty())
    }

    @Test
    fun onSleepDetected_whenWakeUpInPast_triggersImmediately() = runTest {
        val fallback = instantAt(day2, LocalTime.of(8, 30))
        val f = buildFixture(
            now = instantAt(day2, LocalTime.of(7, 20)),
            initialState = SleepAlarmState(
                status = AlarmStatus.ARMED,
                targetDurationMinutes = 480,
                fallbackInstant = fallback
            )
        )

        f.coordinator.onSleepDetected(instantAt(day1, LocalTime.of(23, 0)))

        assertEquals(1, f.scheduler.immediateTriggers)
        assertTrue(f.scheduler.scheduled.isEmpty())
        assertEquals(AlarmStatus.SLEEP_DETECTED, f.store.current.status)
        assertEquals(1, f.monitor.unregisterCalls)
    }

    @Test
    fun cancelAlarm_cancelsAlarmUnregistersAndResetsIdle() = runTest {
        val f = buildFixture(
            now = instantAt(day1, LocalTime.of(23, 30)),
            initialState = SleepAlarmState(
                status = AlarmStatus.ARMED,
                fallbackInstant = instantAt(day2, LocalTime.of(8, 30))
            )
        )

        f.coordinator.cancelAlarm()

        assertEquals(1, f.scheduler.cancelCalls)
        assertEquals(1, f.monitor.unregisterCalls)
        assertEquals(AlarmStatus.IDLE, f.store.current.status)
        assertEquals(1, f.updater.updateCalls)
    }

    @Test
    fun dismissRingingAlarm_recordsHistoryAndResetsIdle() = runTest {
        val sleepStart = instantAt(day1, LocalTime.of(23, 0))
        val wakeUp = instantAt(day2, LocalTime.of(7, 0))
        val f = buildFixture(
            now = wakeUp,
            initialState = SleepAlarmState(
                status = AlarmStatus.SLEEP_DETECTED,
                sleepStartInstant = sleepStart,
                finalWakeUpInstant = wakeUp,
                sleepDetectionDelayMinutes = 25
            )
        )

        f.coordinator.dismissRingingAlarm()

        assertEquals(1, f.store.recordedHistory.size)
        val entry = f.store.recordedHistory.first()
        assertEquals(sleepStart.toEpochMilli(), entry.sleepStartEpochMillis)
        assertEquals(wakeUp.toEpochMilli(), entry.wakeUpEpochMillis)
        assertEquals(480, entry.sleptMinutes)
        assertEquals(25, entry.detectionDelayMinutes)
        assertFalse(entry.wasFallback)
        assertEquals(AlarmStatus.IDLE, f.store.current.status)
        assertEquals(1, f.scheduler.cancelCalls)
    }

    @Test
    fun restoreAfterBoot_whenArmedInFuture_reschedulesAndReregisters() = runTest {
        val fallback = instantAt(day2, LocalTime.of(8, 30))
        val f = buildFixture(
            now = instantAt(day2, LocalTime.of(2, 0)),
            initialState = SleepAlarmState(
                status = AlarmStatus.ARMED,
                fallbackInstant = fallback
            )
        )

        f.coordinator.restoreAfterBoot()

        assertEquals(listOf(fallback), f.scheduler.scheduled)
        assertEquals(1, f.monitor.registerCalls)
        assertEquals(0, f.scheduler.immediateTriggers)
    }

    @Test
    fun restoreAfterBoot_whenSleepDetectedInFuture_reschedulesWithoutSensor() = runTest {
        val wakeUp = instantAt(day2, LocalTime.of(7, 0))
        val f = buildFixture(
            now = instantAt(day2, LocalTime.of(3, 0)),
            initialState = SleepAlarmState(
                status = AlarmStatus.SLEEP_DETECTED,
                sleepStartInstant = instantAt(day1, LocalTime.of(23, 0)),
                finalWakeUpInstant = wakeUp
            )
        )

        f.coordinator.restoreAfterBoot()

        assertEquals(listOf(wakeUp), f.scheduler.scheduled)
        assertEquals(0, f.monitor.registerCalls)
        assertEquals(0, f.scheduler.immediateTriggers)
    }

    @Test
    fun restoreAfterBoot_whenPastDue_triggersImmediately() = runTest {
        val wakeUp = instantAt(day2, LocalTime.of(7, 0))
        val f = buildFixture(
            now = instantAt(day2, LocalTime.of(7, 10)),
            initialState = SleepAlarmState(
                status = AlarmStatus.SLEEP_DETECTED,
                sleepStartInstant = instantAt(day1, LocalTime.of(23, 0)),
                finalWakeUpInstant = wakeUp
            )
        )

        f.coordinator.restoreAfterBoot()

        assertEquals(1, f.scheduler.immediateTriggers)
        assertTrue(f.scheduler.scheduled.isEmpty())
    }

    @Test
    fun restoreAfterBoot_whenExpiredLongAgo_resetsIdleWithoutRinging() = runTest {
        val wakeUp = instantAt(day2, LocalTime.of(7, 0))
        val f = buildFixture(
            now = instantAt(day2, LocalTime.of(9, 30)),
            initialState = SleepAlarmState(
                status = AlarmStatus.SLEEP_DETECTED,
                sleepStartInstant = instantAt(day1, LocalTime.of(23, 0)),
                finalWakeUpInstant = wakeUp
            )
        )

        f.coordinator.restoreAfterBoot()

        assertEquals(0, f.scheduler.immediateTriggers)
        assertTrue(f.scheduler.scheduled.isEmpty())
        assertEquals(AlarmStatus.IDLE, f.store.current.status)
        assertEquals(1, f.scheduler.cancelCalls)
        assertEquals(1, f.monitor.unregisterCalls)
    }

    @Test
    fun armNap_schedulesNapFallbackAndUsesNapDurationWithoutOverwritingNightlyTarget() = runTest {
        val f = buildFixture(
            now = instantAt(day1, LocalTime.of(15, 0)),
            initialState = SleepAlarmState(targetDurationMinutes = 480)
        )

        f.coordinator.armNap(napMinutes = 20, bufferMinutes = 30)

        assertEquals(listOf(instantAt(day1, LocalTime.of(15, 50))), f.scheduler.scheduled)
        assertTrue(f.store.current.isNapMode)
        assertEquals(480, f.store.current.targetDurationMinutes)
        assertEquals(20, f.store.current.activeTargetDurationMinutes)

        f.coordinator.onSleepDetected(instantAt(day1, LocalTime.of(15, 10)))

        assertEquals(instantAt(day1, LocalTime.of(15, 30)), f.store.current.finalWakeUpInstant)
    }

    @Test
    fun snoozeRingingAlarm_usesConfiguredSnoozeMinutes() = runTest {
        val now = instantAt(day2, LocalTime.of(7, 0))
        val f = buildFixture(
            now = now,
            initialState = SleepAlarmState(
                status = AlarmStatus.SLEEP_DETECTED,
                snoozeMinutes = 10
            )
        )

        f.coordinator.snoozeRingingAlarm()

        assertEquals(listOf(instantAt(day2, LocalTime.of(7, 10))), f.scheduler.scheduled)
        assertEquals(instantAt(day2, LocalTime.of(7, 10)), f.store.current.finalWakeUpInstant)
    }

    @Test
    fun restoreAfterBoot_reschedulesBedtimeReminderWhenEnabled() = runTest {
        val f = buildFixture(
            now = instantAt(day1, LocalTime.of(12, 0)),
            initialState = SleepAlarmState(
                status = AlarmStatus.IDLE,
                bedtimeReminderEnabled = true,
                bedtimeReminderHour = 22,
                bedtimeReminderMinute = 30
            )
        )

        f.coordinator.restoreAfterBoot()

        assertEquals(
            listOf(instantAt(day1, LocalTime.of(22, 30))),
            f.scheduler.bedtimeReminders
        )
    }

    @Test
    fun armAlarm_schedulesPreAlarm30MinutesBeforeFallback() = runTest {
        val f = buildFixture(now = instantAt(day1, LocalTime.of(23, 0)))

        f.coordinator.armAlarm()

        assertEquals(
            listOf(instantAt(day2, LocalTime.of(7, 0))),
            f.scheduler.preAlarms
        )
    }

    @Test
    fun snoozeRingingAlarm_cancelsPreAlarmWhenWithin30Minutes() = runTest {
        val f = buildFixture(
            now = instantAt(day2, LocalTime.of(7, 0)),
            initialState = SleepAlarmState(
                status = AlarmStatus.SLEEP_DETECTED,
                snoozeMinutes = 10
            )
        )

        f.coordinator.snoozeRingingAlarm()

        assertTrue(f.scheduler.preAlarms.isEmpty())
        assertEquals(1, f.scheduler.cancelPreAlarmCalls)
    }

    @Test
    fun cancelAlarm_cancelsPreAlarm() = runTest {
        val f = buildFixture(
            now = instantAt(day1, LocalTime.of(23, 30)),
            initialState = SleepAlarmState(
                status = AlarmStatus.ARMED,
                fallbackInstant = instantAt(day2, LocalTime.of(7, 30))
            )
        )

        f.coordinator.cancelAlarm()

        assertEquals(1, f.scheduler.cancelCalls)
        assertEquals(1, f.scheduler.cancelPreAlarmCalls)
    }

    @Test
    fun armAlarm_whenSmartWakeDisabledByDefault_doesNotScheduleSmartWake() = runTest {
        val f = buildFixture(now = instantAt(day1, LocalTime.of(23, 0)))

        f.coordinator.armAlarm()

        assertTrue(f.scheduler.smartWakeWindows.isEmpty())
        assertEquals(1, f.scheduler.cancelSmartWakeCalls)
    }

    @Test
    fun smartWakeWindow_scheduledOnArmUpdatedOnSleepDetectedRestoredAndCancelled() = runTest {
        val f = buildFixture(
            now = instantAt(day1, LocalTime.of(23, 0)),
            initialState = SleepAlarmState(
                targetDurationMinutes = 480,
                smartWakeWindowMinutes = 20
            )
        )

        f.coordinator.armAlarm()
        val fallback = instantAt(day2, LocalTime.of(7, 30))
        assertEquals(listOf(instantAt(day2, LocalTime.of(7, 10)) to fallback), f.scheduler.smartWakeWindows)

        val sleepStart = instantAt(day1, LocalTime.of(23, 0))
        f.coordinator.onSleepDetected(sleepStart)
        val wakeUp = instantAt(day2, LocalTime.of(7, 0))
        assertEquals(instantAt(day2, LocalTime.of(6, 40)) to wakeUp, f.scheduler.smartWakeWindows.last())

        f.coordinator.restoreAfterBoot()
        assertEquals(3, f.scheduler.smartWakeWindows.size)
        assertEquals(instantAt(day2, LocalTime.of(6, 40)) to wakeUp, f.scheduler.smartWakeWindows.last())

        f.coordinator.cancelAlarm()
        assertTrue(f.scheduler.cancelSmartWakeCalls >= 1)
    }

    @Test
    fun armNap_andSnooze_cancelSmartWakeWindow() = runTest {
        val f = buildFixture(
            now = instantAt(day1, LocalTime.of(15, 0)),
            initialState = SleepAlarmState(smartWakeWindowMinutes = 20)
        )

        f.coordinator.armNap(napMinutes = 30)
        assertEquals(1, f.scheduler.cancelSmartWakeCalls)
        assertTrue(f.scheduler.smartWakeWindows.isEmpty())

        f.coordinator.snoozeRingingAlarm()
        assertEquals(2, f.scheduler.cancelSmartWakeCalls)
    }

    @Test
    fun onSmartWakeTriggered_triggersOnlyWhenAlarmActive() = runTest {
        val idleFixture = buildFixture(
            now = instantAt(day2, LocalTime.of(6, 45)),
            initialState = SleepAlarmState(status = AlarmStatus.IDLE, smartWakeWindowMinutes = 20)
        )
        idleFixture.coordinator.onSmartWakeTriggered()
        assertEquals(0, idleFixture.scheduler.immediateTriggers)

        val activeFixture = buildFixture(
            now = instantAt(day2, LocalTime.of(6, 45)),
            initialState = SleepAlarmState(
                status = AlarmStatus.SLEEP_DETECTED,
                smartWakeWindowMinutes = 20,
                finalWakeUpInstant = instantAt(day2, LocalTime.of(7, 0))
            )
        )
        activeFixture.coordinator.onSmartWakeTriggered()
        assertEquals(1, activeFixture.scheduler.immediateTriggers)
    }

    @Test
    fun armAlarm_recordsRegisterOkAndSchedulesPeriodicFlush() = runTest {
        val f = buildFixture(now = instantAt(day1, LocalTime.of(23, 0)))

        f.coordinator.armAlarm()

        assertEquals(listOf(instantAt(day1, LocalTime.of(23, 30))), f.scheduler.sleepFlushes)
        assertEquals("REGISTER_OK", f.store.diagnostics.first().eventType)
        assertEquals("with_hr", f.store.diagnostics.first().detail)
    }

    @Test
    fun onPeriodicSleepFlush_whenArmed_flushesLogsAndReschedulesNext() = runTest {
        val fallback = instantAt(day2, LocalTime.of(8, 0))
        val f = buildFixture(
            now = instantAt(day1, LocalTime.of(23, 30)),
            initialState = SleepAlarmState(
                status = AlarmStatus.ARMED,
                fallbackInstant = fallback
            )
        )

        f.coordinator.onPeriodicSleepFlush()

        assertEquals(1, f.monitor.flushCalls)
        assertEquals("FLUSH_OK", f.store.diagnostics.first().eventType)
        assertEquals(listOf(instantAt(day2, LocalTime.of(0, 0))), f.scheduler.sleepFlushes)
    }

    @Test
    fun onPeriodicSleepFlush_whenNotArmed_cancelsFlushWithoutCallingSensor() = runTest {
        val f = buildFixture(
            now = instantAt(day2, LocalTime.of(2, 0)),
            initialState = SleepAlarmState(status = AlarmStatus.SLEEP_DETECTED)
        )

        f.coordinator.onPeriodicSleepFlush()

        assertEquals(0, f.monitor.flushCalls)
        assertEquals(1, f.scheduler.cancelSleepFlushCalls)
    }

    @Test
    fun onSleepDetected_andCancelAlarm_cancelSleepFlush() = runTest {
        val f = buildFixture(
            now = instantAt(day1, LocalTime.of(23, 30)),
            initialState = SleepAlarmState(
                status = AlarmStatus.ARMED,
                fallbackInstant = instantAt(day2, LocalTime.of(8, 0))
            )
        )

        f.coordinator.onSleepDetected(instantAt(day1, LocalTime.of(23, 15)))
        assertEquals(1, f.scheduler.cancelSleepFlushCalls)

        f.coordinator.cancelAlarm()
        assertEquals(2, f.scheduler.cancelSleepFlushCalls)
    }

    @Test
    fun restoreAfterBoot_whenArmedInFuture_reschedulesSleepFlush() = runTest {
        val f = buildFixture(
            now = instantAt(day2, LocalTime.of(1, 0)),
            initialState = SleepAlarmState(
                status = AlarmStatus.ARMED,
                fallbackInstant = instantAt(day2, LocalTime.of(8, 0))
            )
        )

        f.coordinator.restoreAfterBoot()

        assertEquals(listOf(instantAt(day2, LocalTime.of(1, 30))), f.scheduler.sleepFlushes)
        assertEquals("REGISTER_OK", f.store.diagnostics.first().eventType)
    }

    @Test
    fun onSleepDetected_withDeferUnregister_persistsSchedulesLogsAlarmSetWithoutBlockingOnUnregister() = runTest {
        val fallback = instantAt(day2, LocalTime.of(10, 0))
        val f = buildFixture(
            now = instantAt(day2, LocalTime.of(0, 36)),
            initialState = SleepAlarmState(
                status = AlarmStatus.ARMED,
                targetDurationMinutes = 480,
                fallbackInstant = fallback
            )
        )
        val sleepStart = instantAt(day2, LocalTime.of(0, 18))

        f.coordinator.onSleepDetected(sleepStart, deferUnregister = true)

        val expectedWake = instantAt(day2, LocalTime.of(8, 18))
        assertEquals(AlarmStatus.SLEEP_DETECTED, f.store.current.status)
        assertEquals(sleepStart, f.store.current.sleepStartInstant)
        assertEquals(expectedWake, f.store.current.finalWakeUpInstant)
        assertEquals(listOf(expectedWake), f.scheduler.scheduled)
        assertEquals(0, f.monitor.unregisterCalls)
        assertEquals("ALARM_SET", f.store.diagnostics.first().eventType)
        assertEquals(expectedWake.toEpochMilli(), f.store.diagnostics.first().stateChangeEpochMillis)
    }

    @Test
    fun onSleepDetected_persistsAndSchedulesBeforeUnregisterEvenIfUnregisterFails() = runTest {
        val fallback = instantAt(day2, LocalTime.of(10, 0))
        val f = buildFixture(
            now = instantAt(day2, LocalTime.of(0, 36)),
            initialState = SleepAlarmState(
                status = AlarmStatus.ARMED,
                targetDurationMinutes = 480,
                fallbackInstant = fallback
            )
        )
        val callOrder = mutableListOf<String>()
        f.monitor.onUnregister = {
            callOrder.add("unregister")
            assertEquals(AlarmStatus.SLEEP_DETECTED, f.store.current.status)
            assertEquals(1, f.scheduler.scheduled.size)
            throw RuntimeException("Simulated IPC failure")
        }

        val sleepStart = instantAt(day2, LocalTime.of(0, 18))
        try {
            f.coordinator.onSleepDetected(sleepStart)
        } catch (_: RuntimeException) {
        }

        val expectedWake = instantAt(day2, LocalTime.of(8, 18))
        assertEquals(listOf("unregister"), callOrder)
        assertEquals(AlarmStatus.SLEEP_DETECTED, f.store.current.status)
        assertEquals(expectedWake, f.store.current.finalWakeUpInstant)
        assertEquals(listOf(expectedWake), f.scheduler.scheduled)
        assertEquals("ALARM_SET", f.store.diagnostics.first().eventType)
    }

    @Test
    fun armAlarm_doesNotDeadlockWhenSleepEventArrivesDuringRegistration() = runTest {
        val f = buildFixture(
            now = instantAt(day2, LocalTime.of(0, 17)),
            initialState = SleepAlarmState(
                targetDurationMinutes = 480,
                fallbackHour = 10,
                fallbackMinute = 0
            )
        )
        val cachedSleepStart = instantAt(day2, LocalTime.of(0, 12))
        f.monitor.onRegister = {
            f.coordinator.onSleepDetected(cachedSleepStart, deferUnregister = true)
        }

        val result = f.coordinator.armAlarm()

        // cachedSleepStart (00:12) is slightly before armedAt (00:17), so effective start clamps to 00:17.
        val expectedWake = instantAt(day2, LocalTime.of(8, 17))
        assertTrue(result.isSuccess)
        assertEquals(AlarmStatus.SLEEP_DETECTED, f.store.current.status)
        assertEquals(instantAt(day2, LocalTime.of(0, 17)), f.store.current.sleepStartInstant)
        assertEquals(expectedWake, f.store.current.finalWakeUpInstant)
        assertEquals(expectedWake, f.scheduler.scheduled.last())
        assertEquals(1, f.monitor.unregisterCalls)
        assertTrue(f.scheduler.sleepFlushes.isEmpty())
        assertEquals("REGISTER_OK", f.store.diagnostics.first().eventType)
        assertTrue(f.store.diagnostics.any { it.eventType == "ALARM_SET" })
    }

    @Test
    fun onSleepDetected_whenStaleMoreThan2HoursBeforeArm_ignoresAndLogsAsleepStale() = runTest {
        val armedAt = instantAt(day2, LocalTime.of(0, 15))
        val fallback = instantAt(day2, LocalTime.of(9, 0))
        val f = buildFixture(
            now = armedAt,
            initialState = SleepAlarmState(
                status = AlarmStatus.ARMED,
                targetDurationMinutes = 480,
                fallbackInstant = fallback,
                armedAtInstant = armedAt
            )
        )

        f.coordinator.onSleepDetected(instantAt(day1, LocalTime.of(16, 0)))

        assertEquals(AlarmStatus.ARMED, f.store.current.status)
        assertEquals(0, f.scheduler.immediateTriggers)
        assertTrue(f.scheduler.scheduled.isEmpty())
        assertEquals(0, f.monitor.unregisterCalls)
        assertEquals("ASLEEP_STALE", f.store.diagnostics.first().eventType)
    }

    @Test
    fun onSleepDetected_whenSlightlyBeforeArm_clampsToArmedAtSoFullDurationIsSlept() = runTest {
        val armedAt = instantAt(day2, LocalTime.of(0, 15))
        val fallback = instantAt(day2, LocalTime.of(10, 0))
        val f = buildFixture(
            now = instantAt(day2, LocalTime.of(0, 30)),
            initialState = SleepAlarmState(
                status = AlarmStatus.ARMED,
                targetDurationMinutes = 480,
                fallbackInstant = fallback,
                armedAtInstant = armedAt
            )
        )

        f.coordinator.onSleepDetected(instantAt(day1, LocalTime.of(23, 55)))

        assertEquals(AlarmStatus.SLEEP_DETECTED, f.store.current.status)
        assertEquals(armedAt, f.store.current.sleepStartInstant)
        assertEquals(instantAt(day2, LocalTime.of(8, 15)), f.store.current.finalWakeUpInstant)
    }

    @Test
    fun triggerManualFlush_callsFlushAndRecordsDiagnostic() = runTest {
        val f = buildFixture(now = instantAt(day1, LocalTime.of(22, 0)))

        val result = f.coordinator.triggerManualFlush()

        assertTrue(result.isSuccess)
        assertEquals(1, f.monitor.flushCalls)
        assertEquals("MANUAL_FLUSH_OK", f.store.diagnostics.first().eventType)
    }

    private data class Fixture(
        val coordinator: SleepAlarmCoordinator,
        val store: FakeSleepAlarmStore,
        val scheduler: FakeAlarmScheduler,
        val monitor: FakeSleepMonitor,
        val updater: FakeSurfaceUpdater
    )

    private class FakeSleepAlarmStore(initial: SleepAlarmState) : SleepAlarmStore {
        private val stateFlow = MutableStateFlow(initial)
        private val historyFlow = MutableStateFlow<List<SleepHistoryEntry>>(emptyList())
        private val diagnosticsFlow = MutableStateFlow<List<SensorDiagnosticEvent>>(emptyList())
        val current: SleepAlarmState get() = stateFlow.value
        val recordedHistory: List<SleepHistoryEntry> get() = historyFlow.value
        val diagnostics: List<SensorDiagnosticEvent> get() = diagnosticsFlow.value

        override val state: Flow<SleepAlarmState> = stateFlow
        override val history: Flow<List<SleepHistoryEntry>> = historyFlow
        override val sensorDiagnostics: Flow<List<SensorDiagnosticEvent>> = diagnosticsFlow

        override suspend fun getCurrentState(): SleepAlarmState = stateFlow.value

        override suspend fun selectProfile(profile: AlarmProfile) {
            stateFlow.value = stateFlow.value.copy(activeProfile = profile)
        }

        override suspend fun updateTargetDurationMinutes(minutes: Int) {
            stateFlow.value = stateFlow.value.copy(targetDurationMinutes = minutes)
        }

        override suspend fun updateFallbackTime(hour: Int, minute: Int) {
            stateFlow.value = stateFlow.value.copy(fallbackHour = hour, fallbackMinute = minute)
        }

        override suspend fun updateVibrateOnly(enabled: Boolean) {
            stateFlow.value = stateFlow.value.copy(vibrateOnly = enabled)
        }

        override suspend fun updateGentleWakeUp(enabled: Boolean) {
            stateFlow.value = stateFlow.value.copy(gentleWakeUp = enabled)
        }

        override suspend fun updateVibrationPattern(pattern: VibrationPattern) {
            stateFlow.value = stateFlow.value.copy(vibrationPattern = pattern)
        }

        override suspend fun updateSnoozeMinutes(minutes: Int) {
            stateFlow.value = stateFlow.value.copy(snoozeMinutes = minutes)
        }

        override suspend fun updateBedtimeReminderEnabled(enabled: Boolean) {
            stateFlow.value = stateFlow.value.copy(bedtimeReminderEnabled = enabled)
        }

        override suspend fun updateBedtimeReminderTime(hour: Int, minute: Int) {
            stateFlow.value = stateFlow.value.copy(
                bedtimeReminderHour = hour,
                bedtimeReminderMinute = minute
            )
        }

        override suspend fun updateSmartWakeWindowMinutes(minutes: Int) {
            stateFlow.value = stateFlow.value.copy(smartWakeWindowMinutes = minutes)
        }

        override suspend fun saveArmed(fallbackInstant: Instant, armedAtInstant: Instant) {
            stateFlow.value = stateFlow.value.copy(
                status = AlarmStatus.ARMED,
                fallbackInstant = fallbackInstant,
                armedAtInstant = armedAtInstant,
                isNapMode = false,
                activeTargetDurationMinutes = null,
                sleepStartInstant = null,
                finalWakeUpInstant = null
            )
        }

        override suspend fun saveArmedNap(
            napMinutes: Int,
            fallbackInstant: Instant,
            armedAtInstant: Instant
        ) {
            stateFlow.value = stateFlow.value.copy(
                status = AlarmStatus.ARMED,
                fallbackInstant = fallbackInstant,
                armedAtInstant = armedAtInstant,
                isNapMode = true,
                activeTargetDurationMinutes = napMinutes,
                sleepStartInstant = null,
                finalWakeUpInstant = null
            )
        }

        override suspend fun saveSleepDetected(
            sleepStart: Instant,
            finalWakeUp: Instant,
            detectionDelayMinutes: Int?
        ) {
            stateFlow.value = stateFlow.value.copy(
                status = AlarmStatus.SLEEP_DETECTED,
                sleepStartInstant = sleepStart,
                finalWakeUpInstant = finalWakeUp,
                sleepDetectionDelayMinutes = detectionDelayMinutes
            )
        }

        override suspend fun saveSnoozed(snoozeWakeUp: Instant) {
            stateFlow.value = stateFlow.value.copy(
                status = AlarmStatus.SLEEP_DETECTED,
                finalWakeUpInstant = snoozeWakeUp
            )
        }

        override suspend fun resetToIdle() {
            stateFlow.value = stateFlow.value.copy(
                status = AlarmStatus.IDLE,
                fallbackInstant = null,
                armedAtInstant = null,
                sleepStartInstant = null,
                finalWakeUpInstant = null
            )
        }

        override suspend fun recordSleepSession(entry: SleepHistoryEntry) {
            historyFlow.value = listOf(entry) + historyFlow.value
        }

        override suspend fun clearHistory() {
            historyFlow.value = emptyList()
        }

        override suspend fun recordSensorDiagnostic(event: SensorDiagnosticEvent) {
            diagnosticsFlow.value = listOf(event) + diagnosticsFlow.value
        }

        override suspend fun clearSensorDiagnostics() {
            diagnosticsFlow.value = emptyList()
        }
    }

    private class FakeAlarmScheduler : AlarmScheduling {
        val scheduled = mutableListOf<Instant>()
        val preAlarms = mutableListOf<Instant>()
        val smartWakeWindows = mutableListOf<Pair<Instant, Instant>>()
        val sleepFlushes = mutableListOf<Instant>()
        val bedtimeReminders = mutableListOf<Instant>()
        var cancelCalls = 0
        var cancelPreAlarmCalls = 0
        var cancelSmartWakeCalls = 0
        var cancelSleepFlushCalls = 0
        var cancelReminderCalls = 0
        var immediateTriggers = 0

        override fun scheduleAlarm(triggerAt: Instant) {
            scheduled.add(triggerAt)
        }

        override fun cancelAlarm() {
            cancelCalls++
        }

        override fun triggerAlarmImmediately() {
            immediateTriggers++
        }

        override fun schedulePreAlarm(triggerAt: Instant) {
            preAlarms.add(triggerAt)
        }

        override fun cancelPreAlarm() {
            cancelPreAlarmCalls++
        }

        override fun scheduleSmartWakeWindow(windowStart: Instant, deadline: Instant) {
            smartWakeWindows.add(windowStart to deadline)
        }

        override fun cancelSmartWakeWindow() {
            cancelSmartWakeCalls++
        }

        override fun scheduleSleepFlush(triggerAt: Instant) {
            sleepFlushes.add(triggerAt)
        }

        override fun cancelSleepFlush() {
            cancelSleepFlushCalls++
        }

        override fun scheduleBedtimeReminder(triggerAt: Instant) {
            bedtimeReminders.add(triggerAt)
        }

        override fun cancelBedtimeReminder() {
            cancelReminderCalls++
        }
    }

    private class FakeSleepMonitor : SleepMonitoring {
        var registerCalls = 0
        var unregisterCalls = 0
        var flushCalls = 0
        var supported = true
        var supportedStates = listOf("USER_ACTIVITY_ASLEEP", "USER_ACTIVITY_PASSIVE")
        var registerMode = "with_hr"
        var onRegister: (suspend () -> Unit)? = null
        var onUnregister: (() -> Unit)? = null

        override suspend fun registerSleepListener(): Result<String> {
            registerCalls++
            onRegister?.invoke()
            return Result.success(registerMode)
        }

        override suspend fun unregisterSleepListener() {
            unregisterCalls++
            onUnregister?.invoke()
        }

        override suspend fun isSleepDetectionSupported(): Boolean = supported

        override suspend fun flushPassiveData(): Result<Unit> {
            flushCalls++
            return Result.success(Unit)
        }

        override suspend fun getSupportedUserActivityStates(): Result<List<String>> =
            Result.success(supportedStates)
    }

    private class FakeSurfaceUpdater : WearSurfaceUpdater {
        var updateCalls = 0
        override fun requestUpdate() {
            updateCalls++
        }
    }
}
