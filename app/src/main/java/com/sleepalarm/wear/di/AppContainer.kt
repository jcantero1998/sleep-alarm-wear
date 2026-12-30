package com.sleepalarm.wear.di

import android.content.Context
import com.sleepalarm.wear.alarm.AlarmRingingStateHolder
import com.sleepalarm.wear.alarm.AlarmScheduler
import com.sleepalarm.wear.alarm.AlarmVolumeProvider
import com.sleepalarm.wear.alarm.BatteryStatusProvider
import com.sleepalarm.wear.alarm.SleepAlarmCoordinator
import com.sleepalarm.wear.alarm.SleepMonitorManager
import com.sleepalarm.wear.alarm.SleepOnsetMonitorManager
import com.sleepalarm.wear.alarm.WearSurfaceUpdater
import com.sleepalarm.wear.alarm.WearTileAndComplicationUpdater
import com.sleepalarm.wear.data.SleepAlarmRepository
import com.sleepalarm.wear.domain.WakeUpTimeCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.time.Clock

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val clock: Clock = Clock.systemDefaultZone()
    val calculator: WakeUpTimeCalculator = WakeUpTimeCalculator(clock)
    val repository: SleepAlarmRepository = SleepAlarmRepository(appContext)
    val alarmScheduler: AlarmScheduler = AlarmScheduler(appContext)
    val sleepMonitorManager: SleepMonitorManager = SleepMonitorManager(appContext)
    val sleepOnsetMonitorManager: SleepOnsetMonitorManager = SleepOnsetMonitorManager(appContext)
    val batteryStatusProvider: BatteryStatusProvider = BatteryStatusProvider(appContext)
    val alarmVolumeProvider: AlarmVolumeProvider = AlarmVolumeProvider(appContext)
    val ringingStateHolder: AlarmRingingStateHolder = AlarmRingingStateHolder()
    val surfaceUpdater: WearSurfaceUpdater = WearTileAndComplicationUpdater(appContext)
    val coordinator: SleepAlarmCoordinator = SleepAlarmCoordinator(
        store = repository,
        alarmScheduler = alarmScheduler,
        sleepMonitorManager = sleepMonitorManager,
        calculator = calculator,
        clock = clock,
        surfaceUpdater = surfaceUpdater,
        sleepOnsetMonitor = sleepOnsetMonitorManager
    )
}
