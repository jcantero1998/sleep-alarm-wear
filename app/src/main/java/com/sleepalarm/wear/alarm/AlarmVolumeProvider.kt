package com.sleepalarm.wear.alarm

import android.content.Context
import android.media.AudioManager

class AlarmVolumeProvider(context: Context) {
    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun isAlarmVolumeMuted(): Boolean =
        audioManager.getStreamVolume(AudioManager.STREAM_ALARM) == 0

    fun showAlarmVolumeSlider() {
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_ALARM,
            AudioManager.ADJUST_SAME,
            AudioManager.FLAG_SHOW_UI
        )
    }
}
