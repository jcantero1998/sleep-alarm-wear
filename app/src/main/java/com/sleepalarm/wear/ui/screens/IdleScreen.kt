package com.sleepalarm.wear.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SensorsOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListAnchorType
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.sleepalarm.wear.R
import com.sleepalarm.wear.domain.AlarmProfile
import com.sleepalarm.wear.domain.SleepAlarmState
import com.sleepalarm.wear.domain.WakeUpCalculation
import com.sleepalarm.wear.ui.TimeFormatters
import com.sleepalarm.wear.ui.components.InfoBanner
import com.sleepalarm.wear.ui.theme.AmbientGlowBackground

@Composable
fun IdleScreen(
    state: SleepAlarmState,
    preview: WakeUpCalculation,
    noticeMessage: String?,
    canUseFullScreenIntent: Boolean,
    isSleepDetectionSupported: Boolean?,
    lowBatteryPercent: Int?,
    isAlarmVolumeMuted: Boolean,
    onSelectProfile: (AlarmProfile) -> Unit,
    onEditDuration: () -> Unit,
    onEditFallback: () -> Unit,
    onOpenNapPicker: () -> Unit,
    onOpenFullScreenSettings: () -> Unit,
    onOpenAlarmVolume: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onArmAlarm: () -> Unit
) {
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val haptics = LocalHapticFeedback.current
    val previewTimeText = TimeFormatters.formatInstant(preview.finalWakeUp)

    AmbientGlowBackground(glowColor = Color(0x284359B8)) {
        ScreenScaffold(
            scrollState = listState,
            contentPadding = PaddingValues(
                top = 32.dp,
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
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bedtime,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        val previewBg = if (preview.isCappedByFallback) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        }
                        val previewColor = if (preview.isCappedByFallback) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        val previewLabel = if (preview.isCappedByFallback) {
                            stringResource(R.string.preview_capped_format, previewTimeText)
                        } else {
                            stringResource(R.string.preview_sleep_now_format, previewTimeText)
                        }

                        Text(
                            text = previewLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = previewColor,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(previewBg)
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        )

                        if (noticeMessage != null) {
                            Text(
                                text = noticeMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                if (isAlarmVolumeMuted) {
                    item {
                        InfoBanner(
                            text = stringResource(R.string.warning_alarm_volume_muted),
                            icon = Icons.AutoMirrored.Rounded.VolumeOff,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.secondary,
                            onClick = onOpenAlarmVolume
                        )
                    }
                }

                if (lowBatteryPercent != null) {
                    item {
                        InfoBanner(
                            text = stringResource(R.string.warning_low_battery_format, lowBatteryPercent),
                            icon = Icons.Rounded.BatteryAlert,
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            onClick = null
                        )
                    }
                }

                if (!canUseFullScreenIntent) {
                    item {
                        InfoBanner(
                            text = stringResource(R.string.warning_full_screen_intent),
                            icon = Icons.Rounded.NotificationsActive,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.secondary,
                            onClick = onOpenFullScreenSettings
                        )
                    }
                }

                if (isSleepDetectionSupported == false) {
                    item {
                        InfoBanner(
                            text = stringResource(R.string.warning_sleep_sensor_unsupported),
                            icon = Icons.Rounded.SensorsOff,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = null
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ProfileChip(
                            label = stringResource(R.string.profile_weekday),
                            selected = state.activeProfile == AlarmProfile.WEEKDAY,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectProfile(AlarmProfile.WEEKDAY)
                            }
                        )
                        ProfileChip(
                            label = stringResource(R.string.profile_weekend),
                            selected = state.activeProfile == AlarmProfile.WEEKEND,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectProfile(AlarmProfile.WEEKEND)
                            }
                        )
                    }
                }

                item {
                    SettingTile(
                        title = stringResource(R.string.target_duration_label),
                        value = TimeFormatters.formatDurationMinutes(state.targetDurationMinutes),
                        accentColor = MaterialTheme.colorScheme.primary,
                        badgeContainer = MaterialTheme.colorScheme.primaryContainer,
                        icon = Icons.Rounded.Bedtime,
                        onClick = onEditDuration
                    )
                }

                item {
                    SettingTile(
                        title = stringResource(R.string.fallback_time_label),
                        value = TimeFormatters.formatLocalTime(state.fallbackTime),
                        accentColor = MaterialTheme.colorScheme.secondary,
                        badgeContainer = MaterialTheme.colorScheme.secondaryContainer,
                        icon = Icons.Rounded.Schedule,
                        onClick = onEditFallback
                    )
                }

                item {
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onArmAlarm()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            iconColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Alarm,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.action_create_alarm),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }

                item {
                    FilledTonalButton(
                        onClick = onOpenNapPicker,
                        modifier = Modifier.fillMaxWidth(),
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.tertiary,
                            iconColor = MaterialTheme.colorScheme.tertiary
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.action_power_nap),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FooterActionPill(
                            label = stringResource(R.string.action_history),
                            icon = Icons.Rounded.History,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenHistory
                        )
                        FooterActionPill(
                            label = stringResource(R.string.action_settings),
                            icon = Icons.Rounded.Tune,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenSettings
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FooterActionPill(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ProfileChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val textColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = textColor,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(CircleShape)
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

@Composable
private fun SettingTile(
    title: String,
    value: String,
    accentColor: Color,
    badgeContainer: Color,
    icon: ImageVector,
    onClick: () -> Unit
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = accentColor,
            secondaryContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            iconColor = accentColor
        ),
        icon = {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(badgeContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = accentColor
                )
            }
        },
        secondaryLabel = {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        label = {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = accentColor
            )
        }
    )
}
