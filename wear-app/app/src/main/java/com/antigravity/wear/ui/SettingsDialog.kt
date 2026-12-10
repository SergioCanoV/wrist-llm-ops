package com.antigravity.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.CompactButton
import androidx.wear.compose.material.Text
import com.antigravity.wear.data.PreferencesManager
import com.antigravity.wear.ui.theme.CyberCyan
import com.antigravity.wear.ui.theme.CyberRed
import com.antigravity.wear.ui.theme.DeepBlack
import com.antigravity.wear.ui.theme.NeonGreen

@Composable
fun SettingsDialog(
    prefs: PreferencesManager,
    isBackgroundEnabled: Boolean,
    onToggleBackground: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onTestPing: () -> Unit
) {
    val isTunnel = prefs.serverUrl.isNotBlank()
    val hasIp = prefs.serverIp.isNotBlank()
    val displayUrl = when {
        isTunnel -> prefs.serverUrl
        hasIp -> "${prefs.serverIp}:${prefs.serverPort}"
        else -> "Sin configurar (sync-watch)"
    }
    val hasToken = prefs.authToken.isNotBlank()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepBlack)
            .padding(horizontal = 14.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = if (isTunnel) "🌐 Cloudflare Remoto" else "📡 Servidor Local PC",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (isTunnel) NeonGreen else CyberCyan
        )

        Text(
            text = displayUrl,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(vertical = 2.dp)
        )

        Text(
            text = if (hasToken) "🔑 Token: Protegido" else "⚠️ Sin Token",
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (hasToken) Color(0xFFFFD600) else CyberRed,
            modifier = Modifier.padding(bottom = 4.dp)
        )

        Button(
            onClick = { onToggleBackground(!isBackgroundEnabled) },
            colors = ButtonDefaults.secondaryButtonColors(
                backgroundColor = if (isBackgroundEnabled) NeonGreen.copy(alpha = 0.22f) else Color(0xFF263345)
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .height(30.dp)
                .padding(bottom = 2.dp)
        ) {
            Text(
                text = if (isBackgroundEnabled) "🔔 Notif. cerrada: ON" else "🔕 Notif. cerrada: OFF",
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = if (isBackgroundEnabled) NeonGreen else Color(0xFFB0BEC5),
                maxLines = 1
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            CompactButton(
                onClick = onTestPing,
                colors = ButtonDefaults.primaryButtonColors(backgroundColor = CyberCyan)
            ) {
                Text("Ping", fontSize = 10.sp, color = DeepBlack, fontWeight = FontWeight.Bold)
            }

            CompactButton(
                onClick = onDismiss,
                colors = ButtonDefaults.secondaryButtonColors(backgroundColor = Color(0xFF263345))
            ) {
                Text("Listo", fontSize = 10.sp, color = Color.White)
            }
        }
    }
}
