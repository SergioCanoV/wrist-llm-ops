package com.antigravity.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.antigravity.wear.data.PendingRequest
import com.antigravity.wear.data.PreferencesManager
import com.antigravity.wear.engine.PetController
import com.antigravity.wear.ui.theme.CyberCyan
import com.antigravity.wear.ui.theme.CyberRed
import com.antigravity.wear.ui.theme.DeepBlack
import com.antigravity.wear.ui.theme.NeonGreen

@Composable
fun MainWearScreen(
    controller: PetController,
    activeRequest: PendingRequest?,
    isConnected: Boolean,
    prefs: PreferencesManager,
    remainingSeconds: Int,
    isBackgroundEnabled: Boolean,
    onToggleBackground: (Boolean) -> Unit,
    onApprove: (PendingRequest) -> Unit,
    onDeny: (PendingRequest, String?) -> Unit,
    onVoiceDictate: (PendingRequest) -> Unit,
    onTestPing: () -> Unit
) {
    var showSettings by remember { mutableStateOf(false) }

    Scaffold(
        timeText = { TimeText() },
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DeepBlack)
        ) {
            if (showSettings) {
                SettingsDialog(
                    prefs = prefs,
                    isBackgroundEnabled = isBackgroundEnabled,
                    onToggleBackground = onToggleBackground,
                    onDismiss = { showSettings = false },
                    onTestPing = onTestPing
                )
            } else if (activeRequest == null) {
                // ==========================================
                // ESTADO 1: EN REPOSO (CYBER PET LIBRE)
                // ==========================================
                Box(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Mascota interactiva en pantalla completa circular (Tamaño Grande)
                    PetCanvas(
                        controller = controller,
                        isCompact = false,
                        modifier = Modifier.fillMaxSize(),
                        onPetTapped = { controller.wakeUp() },
                        onPetLongPressed = { showSettings = true }
                    )

                    // Indicador discreto de conexión en la parte inferior
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (isConnected) NeonGreen else CyberRed)
                        )
                    }
                }
            } else {
                // ==========================================
                // ESTADO 2: ALERTA ACTIVA (MAXIMO ESPACIO PARA MENSAJE Y BOTONES)
                // ==========================================
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 10.dp, end = 10.dp, top = 22.dp, bottom = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Header de alerta con Cuenta Regresiva de 120s
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "¡Autorizar! ",
                            color = Color(0xFFFFD600),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "⏳ ${remainingSeconds}s",
                            color = if (remainingSeconds <= 20) CyberRed else CyberCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    // Tarjeta del comando ampliada (ocupa el centro sin Cyber Pet)
                    CommandCard(
                        request = activeRequest,
                        modifier = Modifier.weight(1f)
                    )

                    // Botones Táctiles de Acción bien centrados sobre la curva inferior
                    Row(
                        modifier = Modifier
                            .fillMaxWidth(0.84f)
                            .height(42.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Botón Aprobar
                        Button(
                            onClick = { onApprove(activeRequest) },
                            colors = ButtonDefaults.primaryButtonColors(
                                backgroundColor = NeonGreen,
                                contentColor = DeepBlack
                            ),
                            shape = RoundedCornerShape(21.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                        ) {
                            Text(
                                text = "✓ Sí",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }

                        // Botón Rechazar
                        Button(
                            onClick = { onDeny(activeRequest, null) },
                            colors = ButtonDefaults.secondaryButtonColors(
                                backgroundColor = CyberRed,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(21.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                        ) {
                            Text(
                                text = "✕ No",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }

                        // Botón Micrófono (Dictar motivo por voz)
                        Button(
                            onClick = { onVoiceDictate(activeRequest) },
                            colors = ButtonDefaults.secondaryButtonColors(
                                backgroundColor = Color(0xFF1E2838),
                                contentColor = CyberCyan
                            ),
                            shape = CircleShape,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Text(
                                text = "🎤",
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
