package com.sleepalarm.wear.alarm

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.sleepalarm.wear.complication.SleepAlarmComplicationService
import com.sleepalarm.wear.tile.SleepAlarmTileService

fun interface WearSurfaceUpdater {
    fun requestUpdate()

    companion object {
        val NoOp: WearSurfaceUpdater = WearSurfaceUpdater {}
    }
}

class WearTileAndComplicationUpdater(context: Context) : WearSurfaceUpdater {
    private val appContext = context.applicationContext

    override fun requestUpdate() {
        try {
            TileService.getUpdater(appContext).requestUpdate(SleepAlarmTileService::class.java)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo actualizar el Tile", e)
        }

        try {
            ComplicationDataSourceUpdateRequester.create(
                appContext,
                ComponentName(appContext, SleepAlarmComplicationService::class.java)
            ).requestUpdateAll()
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo actualizar la complicación", e)
        }
    }

    private companion object {
        const val TAG = "WearSurfaceUpdater"
    }
}
