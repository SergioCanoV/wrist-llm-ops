package com.antigravity.wear.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.antigravity.wear.R
import com.antigravity.wear.engine.GuardianStage
import com.antigravity.wear.engine.PetController
import com.antigravity.wear.engine.PetState
import com.antigravity.wear.engine.PixelSprites
import kotlinx.coroutines.delay
import kotlin.math.sin

/**
 * Carga primero un sprite personalizado opcional desde `assets/custom/<customName>` (ignorado en Git)
 * y, si no existe, utiliza el sprite original Cyber-Guardian libre de derechos (`@DrawableRes`).
 */
private fun loadSpriteWithCustomOverride(
    context: Context,
    customAssetName: String,
    @DrawableRes defaultResId: Int
): ImageBitmap? {
    try {
        context.assets.open("custom/$customAssetName").use { stream ->
            BitmapFactory.decodeStream(stream)?.let { return it.asImageBitmap() }
        }
    } catch (_: Exception) {
        // Sin override personalizado: usar sprite original integrado
    }
    return BitmapFactory.decodeResource(context.resources, defaultResId)?.asImageBitmap()
}

@Composable
fun PetCanvas(
    controller: PetController,
    modifier: Modifier = Modifier,
    isCompact: Boolean = false,
    onPetTapped: () -> Unit = {},
    onPetLongPressed: () -> Unit = {}
) {
    val context = LocalContext.current

    // Etapa 1: Sentinel Bot (o override local custom/stage1_*.png)
    val stage1L1 = remember { loadSpriteWithCustomOverride(context, "stage1_walk_left_1.png", R.drawable.sentinel_walk_left_1) }
    val stage1L2 = remember { loadSpriteWithCustomOverride(context, "stage1_walk_left_2.png", R.drawable.sentinel_walk_left_2) }
    val stage1R1 = remember { loadSpriteWithCustomOverride(context, "stage1_walk_right_1.png", R.drawable.sentinel_walk_right_1) }
    val stage1R2 = remember { loadSpriteWithCustomOverride(context, "stage1_walk_right_2.png", R.drawable.sentinel_walk_right_2) }
    val stage1Sleep = remember { loadSpriteWithCustomOverride(context, "stage1_sleeping.png", R.drawable.sentinel_sleeping) }

    // Etapa 2: Aegis Prime (o override local custom/stage2_*.png)
    val stage2L1 = remember { loadSpriteWithCustomOverride(context, "stage2_walk_left_1.png", R.drawable.aegis_walk_left_1) }
    val stage2L2 = remember { loadSpriteWithCustomOverride(context, "stage2_walk_left_2.png", R.drawable.aegis_walk_left_2) }
    val stage2R1 = remember { loadSpriteWithCustomOverride(context, "stage2_walk_right_1.png", R.drawable.aegis_walk_right_1) }
    val stage2R2 = remember { loadSpriteWithCustomOverride(context, "stage2_walk_right_2.png", R.drawable.aegis_walk_right_2) }
    val stage2Sleep = remember { loadSpriteWithCustomOverride(context, "stage2_sleeping.png", R.drawable.aegis_sleeping) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(33L)
            controller.updateTick()
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = { onPetLongPressed() },
                    onTap = {
                        controller.wakeUp()
                        onPetTapped()
                    }
                )
            }
    ) {
        val width = size.width
        val height = size.height
        val isSleep = controller.state == PetState.SLEEP
        val isStep2 = (controller.frameTick / 7) % 2 == 1
        val stage = controller.stage

        when (stage) {
            GuardianStage.SENTINEL -> {
                if (isSleep) {
                    val sleepW = if (isCompact) 80f else 170f
                    val sleepH = sleepW * (196f / 280f)
                    val breathY = sin(controller.sleepBreathTick) * 2.5f
                    val originX = (width - sleepW) / 2f
                    val originY = if (isCompact) (height - sleepH) / 2f + breathY else height * 0.40f + breathY

                    if (stage1Sleep != null) {
                        drawImage(
                            image = stage1Sleep,
                            dstOffset = IntOffset(originX.toInt(), originY.toInt()),
                            dstSize = IntSize(sleepW.toInt(), sleepH.toInt())
                        )
                    } else {
                        PixelSprites.drawSpriteMap(
                            drawScope = this,
                            map = PixelSprites.SentinelSleepMap,
                            palette = PixelSprites.SentinelPalette,
                            originX = originX,
                            originY = originY,
                            pixelSize = if (isCompact) 2.5f else 5.5f
                        )
                    }

                    val headX = originX + sleepW * 0.80f
                    val headY = originY + sleepH * 0.18f
                    drawFloatingZzz(headX, headY, controller.frameTick, isCompact)
                } else {
                    val targetW = if (isCompact) 65f else 165f
                    val targetH = targetW

                    val bobbingY = when (controller.state) {
                        PetState.WALK -> if (isStep2) -4f else 0f
                        PetState.ALERT -> sin(controller.frameTick * 0.4f) * (if (isCompact) 3f else 6f)
                        else -> 0f
                    }

                    val x = (width - targetW) * controller.posX
                    val y = if (isCompact) (height - targetH) / 2f + bobbingY else height * 0.32f + bobbingY

                    val currentFrame: ImageBitmap? = if (controller.movingRight) {
                        if (isStep2) stage1R2 else stage1R1
                    } else {
                        if (isStep2) stage1L2 else stage1L1
                    }

                    if (currentFrame != null) {
                        drawImage(
                            image = currentFrame,
                            dstOffset = IntOffset(x.toInt(), y.toInt()),
                            dstSize = IntSize(targetW.toInt(), targetH.toInt())
                        )
                    } else {
                        val pixelSize = if (isCompact) 2.2f else 5.2f
                        PixelSprites.drawSpriteMap(
                            drawScope = this,
                            map = PixelSprites.SentinelMap,
                            palette = PixelSprites.SentinelPalette,
                            originX = x,
                            originY = y,
                            pixelSize = pixelSize,
                            flipX = controller.movingRight
                        )
                    }
                }
            }
            GuardianStage.AEGIS -> {
                if (isSleep) {
                    val sleepW = if (isCompact) 90f else 185f
                    val sleepH = sleepW * (171f / 280f)
                    val breathY = sin(controller.sleepBreathTick) * 2.5f
                    val originX = (width - sleepW) / 2f
                    val originY = if (isCompact) (height - sleepH) / 2f + breathY else height * 0.38f + breathY

                    if (stage2Sleep != null) {
                        drawImage(
                            image = stage2Sleep,
                            dstOffset = IntOffset(originX.toInt(), originY.toInt()),
                            dstSize = IntSize(sleepW.toInt(), sleepH.toInt())
                        )
                    } else {
                        PixelSprites.drawSpriteMap(
                            drawScope = this,
                            map = PixelSprites.AegisSleepMap,
                            palette = PixelSprites.AegisPalette,
                            originX = originX,
                            originY = originY,
                            pixelSize = if (isCompact) 2.4f else 5.2f
                        )
                    }

                    val headX = originX + sleepW * 0.82f
                    val headY = originY + sleepH * 0.18f
                    drawFloatingZzz(headX, headY, controller.frameTick, isCompact)
                } else {
                    val targetW = if (isCompact) 70f else 175f
                    val targetH = targetW

                    val bobbingY = when (controller.state) {
                        PetState.WALK -> if (isStep2) -4f else 0f
                        PetState.ALERT -> sin(controller.frameTick * 0.4f) * (if (isCompact) 3f else 6f)
                        else -> 0f
                    }

                    val x = (width - targetW) * controller.posX
                    val y = if (isCompact) (height - targetH) / 2f + bobbingY else height * 0.30f + bobbingY

                    val currentFrame: ImageBitmap? = if (controller.movingRight) {
                        if (isStep2) stage2R2 else stage2R1
                    } else {
                        if (isStep2) stage2L2 else stage2L1
                    }

                    if (currentFrame != null) {
                        drawImage(
                            image = currentFrame,
                            dstOffset = IntOffset(x.toInt(), y.toInt()),
                            dstSize = IntSize(targetW.toInt(), targetH.toInt())
                        )
                    } else {
                        val pixelSize = if (isCompact) 2.2f else 5.0f
                        PixelSprites.drawSpriteMap(
                            drawScope = this,
                            map = PixelSprites.AegisMap,
                            palette = PixelSprites.AegisPalette,
                            originX = x,
                            originY = y,
                            pixelSize = pixelSize,
                            flipX = controller.movingRight
                        )
                    }
                }
            }
        }

        if (controller.state == PetState.DENY) {
            val cx = width / 2f
            val cy = height / 2f
            drawLine(
                color = Color(0xFFFF3D71),
                start = Offset(cx - 24f, cy - 24f),
                end = Offset(cx + 24f, cy + 24f),
                strokeWidth = 6f
            )
            drawLine(
                color = Color(0xFFFF3D71),
                start = Offset(cx + 24f, cy - 24f),
                end = Offset(cx - 24f, cy + 24f),
                strokeWidth = 6f
            )
        }

        if (controller.state == PetState.EVOLVING) {
            val ringRadius = (controller.frameTick % 30) * (width * 0.015f)
            drawCircle(
                color = Color(0xFFFFD600).copy(alpha = 0.6f),
                radius = ringRadius,
                center = Offset(width / 2f, height / 2f)
            )
        }
    }
}

private fun DrawScope.drawFloatingZzz(headX: Float, headY: Float, tick: Int, isCompact: Boolean = false) {
    val scale = if (isCompact) 0.65f else 1.0f
    val time = tick * 0.05f
    for (i in 0..2) {
        val offset = (time + i * 0.9f) % 2.7f
        val progress = offset / 2.7f
        val zX = headX + offset * 18f * scale
        val zY = headY - offset * 28f * scale
        val alpha = (1.0f - progress).coerceIn(0f, 1f)
        val zSize = (9f + i * 3.5f) * scale
        val strokeW = (2.4f + i * 0.6f) * scale

        val path = Path().apply {
            moveTo(zX, zY)
            lineTo(zX + zSize, zY)
            lineTo(zX, zY + zSize)
            lineTo(zX + zSize, zY + zSize)
        }

        drawPath(
            path = path,
            color = Color(0xFF00E5FF).copy(alpha = alpha * 0.55f),
            style = Stroke(width = strokeW * 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        drawPath(
            path = path,
            color = Color(0xFFFFFFFF).copy(alpha = alpha),
            style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
