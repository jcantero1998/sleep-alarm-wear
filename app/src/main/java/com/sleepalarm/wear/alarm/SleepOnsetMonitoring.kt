package com.sleepalarm.wear.alarm

import java.time.Instant

interface SleepOnsetMonitoring {
    fun startMonitoring(deadline: Instant, isNapMode: Boolean): Boolean
    fun stopMonitoring()

    object NoOp : SleepOnsetMonitoring {
        override fun startMonitoring(deadline: Instant, isNapMode: Boolean): Boolean = false
        override fun stopMonitoring() = Unit
    }
}
