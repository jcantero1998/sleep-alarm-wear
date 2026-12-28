package com.sleepalarm.wear.complication

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.sleepalarm.wear.R
import com.sleepalarm.wear.SleepAlarmApplication
import com.sleepalarm.wear.domain.AlarmStatus
import com.sleepalarm.wear.ui.MainActivity
import com.sleepalarm.wear.ui.TimeFormatters

class SleepAlarmComplicationService : SuspendingComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val icon = createAlarmIcon()
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = PlainComplicationText.Builder("07:00").build(),
                contentDescription = PlainComplicationText.Builder(
                    getString(R.string.complication_wakeup_format, "07:00")
                ).build()
            )
                .setTitle(
                    PlainComplicationText.Builder(getString(R.string.complication_short_wake_title))
                        .build()
                )
                .setMonochromaticImage(icon)
                .build()

            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = PlainComplicationText.Builder(
                    getString(R.string.complication_wakeup_format, "07:00")
                ).build(),
                contentDescription = PlainComplicationText.Builder(
                    getString(R.string.complication_wakeup_format, "07:00")
                ).build()
            )
                .setMonochromaticImage(icon)
                .build()

            else -> null
        }
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val container = (applicationContext as SleepAlarmApplication).container
        val state = container.repository.getCurrentState()
        val tapAction = createOpenAppPendingIntent()
        val icon = createAlarmIcon()

        val shortText: String
        val shortTitle: String?
        val longText: String

        when (state.status) {
            AlarmStatus.IDLE -> {
                shortText = "--:--"
                shortTitle = null
                longText = getString(R.string.complication_no_alarm)
            }

            AlarmStatus.ARMED -> {
                val limitText = state.fallbackInstant?.let { TimeFormatters.formatInstant(it) }
                    ?: TimeFormatters.formatLocalTime(state.fallbackTime)
                shortText = limitText
                shortTitle = getString(R.string.complication_short_limit_title)
                longText = getString(R.string.complication_waiting_format, limitText)
            }

            AlarmStatus.SLEEP_DETECTED -> {
                val wakeText = state.finalWakeUpInstant?.let { TimeFormatters.formatInstant(it) }
                    ?: "--:--"
                shortText = wakeText
                shortTitle = getString(R.string.complication_short_wake_title)
                longText = getString(R.string.complication_wakeup_format, wakeText)
            }
        }

        return when (request.complicationType) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                text = PlainComplicationText.Builder(shortText).build(),
                contentDescription = PlainComplicationText.Builder(longText).build()
            ).apply {
                if (shortTitle != null) {
                    setTitle(PlainComplicationText.Builder(shortTitle).build())
                }
                setMonochromaticImage(icon)
                setTapAction(tapAction)
            }.build()

            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(
                text = PlainComplicationText.Builder(longText).build(),
                contentDescription = PlainComplicationText.Builder(longText).build()
            )
                .setMonochromaticImage(icon)
                .setTapAction(tapAction)
                .build()

            else -> null
        }
    }

    private fun createAlarmIcon(): MonochromaticImage =
        MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_alarm)).build()

    private fun createOpenAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN_APP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private companion object {
        const val REQUEST_CODE_OPEN_APP = 3001
    }
}
