package com.novacain.arc.sdk.components

import android.app.Activity
import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.IBinder
import android.service.quicksettings.TileService
import com.novacain.arc.sdk.PluginAssets

interface PluginAssetsAware {
    fun attachAssets(assets: PluginAssets)
}

interface PluginActivityDelegate {
    fun onCreate(host: Activity, savedInstanceState: Bundle?) {}
    fun onStart(host: Activity) {}
    fun onResume(host: Activity) {}
    fun onPause(host: Activity) {}
    fun onStop(host: Activity) {}
    fun onDestroy(host: Activity) {}
    fun onNewIntent(host: Activity, intent: Intent) {}
    fun onActivityResult(host: Activity, requestCode: Int, resultCode: Int, data: Intent?) {}
}

interface PluginServiceDelegate {
    fun onCreate(host: Service) {}
    fun onStartCommand(host: Service, intent: Intent?, flags: Int, startId: Int): Int = Service.START_NOT_STICKY
    fun onBind(host: Service, intent: Intent?): IBinder? = null
    fun onConfigurationChanged(host: Service, newConfig: Configuration) {}
    fun onDestroy(host: Service) {}
}

interface PluginTileDelegate {
    fun onStartListening(host: TileService) {}
    fun onStopListening(host: TileService) {}
    fun onClick(host: TileService) {}
    fun onTileAdded(host: TileService) {}
    fun onTileRemoved(host: TileService) {}
}
