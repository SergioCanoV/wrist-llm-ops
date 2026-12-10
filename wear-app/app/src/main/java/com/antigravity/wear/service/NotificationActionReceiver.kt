package com.antigravity.wear.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.RemoteInput
import com.antigravity.wear.data.ApiClient
import com.antigravity.wear.data.PreferencesManager
import com.antigravity.wear.ui.HapticHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Procesa las respuestas tocadas directamente en la notificación tipo WhatsApp
 * (✓ Sí, ✕ No o 🎤 Dictado de voz con RemoteInput) sin requerir abrir la app.
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val action = intent.action ?: return
        val requestId = intent.getStringExtra(EXTRA_REQUEST_ID)
            ?: BridgeStateHolder.activeRequest?.id
            ?: return

        val prefs = PreferencesManager(context)
        val apiClient = ApiClient(prefs)
        val haptics = HapticHelper(context)

        val decision: String
        val reason: String

        when (action) {
            ACTION_APPROVE -> {
                decision = "allow"
                reason = "Aprobado desde notificación en Pixel Watch"
                haptics.approveClick()
                prefs.incrementApproval()
            }
            ACTION_DENY -> {
                decision = "deny"
                reason = "Rechazado desde notificación en Pixel Watch"
                haptics.denyClick()
            }
            ACTION_VOICE_DENY -> {
                val remoteResults = RemoteInput.getResultsFromIntent(intent)
                val spoken = remoteResults?.getCharSequence(AlertNotificationHelper.KEY_VOICE_REPLY)
                    ?.toString()
                    ?.trim()
                decision = "deny"
                reason = if (!spoken.isNullOrEmpty()) spoken else "Rechazado por voz desde notificación"
                haptics.denyClick()
            }
            else -> return
        }

        // Cerrar inmediatamente la notificación y limpiar el estado visual
        AlertNotificationHelper.dismissCommandAlertNotification(context)

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withContext(Dispatchers.Main) {
                    if (BridgeStateHolder.activeRequest?.id == requestId) {
                        BridgeStateHolder.activeRequest = null
                    }
                    BridgeStateHolder.lastDecisionFeedback = decision to System.currentTimeMillis()
                }
                BridgeMonitorService.notifyRequestHandledLocally(context, requestId)
                val res = apiClient.sendResponse(requestId, decision, reason)
                Log.d("NotifActionReceiver", "Respuesta enviada ($decision) para $requestId: ${res.isSuccess}")
            } catch (e: Exception) {
                Log.e("NotifActionReceiver", "Error enviando respuesta desde notificación: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_APPROVE = "com.antigravity.wear.ACTION_NOTIF_APPROVE"
        const val ACTION_DENY = "com.antigravity.wear.ACTION_NOTIF_DENY"
        const val ACTION_VOICE_DENY = "com.antigravity.wear.ACTION_NOTIF_VOICE_DENY"
        const val EXTRA_REQUEST_ID = "extra_request_id"
    }
}
