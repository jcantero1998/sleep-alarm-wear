package com.sleepalarm.wear.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListAnchorType
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import com.sleepalarm.wear.BuildConfig
import com.sleepalarm.wear.R
import com.sleepalarm.wear.domain.SleepAlarmState
import com.sleepalarm.wear.domain.VibrationPattern
import com.sleepalarm.wear.ui.TimeFormatters
import com.sleepalarm.wear.ui.components.BackPillButton
import com.sleepalarm.wear.ui.components.sleepAlarmSwitchColors
import com.sleepalarm.wear.ui.theme.AmbientGlowBackground

@Composable
fun SettingsScreen(
    state: SleepAlarmState,
    onCycleSnooze: () -> Unit,
    onCycleVibration: () -> Unit,
    onCycleSmartWake: () -> Unit,
    onToggleGentleWakeUp: (Boolean) -> Unit,
    onToggleVibrateOnly: (Boolean) -> Unit,
    onToggleBedtimeReminder: (Boolean) -> Unit,
    onEditReminderTime: () -> Unit,
    onTestAlarmNow: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val vibrationLabel = when (state.vibrationPattern) {
        VibrationPattern.GENTLE -> stringResource(R.string.vibration_gentle)
        VibrationPattern.STANDARD -> stringResource(R.string.vibration_standard)
        VibrationPattern.STRONG -> stringResource(R.string.vibration_strong)
    }

    AmbientGlowBackground(glowColor = Color(0x284359B8)) {
        ScreenScaffold(
            scrollState = listState,
            contentPadding = PaddingValues(
                top = 34.dp,
                start = 12.dp,
                end = 12.dp,
                bottom = 32.dp
            )
        ) { contentPadding ->
            ScalingLazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = contentPadding,
                anchorType = ScalingLazyListAnchorType.ItemStart,
                autoCentering = null,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center
                    )
                }

                item {
                    FilledTonalButton(
                        onClick = onCycleSnooze,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.secondary
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Snooze,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.setting_snooze_format, state.snoozeMinutes),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    )
                }

                item {
                    FilledTonalButton(
                        onClick = onCycleVibration,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.tertiary
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Vibration,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.setting_vibration_format, vibrationLabel),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }

                item {
                    val smartWakeEnabled = state.isSmartWakeEnabled
                    val smartWakeLabel = if (smartWakeEnabled) {
                        stringResource(R.string.setting_smart_wake_format, state.smartWakeWindowMinutes)
                    } else {
                        stringResource(R.string.setting_smart_wake_off)
                    }
                    FilledTonalButton(
                        onClick = onCycleSmartWake,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (smartWakeEnabled) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            contentColor = if (smartWakeEnabled) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            iconColor = MaterialTheme.colorScheme.primary
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(
                                text = smartWakeLabel,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }

                item {
                    SwitchButton(
                        checked = state.gentleWakeUp,
                        onCheckedChange = onToggleGentleWakeUp,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = sleepAlarmSwitchColors(),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.setting_gentle_wakeup),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }

                item {
                    SwitchButton(
                        checked = state.vibrateOnly,
                        onCheckedChange = onToggleVibrateOnly,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = sleepAlarmSwitchColors(),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Vibration,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.setting_vibrate_only),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }

                item {
                    SwitchButton(
                        checked = state.bedtimeReminderEnabled,
                        onCheckedChange = onToggleBedtimeReminder,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = sleepAlarmSwitchColors(
                            checkedContainer = MaterialTheme.colorScheme.secondaryContainer,
                            checkedContent = MaterialTheme.colorScheme.onSecondaryContainer,
                            checkedIcon = MaterialTheme.colorScheme.secondary
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsNone,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(
                                    R.string.setting_bedtime_reminder_format,
                                    TimeFormatters.formatLocalTime(state.bedtimeReminderTime)
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }

                if (state.bedtimeReminderEnabled) {
                    item {
                        CompactButton(
                            onClick = onEditReminderTime,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.secondary,
                                iconColor = MaterialTheme.colorScheme.secondary
                            ),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = TimeFormatters.formatLocalTime(state.bedtimeReminderTime),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                }

                item {
                    FilledTonalButton(
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.primary
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.MonitorHeart,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.setting_sensor_diagnostics),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }

                if (BuildConfig.DEBUG) {
                    item {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable(onClick = onTestAlarmNow)
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = stringResource(R.string.action_test_alarm),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item {
                    BackPillButton(onClick = onBack)
                }
            }
        }
    }
}
