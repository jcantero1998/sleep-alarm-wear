package com.sleepalarm.wear.alarm

import java.time.Instant

interface AlarmScheduling {
    fun scheduleAlarm(triggerAt: Instant)
    fun cancelAlarm()
    fun triggerAlarmImmediately()
    fun schedulePreAlarm(triggerAt: Instant)
    fun cancelPreAlarm()
    fun scheduleBedtimeReminder(triggerAt: Instant)
    fun cancelBedtimeReminder()
}
