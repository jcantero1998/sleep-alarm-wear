package com.sleepalarm.wear.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Picker
import androidx.wear.compose.material3.PickerDefaults
import androidx.wear.compose.material3.PickerGroup
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.rememberPickerState
import com.sleepalarm.wear.R
import com.sleepalarm.wear.domain.SleepAlarmState
import com.sleepalarm.wear.ui.TimeFormatters
import com.sleepalarm.wear.ui.theme.AmbientGlowBackground
import kotlinx.coroutines.launch
import java.util.Locale

private val SLEEP_CYCLE_PRESETS = listOf(
    360 to "6h",
    450 to "7h30",
    540 to "9h"
)

@Composable
fun DurationPickerScreen(
    initialMinutes: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val options = buildList {
        var minutes = SleepAlarmState.MIN_DURATION_MINUTES
        while (minutes <= SleepAlarmState.MAX_DURATION_MINUTES) {
            add(minutes)
            minutes += SleepAlarmState.DURATION_STEP_MINUTES
        }
    }
    val initialIndex = options.indexOf(initialMinutes).takeIf { it >= 0 }
        ?: options.indexOf(SleepAlarmState.DEFAULT_WEEKDAY_DURATION_MINUTES).coerceAtLeast(0)

    val pickerState = rememberPickerState(
        initialNumberOfOptions = options.size,
        initiallySelectedIndex = initialIndex,
        shouldRepeatOptions = false
    )
    val focusRequester = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val durationPickerCd = stringResource(R.string.duration_picker_cd)

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    AmbientGlowBackground(glowColor = Color(0x284359B8)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = stringResource(R.string.duration_picker_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SLEEP_CYCLE_PRESETS.forEach { (presetMinutes, label) ->
                        val targetIndex = options.indexOf(presetMinutes)
                        val isSelected = options.getOrNull(pickerState.selectedOptionIndex) == presetMinutes
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    }
                                )
                                .clickable {
                                    if (targetIndex >= 0) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        coroutineScope.launch {
                                            pickerState.animateScrollToOption(targetIndex)
                                        }
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                )

                Picker(
                    state = pickerState,
                    contentDescription = { durationPickerCd },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(82.dp)
                        .focusRequester(focusRequester),
                    rotaryScrollableBehavior = PickerDefaults.rotarySnapBehavior(pickerState)
                ) { index ->
                    Text(
                        text = TimeFormatters.formatDurationMinutes(options[index]),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(40.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                        modifier = Modifier.size(18.dp)
                    )
                }
                FilledIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onConfirm(options[pickerState.selectedOptionIndex])
                    },
                    modifier = Modifier.size(40.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.action_confirm),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun FallbackTimePickerScreen(
    initialHour: Int,
    initialMinute: Int,
    onConfirm: (hour: Int, minute: Int) -> Unit,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.fallback_picker_title)
) {
    BackHandler(onBack = onDismiss)
    val hourState = rememberPickerState(
        initialNumberOfOptions = 24,
        initiallySelectedIndex = initialHour.coerceIn(0, 23),
        shouldRepeatOptions = true
    )
    val minuteState = rememberPickerState(
        initialNumberOfOptions = 60,
        initiallySelectedIndex = initialMinute.coerceIn(0, 59),
        shouldRepeatOptions = true
    )
    var selectedColumn by remember { mutableIntStateOf(0) }
    val haptics = LocalHapticFeedback.current
    val selectedPickerState = if (selectedColumn == 0) hourState else minuteState
    val fallbackHourCd = stringResource(R.string.fallback_hour_cd)
    val fallbackMinuteCd = stringResource(R.string.fallback_minute_cd)

    AmbientGlowBackground(glowColor = Color(0x28D69B3A)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.secondary
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.84f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                )

                PickerGroup(
                    selectedPickerState = selectedPickerState,
                    autoCenter = true
                ) {
                    PickerGroupItem(
                        pickerState = hourState,
                        selected = selectedColumn == 0,
                        onSelected = { selectedColumn = 0 },
                        contentDescription = { fallbackHourCd },
                        modifier = Modifier
                            .width(56.dp)
                            .height(92.dp)
                            .clickable { selectedColumn = 0 },
                        option = { index, _ ->
                            Text(
                                text = String.format(Locale.getDefault(), "%02d", index),
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selectedColumn == 0) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    Text(
                        text = ":",
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.secondary
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    PickerGroupItem(
                        pickerState = minuteState,
                        selected = selectedColumn == 1,
                        onSelected = { selectedColumn = 1 },
                        contentDescription = { fallbackMinuteCd },
                        modifier = Modifier
                            .width(56.dp)
                            .height(92.dp)
                            .clickable { selectedColumn = 1 },
                        option = { index, _ ->
                            Text(
                                text = String.format(Locale.getDefault(), "%02d", index),
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selectedColumn == 1) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(44.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_cancel)
                    )
                }
                FilledIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onConfirm(hourState.selectedOptionIndex, minuteState.selectedOptionIndex)
                    },
                    modifier = Modifier.size(44.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.action_confirm)
                    )
                }
            }
        }
    }
}
