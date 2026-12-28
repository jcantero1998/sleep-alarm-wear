package com.sleepalarm.wear.receiver

import android.content.BroadcastReceiver
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

fun BroadcastReceiver.goAsyncWithTimeout(
    scope: CoroutineScope,
    tag: String,
    timeoutMs: Long = 8_500L,
    block: suspend () -> Unit
) {
    val pendingResult = goAsync()
    scope.launch {
        try {
            withTimeout(timeoutMs) {
                block()
            }
        } catch (e: Exception) {
            Log.e(tag, "Error en BroadcastReceiver async", e)
        } finally {
            pendingResult.finish()
        }
    }
}
