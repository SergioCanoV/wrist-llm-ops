package com.antigravity.wear

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.speech.RecognizerIntent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.antigravity.wear.data.ApiClient
import com.antigravity.wear.data.PreferencesManager
import com.antigravity.wear.engine.GuardianStage
import com.antigravity.wear.engine.PetController
import com.antigravity.wear.service.AlertNotificationHelper
import com.antigravity.wear.service.BridgeMonitorService
import com.antigravity.wear.service.BridgeStateHolder
import com.antigravity.wear.ui.HapticHelper
import com.antigravity.wear.ui.MainWearScreen
import com.antigravity.wear.ui.theme.AntigravityWearTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var prefs: PreferencesManager
    private lateinit var apiClient: ApiClient
    private lateinit var haptics: HapticHelper
    private lateinit var petController: PetController

    private var isBackgroundEnabled by mutableStateOf(true)
    private var pendingVoiceRequestId: String? = null
    private var fallbackLastSeenId: String? = null
    private var fallbackCountdownJob: Job? = null

    private val configReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val url = intent?.getStringExtra("url")
            val token = intent?.getStringExtra("token")
            val ip = intent?.getStringExtra("ip")
            if (!url.isNullOrBlank()) {
                prefs.serverUrl = url.trim()
            }
            if (!token.isNullOrBlank()) {
                prefs.authToken = token.trim()
            }
            if (!ip.isNullOrBlank()) {
                prefs.serverIp = ip.trim()
            }
            haptics.approveClick()
            testPing()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && prefs.backgroundServiceEnabled) {
            BridgeMonitorService.start(this)
        }
    }

    // Contrato para reconocimiento de voz nativo en Wear OS (cuando la app está abierta)
    private val voiceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val spokenText = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull() ?: "Rechazado por dictado de voz"
            val reqId = pendingVoiceRequestId
            if (reqId != null) {
                denyRequest(reqId, spokenText)
            }
        }
        pendingVoiceRequestId = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mantener reloj despierto e iluminar pantalla al recibir alertas
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        prefs = PreferencesManager(this)
        apiClient = ApiClient(prefs)
        haptics = HapticHelper(this)
        isBackgroundEnabled = prefs.backgroundServiceEnabled

        AlertNotificationHelper.ensureChannels(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            } else {
                BridgeMonitorService.startIfEnabled(this)
            }
        } else {
            BridgeMonitorService.startIfEnabled(this)
        }

        val initialStage = if (prefs.evolutionStage == "aegis") {
            GuardianStage.AEGIS
        } else {
            GuardianStage.SENTINEL
        }
        petController = PetController(initialStage)

        val filter = IntentFilter(ConfigReceiver.ACTION_SET_CONFIG)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(configReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(configReceiver, filter)
        }

        setContent {
            val currentRequest = BridgeStateHolder.activeRequest
            val connected = BridgeStateHolder.isConnected
            val remaining = BridgeStateHolder.remainingSeconds
            val feedback = BridgeStateHolder.lastDecisionFeedback

            LaunchedEffect(currentRequest?.id) {
                if (currentRequest != null) {
                    petController.onAlert()
                } else {
                    petController.wakeUp()
                }
            }

            LaunchedEffect(feedback?.second) {
                when (feedback?.first) {
                    "allow" -> petController.onApprove()
                    "deny" -> petController.onDeny()
                }
            }

            AntigravityWearTheme {
                MainWearScreen(
                    controller = petController,
                    activeRequest = currentRequest,
                    isConnected = connected,
                    prefs = prefs,
                    remainingSeconds = remaining,
                    isBackgroundEnabled = isBackgroundEnabled,
                    onToggleBackground = { enabled -> toggleBackgroundService(enabled) },
                    onApprove = { req -> approveRequest(req.id) },
                    onDeny = { req, reason -> denyRequest(req.id, reason) },
                    onVoiceDictate = { req -> startVoiceDictation(req.id) },
                    onTestPing = { testPing() }
                )
            }
        }

        startHousekeepingAndFallbackLoop()
    }

    override fun onResume() {
        super.onResume()
        BridgeStateHolder.isActivityVisible = true
        AlertNotificationHelper.dismissCommandAlertNotification(this)
        if (prefs.backgroundServiceEnabled && !BridgeStateHolder.isServiceRunning) {
            BridgeMonitorService.start(this)
        } else {
            BridgeMonitorService.triggerImmediateSync(this)
        }
    }

    override fun onPause() {
        BridgeStateHolder.isActivityVisible = false
        BridgeStateHolder.activeRequest?.let { pending ->
            AlertNotificationHelper.showCommandAlertNotification(this, pending)
        }
        super.onPause()
    }

    override fun onDestroy() {
        BridgeStateHolder.isActivityVisible = false
        try {
            unregisterReceiver(configReceiver)
        } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun toggleBackgroundService(enabled: Boolean) {
        prefs.backgroundServiceEnabled = enabled
        isBackgroundEnabled = enabled
        if (enabled) {
            haptics.approveClick()
            BridgeMonitorService.start(this)
        } else {
            haptics.denyClick()
            BridgeMonitorService.stop(this)
        }
    }

    /**
     * Gestiona evolución diaria del Cyber Pet y sirve como respaldo solo si el usuario
     * desactivó explícitamente el servicio de segundo plano.
     */
    private fun startHousekeepingAndFallbackLoop() {
        lifecycleScope.launch {
            while (true) {
                checkDailyScheduledEvolution()

                if (!BridgeStateHolder.isServiceRunning && !prefs.backgroundServiceEnabled) {
                    val result = apiClient.getPendingRequests()
                    if (result.isSuccess) {
                        BridgeStateHolder.isConnected = true
                        val head = result.getOrNull().orEmpty().firstOrNull()
                        if (head != null && head.id != fallbackLastSeenId) {
                            fallbackLastSeenId = head.id
                            BridgeStateHolder.activeRequest = head
                            startFallbackCountdown(head.id)
                            wakeUpWatchScreen()
                            haptics.alertPrompt()
                        } else if (head == null && BridgeStateHolder.activeRequest != null) {
                            fallbackCountdownJob?.cancel()
                            BridgeStateHolder.activeRequest = null
                            fallbackLastSeenId = null
                        }
                    } else {
                        BridgeStateHolder.isConnected = false
                    }
                }
                delay(1600L)
            }
        }
    }

    private fun startFallbackCountdown(requestId: String) {
        fallbackCountdownJob?.cancel()
        BridgeStateHolder.remainingSeconds = 120
        fallbackCountdownJob = lifecycleScope.launch {
            while (BridgeStateHolder.remainingSeconds > 0 && BridgeStateHolder.activeRequest?.id == requestId) {
                delay(1000L)
                BridgeStateHolder.remainingSeconds--
                if (BridgeStateHolder.remainingSeconds <= 0 && BridgeStateHolder.activeRequest?.id == requestId) {
                    BridgeStateHolder.activeRequest = null
                    fallbackLastSeenId = null
                }
            }
        }
    }

    private fun checkDailyScheduledEvolution() {
        val calendar = java.util.Calendar.getInstance()
        val hour = calendar.get(java.util.Calendar.HOUR_OF_DAY)
        val dayOfYear = calendar.get(java.util.Calendar.DAY_OF_YEAR)

        if (hour < 13 && prefs.lastEvolvedDay != dayOfYear && petController.stage == GuardianStage.AEGIS) {
            petController.stage = GuardianStage.SENTINEL
            prefs.evolutionStage = "sentinel"
        }

        if (hour >= 13 && prefs.lastEvolvedDay != dayOfYear && petController.stage == GuardianStage.SENTINEL) {
            prefs.lastEvolvedDay = dayOfYear
            prefs.evolutionStage = "aegis"
            petController.onEvolve()
        }
    }

    private fun approveRequest(id: String) {
        fallbackCountdownJob?.cancel()
        AlertNotificationHelper.dismissCommandAlertNotification(this)
        haptics.approveClick()
        petController.onApprove()
        BridgeStateHolder.activeRequest = null
        BridgeMonitorService.notifyRequestHandledLocally(this, id)

        prefs.incrementApproval()

        lifecycleScope.launch {
            apiClient.sendResponse(id, "allow", "Aprobado desde Pixel Watch")
        }
    }

    private fun denyRequest(id: String, reason: String?) {
        fallbackCountdownJob?.cancel()
        AlertNotificationHelper.dismissCommandAlertNotification(this)
        haptics.denyClick()
        petController.onDeny()
        BridgeStateHolder.activeRequest = null
        BridgeMonitorService.notifyRequestHandledLocally(this, id)

        lifecycleScope.launch {
            apiClient.sendResponse(id, "deny", reason ?: "Rechazado desde Pixel Watch")
        }
    }

    @Suppress("DEPRECATION")
    private fun wakeUpWatchScreen() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            val wl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "Antigravity:WatchWakeLock"
            )
            wl.acquire(8000L)
        } catch (_: Exception) {}
    }

    private fun startVoiceDictation(id: String) {
        pendingVoiceRequestId = id
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.speech_prompt))
        }
        try {
            voiceLauncher.launch(intent)
        } catch (e: Exception) {
            denyRequest(id, "Rechazado (micrófono no disponible)")
        }
    }

    private fun testPing() {
        lifecycleScope.launch {
            BridgeMonitorService.triggerImmediateSync(this@MainActivity)
            val res = apiClient.checkStatus()
            if (res.isSuccess) {
                haptics.approveClick()
                BridgeStateHolder.isConnected = true
            } else {
                haptics.denyClick()
                BridgeStateHolder.isConnected = false
            }
        }
    }
}
