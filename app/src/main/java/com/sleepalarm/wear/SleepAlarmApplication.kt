package com.sleepalarm.wear

import android.app.Application
import com.sleepalarm.wear.di.AppContainer

class SleepAlarmApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
