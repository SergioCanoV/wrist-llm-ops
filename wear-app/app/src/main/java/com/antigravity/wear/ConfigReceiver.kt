package com.antigravity.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.antigravity.wear.data.PreferencesManager
import com.antigravity.wear.service.BridgeMonitorService

class ConfigReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != ACTION_SET_CONFIG) return

        val prefs = PreferencesManager(context)
        val url = intent.getStringExtra("url")
        val token = intent.getStringExtra("token")
        val ip = intent.getStringExtra("ip")

        if (!url.isNullOrBlank()) {
            prefs.serverUrl = url.trim()
        }
        if (!token.isNullOrBlank()) {
            prefs.authToken = token.trim()
        }
        if (!ip.isNullOrBlank()) {
            prefs.serverIp = ip.trim()
        }

        Log.d("ConfigReceiver", "Configuracion recibida por ADB (app cerrada/abierta): url=$url ip=$ip")
        BridgeMonitorService.startIfEnabled(context)
        BridgeMonitorService.triggerImmediateSync(context)
    }

    companion object {
        const val ACTION_SET_CONFIG = "com.antigravity.wear.SET_CONFIG"
    }
}
