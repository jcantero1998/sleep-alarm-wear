# ProGuard / R8 rules for SleepAlarm

-keep class com.sleepalarm.wear.service.** { *; }
-keep class com.sleepalarm.wear.receiver.** { *; }
-keep class com.sleepalarm.wear.tile.** { *; }
-keep class com.sleepalarm.wear.complication.** { *; }

-dontwarn androidx.health.services.**
-keep class androidx.health.services.client.** { *; }
-keepclassmembers enum com.sleepalarm.wear.domain.** { *; }
