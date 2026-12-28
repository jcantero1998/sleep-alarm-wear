package com.sleepalarm.wear.tile

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.ChipColors
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.sleepalarm.wear.R
import com.sleepalarm.wear.SleepAlarmApplication
import com.sleepalarm.wear.domain.AlarmStatus
import com.sleepalarm.wear.domain.SleepAlarmState
import com.sleepalarm.wear.ui.MainActivity
import com.sleepalarm.wear.ui.TimeFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future

class SleepAlarmTileService : TileService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest
    ): ListenableFuture<TileBuilders.Tile> = serviceScope.future {
        val container = (applicationContext as SleepAlarmApplication).container
        val lastClicked = requestParams.currentState.lastClickableId

        when (lastClicked) {
            CLICK_ARM -> {
                if (hasActivityPermission()) {
                    container.coordinator.armAlarm()
                }
            }

            CLICK_CANCEL -> container.coordinator.cancelAlarm()
        }

        val state = container.repository.getCurrentState()
        val layout = buildTileLayout(requestParams, state)

        TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setTileTimeline(
                TimelineBuilders.Timeline.Builder()
                    .addTimelineEntry(
                        TimelineBuilders.TimelineEntry.Builder()
                            .setLayout(
                                LayoutElementBuilders.Layout.Builder()
                                    .setRoot(layout)
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
            .build()
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> = serviceScope.future {
        ResourceBuilders.Resources.Builder()
            .setVersion(RESOURCES_VERSION)
            .build()
    }

    private fun buildTileLayout(
        requestParams: RequestBuilders.TileRequest,
        state: SleepAlarmState
    ): LayoutElementBuilders.LayoutElement {
        val deviceParams = requestParams.deviceConfiguration
        val openAppAction = ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(packageName)
                    .setClassName(MainActivity::class.java.name)
                    .build()
            )
            .build()

        val openAppClickable = ModifiersBuilders.Clickable.Builder()
            .setId(CLICK_OPEN_APP)
            .setOnClick(openAppAction)
            .build()

        val mainText: String
        val subText: String
        val mainColor: Int
        val chipLabel: String
        val chipClickable: ModifiersBuilders.Clickable
        val chipColors: ChipColors

        when (state.status) {
            AlarmStatus.IDLE -> {
                mainText = TimeFormatters.formatDurationMinutes(state.targetDurationMinutes)
                subText = getString(
                    R.string.fallback_limit_format,
                    TimeFormatters.formatLocalTime(state.fallbackTime)
                )
                mainColor = COLOR_PRIMARY
                chipLabel = getString(R.string.action_create_alarm)
                chipClickable = if (hasActivityPermission()) {
                    ModifiersBuilders.Clickable.Builder()
                        .setId(CLICK_ARM)
                        .setOnClick(ActionBuilders.LoadAction.Builder().build())
                        .build()
                } else {
                    openAppClickable
                }
                chipColors = ChipColors(
                    argb(COLOR_PRIMARY),
                    argb(COLOR_ON_PRIMARY)
                )
            }

            AlarmStatus.ARMED -> {
                val limitText = state.fallbackInstant?.let { TimeFormatters.formatInstant(it) }
                    ?: TimeFormatters.formatLocalTime(state.fallbackTime)
                mainText = limitText
                subText = getString(R.string.waiting_for_sleep)
                mainColor = COLOR_SECONDARY
                chipLabel = getString(R.string.action_cancel)
                chipClickable = ModifiersBuilders.Clickable.Builder()
                    .setId(CLICK_CANCEL)
                    .setOnClick(ActionBuilders.LoadAction.Builder().build())
                    .build()
                chipColors = ChipColors(
                    argb(COLOR_ERROR_CONTAINER),
                    argb(COLOR_ON_ERROR_CONTAINER)
                )
            }

            AlarmStatus.SLEEP_DETECTED -> {
                mainText = state.finalWakeUpInstant?.let { TimeFormatters.formatInstant(it) } ?: "--:--"
                subText = getString(R.string.sleep_detected_title)
                mainColor = COLOR_TERTIARY
                chipLabel = getString(R.string.action_cancel)
                chipClickable = ModifiersBuilders.Clickable.Builder()
                    .setId(CLICK_CANCEL)
                    .setOnClick(ActionBuilders.LoadAction.Builder().build())
                    .build()
                chipColors = ChipColors(
                    argb(COLOR_ERROR_CONTAINER),
                    argb(COLOR_ON_ERROR_CONTAINER)
                )
            }
        }

        val contentColumn = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(openAppClickable)
                    .build()
            )
            .addContent(
                Text.Builder(this, mainText)
                    .setTypography(Typography.TYPOGRAPHY_DISPLAY3)
                    .setColor(argb(mainColor))
                    .build()
            )
            .addContent(
                Text.Builder(this, subText)
                    .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                    .setColor(argb(COLOR_MUTED))
                    .setMaxLines(1)
                    .build()
            )
            .build()

        val primaryChip = CompactChip.Builder(this, chipLabel, chipClickable, deviceParams)
            .setChipColors(chipColors)
            .build()

        val label = Text.Builder(this, getString(R.string.app_name))
            .setTypography(Typography.TYPOGRAPHY_CAPTION1)
            .setColor(argb(COLOR_PRIMARY))
            .build()

        return PrimaryLayout.Builder(deviceParams)
            .setPrimaryLabelTextContent(label)
            .setContent(contentColumn)
            .setPrimaryChipContent(primaryChip)
            .build()
    }

    private fun hasActivityPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACTIVITY_RECOGNITION
        ) == PackageManager.PERMISSION_GRANTED

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val RESOURCES_VERSION = "1"
        const val CLICK_OPEN_APP = "tile_open_app"
        const val CLICK_ARM = "tile_arm"
        const val CLICK_CANCEL = "tile_cancel"

        const val COLOR_PRIMARY = 0xFFB8C8FF.toInt()
        const val COLOR_ON_PRIMARY = 0xFF132357.toInt()
        const val COLOR_SECONDARY = 0xFFFFD180.toInt()
        const val COLOR_TERTIARY = 0xFF7CE8C8.toInt()
        const val COLOR_MUTED = 0xFFA7AEC4.toInt()
        const val COLOR_ERROR_CONTAINER = 0xFF3B181C.toInt()
        const val COLOR_ON_ERROR_CONTAINER = 0xFFFFB4AB.toInt()
    }
}
