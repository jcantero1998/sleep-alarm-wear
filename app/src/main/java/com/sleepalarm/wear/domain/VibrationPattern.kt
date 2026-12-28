package com.sleepalarm.wear.domain

enum class VibrationPattern(
    val timings: LongArray,
    val gentleAmplitudes: IntArray,
    val fullAmplitudes: IntArray
) {
    GENTLE(
        timings = longArrayOf(0, 350, 750, 350, 1000),
        gentleAmplitudes = intArrayOf(0, 60, 0, 80, 0),
        fullAmplitudes = intArrayOf(0, 130, 0, 150, 0)
    ),
    STANDARD(
        timings = longArrayOf(0, 600, 400, 600, 800),
        gentleAmplitudes = intArrayOf(0, 70, 0, 95, 0),
        fullAmplitudes = intArrayOf(0, 210, 0, 240, 0)
    ),
    STRONG(
        timings = longArrayOf(0, 800, 220, 800, 220, 500, 500),
        gentleAmplitudes = intArrayOf(0, 110, 0, 130, 0, 110, 0),
        fullAmplitudes = intArrayOf(0, 255, 0, 255, 0, 255, 0)
    );

    fun next(): VibrationPattern = entries[(ordinal + 1) % entries.size]
}
