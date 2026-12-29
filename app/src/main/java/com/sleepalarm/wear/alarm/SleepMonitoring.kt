package com.sleepalarm.wear.alarm

interface SleepMonitoring {
    suspend fun registerSleepListener(): Result<Unit>
    suspend fun unregisterSleepListener()
    suspend fun isSleepDetectionSupported(): Boolean
    suspend fun flushPassiveData(): Result<Unit>
    suspend fun getSupportedUserActivityStates(): Result<List<String>>
}
