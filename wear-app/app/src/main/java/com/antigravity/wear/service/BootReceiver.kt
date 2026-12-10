package com.antigravity.wear.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Inicia automáticamente el servicio de escucha en segundo plano al encender el Pixel Watch
 * o tras instalar/actualizar el APK (si la opción de segundo plano está activa).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null) return
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            BridgeMonitorService.startIfEnabled(context)
        }
    }
}
