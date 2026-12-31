package com.sleepalarm.wear.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListAnchorType
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.sleepalarm.wear.R
import com.sleepalarm.wear.domain.SensorDiagnosticEvent
import com.sleepalarm.wear.ui.TimeFormatters
import com.sleepalarm.wear.ui.components.BackPillButton
import com.sleepalarm.wear.ui.theme.AmbientGlowBackground
import java.time.Instant

@Composable
fun SensorDiagnosticsScreen(
    isSleepDetectionSupported: Boolean?,
    supportedStates: List<String>,
    isIgnoringBatteryOptimizations: Boolean,
    events: List<SensorDiagnosticEvent>,
    onForceFlush: () -> Unit,
    onClearLog: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)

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
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    Text(
                        text = stringResource(R.string.diagnostics_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center
                    )
                }

                item {
                    val supportText = when (isSleepDetectionSupported) {
                        true -> stringResource(R.string.diagnostics_supported)
                        false -> stringResource(R.string.diagnostics_unsupported)
                        null -> "…"
                    }
                    val batteryText = if (isIgnoringBatteryOptimizations) {
                        stringResource(R.string.diagnostics_battery_unrestricted)
                    } else {
                        stringResource(R.string.diagnostics_battery_optimized)
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.diagnostics_sleep_state_format, supportText),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isSleepDetectionSupported == false) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        if (supportedStates.isNotEmpty()) {
                            Text(
                                text = stringResource(
                                    R.string.diagnostics_states_format,
                                    supportedStates.joinToString(", ") {
                                        it.removePrefix("USER_ACTIVITY_")
                                    }
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = batteryText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isIgnoringBatteryOptimizations) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.secondary
                            }
                        )
                    }
                }

                item {
                    FilledTonalButton(
                        onClick = onForceFlush,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            iconColor = MaterialTheme.colorScheme.primary
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.diagnostics_force_flush),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    )
                }

                item {
                    Text(
                        text = stringResource(R.string.diagnostics_events_header),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                if (events.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.diagnostics_empty),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                } else {
                    items(events) { event ->
                        DiagnosticEventRow(event = event)
                    }

                    item {
                        CompactButton(
                            onClick = onClearLog,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                iconColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.diagnostics_clear_log),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                }

                item {
                    BackPillButton(onClick = onBack)
                }
            }
        }
    }
}

@Composable
private fun DiagnosticEventRow(event: SensorDiagnosticEvent) {
    val receivedText = TimeFormatters.formatInstant(Instant.ofEpochMilli(event.receivedAtEpochMillis))
    val accentColor = when {
        event.eventType == "ASLEEP" -> MaterialTheme.colorScheme.primary
        event.eventType.endsWith("ERR") || event.eventType == "PERM_LOST" ->
            MaterialTheme.colorScheme.error
        event.eventType.endsWith("OK") -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurface
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = event.eventType,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = receivedText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        event.stateChangeEpochMillis?.let { changeMillis ->
            val changeText = TimeFormatters.formatInstant(Instant.ofEpochMilli(changeMillis))
            Text(
                text = stringResource(R.string.diagnostics_change_time_format, changeText),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        event.detail?.let { detail ->
            val detailColor = if (event.eventType.endsWith("ERR") || event.eventType == "PERM_LOST") {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = detailColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
