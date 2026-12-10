package com.antigravity.wear.service

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.antigravity.wear.data.PendingRequest

/**
 * Estado compartido entre BridgeMonitorService (segundo plano),
 * NotificationActionReceiver (botones en notificación) y MainActivity (UI).
 */
object BridgeStateHolder {
    var activeRequest by mutableStateOf<PendingRequest?>(null)
    var isConnected by mutableStateOf(false)
    var remainingSeconds by mutableIntStateOf(120)
    var isServiceRunning by mutableStateOf(false)
    var isActivityVisible by mutableStateOf(false)
    var lastDecisionFeedback by mutableStateOf<Pair<String, Long>?>(null)
}
