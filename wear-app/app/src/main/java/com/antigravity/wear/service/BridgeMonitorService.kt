package com.antigravity.wear.service

import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.antigravity.wear.ConfigReceiver
import com.antigravity.wear.data.ApiClient
import com.antigravity.wear.data.PendingRequest
import com.antigravity.wear.data.PreferencesManager
import com.antigravity.wear.ui.HapticHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Servicio en segundo plano (Foreground Service) que mantiene conexión continua
 * con el servidor puente PC (vía SSE en tiempo real + polling adaptativo de respaldo),
 * generando notificaciones tipo WhatsApp aunque la app esté cerrada en el Pixel Watch.
 */
class BridgeMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var prefs: PreferencesManager
    private lateinit var apiClient: ApiClient
    private lateinit var haptics: HapticHelper

    private val wakeupChannel = Channel<Unit>(Channel.CONFLATED)
    private var countdownJob: Job? = null
    private var sseJob: Job? = null
    private var currentSseCall: Call? = null

    private var lastSeenRequestId: String? = null
    private var lastReportedConnectionState: Boolean? = null
    private val locallyHandledIds = LinkedHashSet<String>()

    // Cliente OkHttp dedicado para stream Server-Sent Events (/api/events, heartbeat cada 15s)
    private val sseClient = OkHttpClient.Builder()
        .connectTimeout(4000, TimeUnit.MILLISECONDS)
        .readTimeout(28000, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val configUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Si cambia la URL del túnel o IP por ADB, reiniciar stream SSE de inmediato
            currentSseCall?.cancel()
            wakeupChannel.trySend(Unit)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = PreferencesManager(this)
        apiClient = ApiClient(prefs)
        haptics = HapticHelper(this)

        startForegroundSafely(isConnected = false)
        BridgeStateHolder.isServiceRunning = true

        val filter = IntentFilter(ConfigReceiver.ACTION_SET_CONFIG)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(configUpdateReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(configUpdateReceiver, filter)
        }

        startSseLoop()
        startSyncLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                prefs.backgroundServiceEnabled = false
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_MARK_HANDLED -> {
                val handledId = intent.getStringExtra(EXTRA_HANDLED_ID)
                if (!handledId.isNullOrBlank()) {
                    synchronized(locallyHandledIds) {
                        locallyHandledIds.add(handledId)
                        if (locallyHandledIds.size > 30) {
                            locallyHandledIds.remove(locallyHandledIds.first())
                        }
                    }
                    if (lastSeenRequestId == handledId) {
                        stopCountdown()
                    }
                }
                wakeupChannel.trySend(Unit)
            }
            ACTION_FORCE_PING -> {
                wakeupChannel.trySend(Unit)
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        BridgeStateHolder.isServiceRunning = false
        currentSseCall?.cancel()
        stopCountdown()
        try {
            unregisterReceiver(configUpdateReceiver)
        } catch (_: Exception) {}
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafely(isConnected: Boolean) {
        val notification = AlertNotificationHelper.buildOngoingServiceNotification(this, isConnected)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    AlertNotificationHelper.ONGOING_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(AlertNotificationHelper.ONGOING_NOTIFICATION_ID, notification)
            }
            lastReportedConnectionState = isConnected
        } catch (e: Exception) {
            Log.e("BridgeMonitorService", "No se pudo iniciar startForeground: ${e.message}")
        }
    }

    private fun updateOngoingNotificationIfChanged(isConnected: Boolean) {
        if (lastReportedConnectionState == isConnected) return
        lastReportedConnectionState = isConnected
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notif = AlertNotificationHelper.buildOngoingServiceNotification(this, isConnected)
            nm.notify(AlertNotificationHelper.ONGOING_NOTIFICATION_ID, notif)
        } catch (_: Exception) {}
    }

    /**
     * Escucha eventos instantáneos por SSE (/api/events) para despertar en <100ms
     * cuando llega un comando nuevo desde Antigravity, sin gastar batería en polling rápido.
     */
    private fun startSseLoop() {
        sseJob = serviceScope.launch {
            while (isActive) {
                val base = prefs.baseUrl
                if (base.isBlank()) {
                    delay(4000L)
                    continue
                }
                val url = "$base/api/events"
                try {
                    val reqBuilder = Request.Builder()
                        .url(url)
                        .header("Accept", "text/event-stream")
                    if (prefs.authToken.isNotEmpty()) {
                        reqBuilder.header("X-Watch-Token", prefs.authToken)
                    }

                    val call = sseClient.newCall(reqBuilder.build())
                    currentSseCall = call

                    call.execute().use { response ->
                        if (response.isSuccessful) {
                            val source = response.body?.source()
                            while (isActive && source != null && !source.exhausted()) {
                                val line = source.readUtf8Line() ?: break
                                if (line.startsWith("event:")) {
                                    val eventName = line.removePrefix("event:").trim()
                                    if (eventName == "new_request" ||
                                        eventName == "request_resolved" ||
                                        eventName == "request_timeout" ||
                                        eventName == "connected"
                                    ) {
                                        wakeupChannel.trySend(Unit)
                                    }
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.d("BridgeMonitorService", "SSE reconectando (${e.message})")
                }
                delay(4000L)
            }
        }
    }

    /**
     * Bucle principal de sincronización con fallback dual (Cloudflare -> Wi-Fi Local -> UDP LAN).
     */
    private fun startSyncLoop() {
        serviceScope.launch {
            while (isActive) {
                val result = apiClient.getPendingRequests()
                if (result.isSuccess) {
                    val list = result.getOrNull().orEmpty()
                    val head = list.firstOrNull { req ->
                        synchronized(locallyHandledIds) { !locallyHandledIds.contains(req.id) }
                    }

                    withContext(Dispatchers.Main) {
                        BridgeStateHolder.isConnected = true
                    }
                    updateOngoingNotificationIfChanged(true)

                    if (head != null && head.id != lastSeenRequestId) {
                        lastSeenRequestId = head.id
                        onNewPendingRequestArrived(head)
                    } else if (head == null && BridgeStateHolder.activeRequest != null) {
                        lastSeenRequestId = null
                        stopCountdown()
                        withContext(Dispatchers.Main) {
                            BridgeStateHolder.activeRequest = null
                        }
                        AlertNotificationHelper.dismissCommandAlertNotification(this@BridgeMonitorService)
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        BridgeStateHolder.isConnected = false
                    }
                    updateOngoingNotificationIfChanged(false)
                }

                // Espera reactiva: 1.5s si la app está abierta en pantalla, 3.5s en segundo plano
                // (despertando al instante si SSE emite un evento nuevo)
                val waitMs = if (BridgeStateHolder.isActivityVisible) 1500L else 3500L
                withTimeoutOrNull(waitMs) {
                    wakeupChannel.receive()
                }
            }
        }
    }

    private suspend fun onNewPendingRequestArrived(request: PendingRequest) {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val userLookingAtOpenApp = BridgeStateHolder.isActivityVisible && pm.isInteractive

        withContext(Dispatchers.Main) {
            BridgeStateHolder.activeRequest = request
        }
        startCountdown(request.id)
        wakeUpWatchScreen()
        haptics.alertPrompt()

        // Si la app está cerrada, en la esfera del reloj o con pantalla en reposo,
        // lanzar notificación flotante tipo WhatsApp con botones ✓ Sí / ✕ No / 🎤
        if (!userLookingAtOpenApp) {
            AlertNotificationHelper.showCommandAlertNotification(this, request)
        }
    }

    private fun startCountdown(requestId: String) {
        countdownJob?.cancel()
        serviceScope.launch(Dispatchers.Main) {
            BridgeStateHolder.remainingSeconds = 120
        }
        countdownJob = serviceScope.launch {
            var rem = 120
            while (isActive && rem > 0 && BridgeStateHolder.activeRequest?.id == requestId) {
                delay(1000L)
                rem--
                withContext(Dispatchers.Main) {
                    BridgeStateHolder.remainingSeconds = rem
                }
                if (rem <= 0 && BridgeStateHolder.activeRequest?.id == requestId) {
                    lastSeenRequestId = null
                    withContext(Dispatchers.Main) {
                        BridgeStateHolder.activeRequest = null
                    }
                    AlertNotificationHelper.dismissCommandAlertNotification(this@BridgeMonitorService)
                }
            }
        }
    }

    private fun stopCountdown() {
        countdownJob?.cancel()
        countdownJob = null
    }

    @Suppress("DEPRECATION")
    private fun wakeUpWatchScreen() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            val wl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "Antigravity:ServiceWakeLock"
            )
            wl.acquire(8000L)
        } catch (_: Exception) {}
    }

    companion object {
        const val ACTION_START = "com.antigravity.wear.ACTION_START_MONITOR"
        const val ACTION_STOP = "com.antigravity.wear.ACTION_STOP_MONITOR"
        const val ACTION_MARK_HANDLED = "com.antigravity.wear.ACTION_MARK_HANDLED"
        const val ACTION_FORCE_PING = "com.antigravity.wear.ACTION_FORCE_PING"
        private const val EXTRA_HANDLED_ID = "extra_handled_id"

        fun startIfEnabled(context: Context) {
            val prefs = PreferencesManager(context)
            if (!prefs.backgroundServiceEnabled) return
            start(context)
        }

        fun start(context: Context) {
            try {
                val intent = Intent(context, BridgeMonitorService::class.java).apply {
                    action = ACTION_START
                }
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.w("BridgeMonitorService", "No se pudo iniciar ForegroundService desde este contexto: ${e.message}")
            }
        }

        fun stop(context: Context) {
            try {
                val intent = Intent(context, BridgeMonitorService::class.java)
                context.stopService(intent)
            } catch (_: Exception) {}
        }

        fun notifyRequestHandledLocally(context: Context, requestId: String) {
            if (!BridgeStateHolder.isServiceRunning) return
            try {
                val intent = Intent(context, BridgeMonitorService::class.java).apply {
                    action = ACTION_MARK_HANDLED
                    putExtra(EXTRA_HANDLED_ID, requestId)
                }
                context.startService(intent)
            } catch (_: Exception) {}
        }

        fun triggerImmediateSync(context: Context) {
            if (!BridgeStateHolder.isServiceRunning) return
            try {
                val intent = Intent(context, BridgeMonitorService::class.java).apply {
                    action = ACTION_FORCE_PING
                }
                context.startService(intent)
            } catch (_: Exception) {}
        }
    }
}
