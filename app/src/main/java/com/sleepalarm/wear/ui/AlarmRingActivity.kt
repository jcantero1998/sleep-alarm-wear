package com.sleepalarm.wear.ui

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.sleepalarm.wear.R
import com.sleepalarm.wear.SleepAlarmApplication
import com.sleepalarm.wear.domain.SleepAlarmState
import com.sleepalarm.wear.service.AlarmRingingService
import com.sleepalarm.wear.ui.theme.AmbientGlowBackground
import com.sleepalarm.wear.ui.theme.SleepAlarmTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

class AlarmRingActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val container = (application as SleepAlarmApplication).container

        setContent {
            SleepAlarmTheme {
                val state by container.repository.state.collectAsStateWithLifecycle(
                    initialValue = SleepAlarmState()
                )
                val isRinging by container.ringingStateHolder.isRinging.collectAsStateWithLifecycle()
                var sawRinging by remember { mutableStateOf(false) }
                var now by remember { mutableStateOf(container.clock.instant()) }

                LaunchedEffect(isRinging) {
                    if (isRinging) {
                        sawRinging = true
                    } else if (sawRinging) {
                        finish()
                    }
                }

                LaunchedEffect(Unit) {
                    while (true) {
                        now = container.clock.instant()
                        delay(15_000L)
                    }
                }

                val sleptText = container.calculator
                    .calculateSleptDuration(state.sleepStartInstant, now)
                    ?.let {
                        stringResource(
                            R.string.slept_duration_format,
                            TimeFormatters.formatDurationReadable(it)
                        )
                    }
                    ?: stringResource(R.string.fallback_alarm_label)

                AlarmRingScreen(
                    now = now,
                    sleptText = sleptText,
                    snoozeMinutes = state.snoozeMinutes,
                    onDismiss = ::dismissAndFinish,
                    onSnooze = ::snoozeAndFinish
                )
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_STEM_1,
            KeyEvent.KEYCODE_STEM_2,
            KeyEvent.KEYCODE_STEM_3,
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                snoozeAndFinish()
                true
            }

            else -> super.onKeyDown(keyCode, event)
        }
    }

    private fun dismissAndFinish() {
        startService(AlarmRingingService.createDismissIntent(this))
        finish()
    }

    private fun snoozeAndFinish() {
        startService(AlarmRingingService.createSnoozeIntent(this))
        finish()
    }
}

@Composable
private fun AlarmRingScreen(
    now: Instant,
    sleptText: String,
    snoozeMinutes: Int,
    onDismiss: () -> Unit,
    onSnooze: () -> Unit
) {
    val pulseTransition = rememberInfiniteTransition(label = "alarmPulse")
    val iconAlpha by pulseTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alarmIconAlpha"
    )

    val holdProgress = remember { Animatable(0f) }
    val coroutineScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    AmbientGlowBackground(glowColor = Color(0x42FF9E40)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically)
        ) {
            Icon(
                imageVector = Icons.Rounded.Alarm,
                contentDescription = null,
                modifier = Modifier
                    .size(20.dp)
                    .alpha(iconAlpha),
                tint = MaterialTheme.colorScheme.secondary
            )

            Text(
                text = TimeFormatters.formatInstant(now),
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.secondary,
                textAlign = TextAlign.Center
            )

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 3.dp)
            ) {
                Text(
                    text = sleptText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            CompactButton(
                onClick = onSnooze,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    iconColor = MaterialTheme.colorScheme.onSurface
                ),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Snooze,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        text = stringResource(R.string.action_snooze_format, snoozeMinutes),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .height(42.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                val fillJob = coroutineScope.launch {
                                    holdProgress.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(
                                            durationMillis = HOLD_TO_DISMISS_MS,
                                            easing = LinearEasing
                                        )
                                    )
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onDismiss()
                                }
                                val released = tryAwaitRelease()
                                if (released && holdProgress.value < 1f) {
                                    fillJob.cancel()
                                    coroutineScope.launch {
                                        holdProgress.animateTo(0f, tween(durationMillis = 180))
                                    }
                                } else if (!released && holdProgress.value < 1f) {
                                    fillJob.cancel()
                                    coroutineScope.launch {
                                        holdProgress.animateTo(0f, tween(durationMillis = 180))
                                    }
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxWidth(holdProgress.value)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.secondary)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    val labelColor = if (holdProgress.value > 0.55f) {
                        MaterialTheme.colorScheme.onSecondary
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    }
                    Icon(
                        imageVector = Icons.Rounded.AlarmOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = labelColor
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.hold_to_dismiss_hint),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = labelColor
                    )
                }
            }
        }
    }
}

private const val HOLD_TO_DISMISS_MS = 1000
