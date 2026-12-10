package com.antigravity.wear.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.antigravity.wear.MainActivity
import com.antigravity.wear.R
import com.antigravity.wear.data.PendingRequest

object AlertNotificationHelper {

    const val ONGOING_CHANNEL_ID = "antigravity_bg_monitor"
    const val ALERT_CHANNEL_ID = "antigravity_whatsapp_alerts_v2"

    const val ONGOING_NOTIFICATION_ID = 2001
    const val ALERT_NOTIFICATION_ID = 1001

    const val KEY_VOICE_REPLY = "key_voice_deny_reason"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // 1. Canal silencioso para mantener el servicio vivo en segundo plano
        val ongoingChannel = NotificationChannel(
            ONGOING_CHANNEL_ID,
            "Monitoreo en Segundo Plano",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Mantiene la conexión con Antigravity PC sin abrir la app"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(ongoingChannel)

        // 2. Canal de alta prioridad tipo mensaje de WhatsApp para alertas de comandos
        val alertChannel = NotificationChannel(
            ALERT_CHANNEL_ID,
            "Solicitudes de Aprobación",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alertas interactivas para aprobar o rechazar comandos de Antigravity"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 350, 150, 350)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(alertChannel)
    }

    fun buildOngoingServiceNotification(context: Context, isConnected: Boolean): Notification {
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            200,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusText = if (isConnected) {
            "Conectado a PC • Esperando comandos"
        } else {
            "Buscando servidor puente PC…"
        }

        return NotificationCompat.Builder(context, ONGOING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Centro de Comandos")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentPendingIntent)
            .build()
    }

    /**
     * Muestra una notificación tipo mensaje de WhatsApp con el detalle expandible del comando
     * y 3 acciones rápidas sin necesidad de abrir la app:
     *   1) ✓ Sí (Aprobar)
     *   2) ✕ No (Rechazar)
     *   3) 🎤 Rechazar dictando motivo por voz/teclado (RemoteInput nativo de Wear OS)
     */
    fun showCommandAlertNotification(context: Context, request: PendingRequest) {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationActionReceiver.EXTRA_REQUEST_ID, request.id)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Acción 1: Aprobar (✓ Sí) directo desde la notificación
        val approveIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_APPROVE
            putExtra(NotificationActionReceiver.EXTRA_REQUEST_ID, request.id)
        }
        val approvePendingIntent = PendingIntent.getBroadcast(
            context,
            101,
            approveIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val approveAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_input_add,
            "✓ Sí (Aprobar)",
            approvePendingIntent
        ).build()

        // Acción 2: Rechazar (✕ No) directo desde la notificación
        val denyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_DENY
            putExtra(NotificationActionReceiver.EXTRA_REQUEST_ID, request.id)
        }
        val denyPendingIntent = PendingIntent.getBroadcast(
            context,
            102,
            denyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val denyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_delete,
            "✕ No (Rechazar)",
            denyPendingIntent
        ).build()

        // Acción 3: Responder por voz / teclado el motivo del rechazo (como responder un WhatsApp)
        val remoteInput = RemoteInput.Builder(KEY_VOICE_REPLY)
            .setLabel("Di el motivo del rechazo…")
            .build()

        val voiceDenyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_VOICE_DENY
            putExtra(NotificationActionReceiver.EXTRA_REQUEST_ID, request.id)
        }
        // IMPORTANTE: Los PendingIntent con RemoteInput DEBEN usar FLAG_MUTABLE en Android 12+
        val mutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        val voiceDenyPendingIntent = PendingIntent.getBroadcast(
            context,
            103,
            voiceDenyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag
        )
        val voiceDenyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_btn_speak_now,
            "🎤 Rechazar con motivo",
            voiceDenyPendingIntent
        )
            .addRemoteInput(remoteInput)
            .build()

        val summary = request.commandSummary
        val detailSnippet = request.commandDetail.take(280)
        val expandedText = "$summary\n\n$detailSnippet"

        val notification = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("⚡ ${request.toolName} • 120s")
            .setContentText(summary)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle("⚡ ${request.toolName} (120s)")
                    .bigText(expandedText)
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(longArrayOf(0, 350, 150, 350))
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .addAction(approveAction)
            .addAction(denyAction)
            .addAction(voiceDenyAction)
            .extend(
                NotificationCompat.WearableExtender()
                    .addAction(approveAction)
                    .addAction(denyAction)
                    .addAction(voiceDenyAction)
            )
            .build()

        nm.notify(ALERT_NOTIFICATION_ID, notification)
    }

    fun dismissCommandAlertNotification(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(ALERT_NOTIFICATION_ID)
        } catch (_: Exception) {}
    }
}
