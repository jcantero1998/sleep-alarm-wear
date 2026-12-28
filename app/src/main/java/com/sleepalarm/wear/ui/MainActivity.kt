package com.sleepalarm.wear.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.wear.ambient.AmbientLifecycleObserver
import com.sleepalarm.wear.R
import com.sleepalarm.wear.SleepAlarmApplication
import com.sleepalarm.wear.ui.theme.SleepAlarmTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory((application as SleepAlarmApplication).container)
    }

    private var isAmbientState by mutableStateOf(false)
    private var pendingArmAction: (() -> Unit)? = null

    private val ambientObserver = AmbientLifecycleObserver(
        this,
        object : AmbientLifecycleObserver.AmbientLifecycleCallback {
            override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                isAmbientState = true
            }

            override fun onExitAmbient() {
                isAmbientState = false
            }

            override fun onUpdateAmbient() {
            }
        }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(ambientObserver)

        setContent {
            SleepAlarmTheme {
                var canUseFullScreenIntent by remember { mutableStateOf(checkCanUseFullScreenIntent()) }

                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                    canUseFullScreenIntent = checkCanUseFullScreenIntent()
                    viewModel.refreshDeviceChecks()
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    val activityGranted = results[Manifest.permission.ACTIVITY_RECOGNITION]
                        ?: hasPermission(Manifest.permission.ACTIVITY_RECOGNITION)
                    val action = pendingArmAction
                    pendingArmAction = null
                    if (activityGranted) {
                        action?.invoke()
                    } else {
                        viewModel.showNotice(R.string.notice_activity_permission_required)
                    }
                }

                SleepAlarmApp(
                    viewModel = viewModel,
                    isAmbient = isAmbientState,
                    canUseFullScreenIntent = canUseFullScreenIntent,
                    onOpenFullScreenSettings = ::openFullScreenIntentSettings,
                    onOpenTestAlarm = {
                        startActivity(
                            Intent(this@MainActivity, AlarmRingActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            }
                        )
                    },
                    onEnsurePermissionsAndRun = { action ->
                        val missingPermissions = requiredPermissions().filterNot(::hasPermission)
                        if (missingPermissions.isEmpty()) {
                            action()
                        } else {
                            pendingArmAction = action
                            permissionLauncher.launch(missingPermissions.toTypedArray())
                        }
                    }
                )
            }
        }
    }

    private fun requiredPermissions(): List<String> = buildList {
        add(Manifest.permission.ACTIVITY_RECOGNITION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun fullScreenIntentSettingsIntent(): Intent =
        Intent(
            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
            Uri.parse("package:$packageName")
        )

    private fun checkCanUseFullScreenIntent(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return true
        }
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.canUseFullScreenIntent()) {
            return true
        }
        // Wear OS firmware generally does not ship ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT.
        // Avoid trapping the user in an unresolvable banner when the watch has no toggle screen.
        return fullScreenIntentSettingsIntent().resolveActivity(packageManager) == null
    }

    private fun openFullScreenIntentSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val intent = fullScreenIntentSettingsIntent()
            if (intent.resolveActivity(packageManager) != null) {
                startActivity(intent)
            }
        }
    }
}
