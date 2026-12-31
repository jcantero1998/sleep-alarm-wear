package com.sleepalarm.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.TimeText
import com.sleepalarm.wear.R
import com.sleepalarm.wear.domain.AlarmStatus
import com.sleepalarm.wear.ui.screens.ArmedScreen
import com.sleepalarm.wear.ui.screens.DurationPickerScreen
import com.sleepalarm.wear.ui.screens.FallbackTimePickerScreen
import com.sleepalarm.wear.ui.screens.HistoryScreen
import com.sleepalarm.wear.ui.screens.IdleScreen
import com.sleepalarm.wear.ui.screens.NapPickerScreen
import com.sleepalarm.wear.ui.screens.SensorDiagnosticsScreen
import com.sleepalarm.wear.ui.screens.SettingsScreen
import com.sleepalarm.wear.ui.screens.SleepDetectedScreen
import kotlinx.coroutines.delay
import java.time.Duration

private enum class ActiveOverlay {
    NONE,
    DURATION_PICKER,
    FALLBACK_PICKER,
    REMINDER_TIME_PICKER,
    NAP_PICKER,
    HISTORY,
    SETTINGS,
    DIAGNOSTICS
}

@Composable
fun SleepAlarmApp(
    viewModel: MainViewModel,
    isAmbient: Boolean,
    canUseFullScreenIntent: Boolean,
    onOpenFullScreenSettings: () -> Unit,
    onOpenTestAlarm: () -> Unit,
    onEnsurePermissionsAndRun: (() -> Unit) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val sensorDiagnostics by viewModel.sensorDiagnostics.collectAsStateWithLifecycle()
    val supportedActivityStates by viewModel.supportedActivityStates.collectAsStateWithLifecycle()
    val isIgnoringBatteryOptimizations by
        viewModel.isIgnoringBatteryOptimizations.collectAsStateWithLifecycle()
    val isSleepSupported by viewModel.isSleepDetectionSupported.collectAsStateWithLifecycle()
    val batteryStatus by viewModel.batteryStatus.collectAsStateWithLifecycle()
    val isAlarmVolumeMuted by viewModel.isAlarmVolumeMuted.collectAsStateWithLifecycle()
    val noticeMessageRes by viewModel.noticeMessageRes.collectAsStateWithLifecycle()
    val noticeMessage = noticeMessageRes?.let { stringResource(it) }

    var activeOverlay by remember { mutableStateOf(ActiveOverlay.NONE) }
    var remainingDuration by remember(state.finalWakeUpInstant) {
        mutableStateOf<Duration?>(
            state.finalWakeUpInstant?.let(viewModel::calculateRemainingUntil)
        )
    }

    LaunchedEffect(state.status, state.finalWakeUpInstant, isAmbient) {
        val target = state.finalWakeUpInstant
        if (state.status == AlarmStatus.SLEEP_DETECTED && target != null) {
            remainingDuration = viewModel.calculateRemainingUntil(target)
            if (!isAmbient) {
                while (true) {
                    delay(30_000L)
                    remainingDuration = viewModel.calculateRemainingUntil(target)
                }
            }
        } else {
            remainingDuration = null
        }
    }

    val showVolumeWarning = isAlarmVolumeMuted && !state.vibrateOnly
    val lowBatteryPercent = batteryStatus.levelPercent.takeIf { batteryStatus.isLowForSleep }

    val renderIdle: @Composable () -> Unit = {
        IdleScreen(
            state = state,
            preview = viewModel.computeSleepNowPreview(state),
            noticeMessage = noticeMessage,
            canUseFullScreenIntent = canUseFullScreenIntent,
            isSleepDetectionSupported = isSleepSupported,
            lowBatteryPercent = lowBatteryPercent,
            isAlarmVolumeMuted = showVolumeWarning,
            onSelectProfile = viewModel::selectProfile,
            onEditDuration = { activeOverlay = ActiveOverlay.DURATION_PICKER },
            onEditFallback = { activeOverlay = ActiveOverlay.FALLBACK_PICKER },
            onOpenNapPicker = { activeOverlay = ActiveOverlay.NAP_PICKER },
            onOpenFullScreenSettings = onOpenFullScreenSettings,
            onOpenAlarmVolume = viewModel::openAlarmVolumeSlider,
            onOpenHistory = { activeOverlay = ActiveOverlay.HISTORY },
            onOpenSettings = { activeOverlay = ActiveOverlay.SETTINGS },
            onArmAlarm = { onEnsurePermissionsAndRun(viewModel::armAlarm) }
        )
    }

    val renderSettings: @Composable () -> Unit = {
        SettingsScreen(
            state = state,
            onCycleSnooze = viewModel::cycleSnoozeMinutes,
            onCycleVibration = viewModel::cycleVibrationPattern,
            onCycleSmartWake = viewModel::cycleSmartWakeWindowMinutes,
            onToggleGentleWakeUp = viewModel::setGentleWakeUp,
            onToggleVibrateOnly = viewModel::setVibrateOnly,
            onToggleBedtimeReminder = viewModel::setBedtimeReminderEnabled,
            onEditReminderTime = { activeOverlay = ActiveOverlay.REMINDER_TIME_PICKER },
            onTestAlarmNow = {
                viewModel.triggerTestAlarmNow()
                onOpenTestAlarm()
            },
            onOpenDiagnostics = {
                viewModel.refreshDiagnostics()
                activeOverlay = ActiveOverlay.DIAGNOSTICS
            },
            onBack = { activeOverlay = ActiveOverlay.NONE }
        )
    }

    val showTimeText = !isAmbient && (
        activeOverlay == ActiveOverlay.NONE ||
            activeOverlay == ActiveOverlay.HISTORY ||
            activeOverlay == ActiveOverlay.SETTINGS ||
            activeOverlay == ActiveOverlay.DIAGNOSTICS
        )

    AppScaffold(
        timeText = {
            if (showTimeText) {
                TimeText()
            }
        }
    ) {
        if (activeOverlay != ActiveOverlay.NONE) {
            val backOverlay = if (
                activeOverlay == ActiveOverlay.REMINDER_TIME_PICKER ||
                activeOverlay == ActiveOverlay.DIAGNOSTICS
            ) {
                ActiveOverlay.SETTINGS
            } else {
                ActiveOverlay.NONE
            }

            key(activeOverlay) {
                BasicSwipeToDismissBox(
                    onDismissed = { activeOverlay = backOverlay },
                    backgroundKey = backOverlay,
                    contentKey = activeOverlay,
                    userSwipeEnabled = true
                ) { isBackground ->
                    if (isBackground) {
                        if (backOverlay == ActiveOverlay.SETTINGS) {
                            renderSettings()
                        } else {
                            renderIdle()
                        }
                    } else {
                        when (activeOverlay) {
                            ActiveOverlay.DURATION_PICKER -> DurationPickerScreen(
                                initialMinutes = state.targetDurationMinutes,
                                onConfirm = { minutes ->
                                    viewModel.setTargetDurationMinutes(minutes)
                                    activeOverlay = ActiveOverlay.NONE
                                },
                                onDismiss = { activeOverlay = ActiveOverlay.NONE }
                            )

                            ActiveOverlay.FALLBACK_PICKER -> FallbackTimePickerScreen(
                                initialHour = state.fallbackHour,
                                initialMinute = state.fallbackMinute,
                                onConfirm = { hour, minute ->
                                    viewModel.setFallbackTime(hour, minute)
                                    activeOverlay = ActiveOverlay.NONE
                                },
                                onDismiss = { activeOverlay = ActiveOverlay.NONE }
                            )

                            ActiveOverlay.REMINDER_TIME_PICKER -> FallbackTimePickerScreen(
                                initialHour = state.bedtimeReminderHour,
                                initialMinute = state.bedtimeReminderMinute,
                                title = stringResource(R.string.bedtime_picker_title),
                                onConfirm = { hour, minute ->
                                    viewModel.setBedtimeReminderTime(hour, minute)
                                    activeOverlay = ActiveOverlay.SETTINGS
                                },
                                onDismiss = { activeOverlay = ActiveOverlay.SETTINGS }
                            )

                            ActiveOverlay.NAP_PICKER -> NapPickerScreen(
                                onSelectNap = { napMinutes ->
                                    activeOverlay = ActiveOverlay.NONE
                                    onEnsurePermissionsAndRun { viewModel.armNap(napMinutes) }
                                },
                                onBack = { activeOverlay = ActiveOverlay.NONE }
                            )

                            ActiveOverlay.HISTORY -> HistoryScreen(
                                entries = history,
                                averageSleptMinutes = viewModel.calculateAverageSleptMinutes(history),
                                onClearHistory = viewModel::clearHistory,
                                onBack = { activeOverlay = ActiveOverlay.NONE }
                            )

                            ActiveOverlay.SETTINGS -> renderSettings()

                            ActiveOverlay.DIAGNOSTICS -> SensorDiagnosticsScreen(
                                isSleepDetectionSupported = isSleepSupported,
                                supportedStates = supportedActivityStates,
                                isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                                events = sensorDiagnostics,
                                onForceFlush = viewModel::triggerManualFlush,
                                onClearLog = viewModel::clearSensorDiagnostics,
                                onBack = { activeOverlay = ActiveOverlay.SETTINGS }
                            )

                            ActiveOverlay.NONE -> Unit
                        }
                    }
                }
            }
        } else {
            when (state.status) {
                AlarmStatus.IDLE -> renderIdle()

                AlarmStatus.ARMED -> ArmedScreen(
                    state = state,
                    noticeMessage = noticeMessage,
                    isAmbient = isAmbient,
                    lowBatteryPercent = lowBatteryPercent,
                    isAlarmVolumeMuted = showVolumeWarning,
                    onCancel = viewModel::cancelAlarm,
                    onSimulateSleep = viewModel::simulateSleepDetected
                )

                AlarmStatus.SLEEP_DETECTED -> SleepDetectedScreen(
                    state = state,
                    isAmbient = isAmbient,
                    remainingDuration = remainingDuration,
                    onCancel = viewModel::cancelAlarm
                )
            }
        }
    }
}
