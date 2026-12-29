package com.sleepalarm.wear.alarm

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager

data class BatteryStatus(
    val levelPercent: Int,
    val isCharging: Boolean
) {
    val isLowForSleep: Boolean
        get() = levelPercent in 1 until LOW_BATTERY_THRESHOLD_PERCENT && !isCharging

    companion object {
        const val LOW_BATTERY_THRESHOLD_PERCENT = 20
        val Unknown = BatteryStatus(levelPercent = -1, isCharging = false)
    }
}

class BatteryStatusProvider(context: Context) {
    private val appContext = context.applicationContext

    fun getBatteryStatus(): BatteryStatus {
        val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (intent != null) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            if (level >= 0 && scale > 0) {
                return BatteryStatus(
                    levelPercent = ((level * 100f) / scale).toInt().coerceIn(0, 100),
                    isCharging = isCharging
                )
            }
        }

        val manager = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val fallbackLevel = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        return BatteryStatus(
            levelPercent = if (fallbackLevel in 0..100) fallbackLevel else -1,
            isCharging = manager?.isCharging ?: false
        )
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) ?: false
    }
}
