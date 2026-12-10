package com.antigravity.wear.engine

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * 100% Original, DMCA-Safe Pixel-Art Matrices for the Cyber-Guardian Bot:
 *   - Stage 1: Sentinel Bot (Cyan/Cobalt tactical bot)
 *   - Stage 2: Aegis Prime (Solar-Gold/Crimson armored guardian)
 */
object PixelSprites {

    val SentinelPalette = mapOf(
        '.' to Color.Transparent,
        'K' to Color(0xFF070B12),
        'C' to Color(0xFF00E5FF),
        'W' to Color(0xFFF0FAFF),
        'B' to Color(0xFF1E88E5),
        'D' to Color(0xFF0D47A1),
        'S' to Color(0xFFB0BEC5),
        'G' to Color(0xFF00E676),
        'Y' to Color(0xFFFFD600)
    )

    val SentinelMap = listOf(
        ".........KK...........",
        "........KYYK..........",
        ".........KK...........",
        "......KKKKKKKK........",
        "....KKCCCCCCCCKK......",
        "...KBBBBBBBBBBBBK.....",
        "..KBBWWWWBBBBBBBBK....",
        "..KBKKKKKKKKBBDDBK....",
        "..KBKCCWWCCKBBDDDBK...",
        "..KBKCCCCCCKBBDDDBK...",
        "..KBKKKKKKKKBBDDBK....",
        "...KBBBBBBBBBBBBK.....",
        "....KKKKKKKKKKKK......",
        "...KSSKBBBBBBKSSK.....",
        "..KSSSKBBGGBBKSSSK....",
        "..KDDDKBBGGBBKDDDK....",
        "...KK.KBBBBBBK.KK.....",
        "......KDDDDDDK........",
        ".....KBBK..KDDK.......",
        "....KBBBK...KDDK......",
        "...KSSSSK...KSSSK.....",
        "...KKKKKK...KKKKK....."
    )

    val SentinelSleepMap = listOf(
        "..........................",
        "..........................",
        ".......KK.................",
        "......KCCK................",
        ".......KK.KKKKKKKK........",
        "........KKBBBBBBBBKK......",
        ".......KBBWWWWBBBBBBKK....",
        "......KBKKKKKKKKBBDDDBK...",
        "......KBKDDDDDDKBBDDDDBK..",
        "......KBKCCCCCCKBBDDDDBK..",
        "......KBKKKKKKKKBBBBBBK...",
        ".....KSSKBBBBBBBBBGGBBK...",
        "....KSSSKDDDDDDDDDDDDK....",
        "....KSSSSSSSSSSSSSSSSK....",
        ".....KKKKKKKKKKKKKKKK.....",
        ".........................."
    )

    val AegisPalette = mapOf(
        '.' to Color.Transparent,
        'K' to Color(0xFF090A10),
        'Y' to Color(0xFFFFD600),
        'O' to Color(0xFFFF9100),
        'R' to Color(0xFFFF1744),
        'D' to Color(0xFF9B0026),
        'W' to Color(0xFFFFFFFF),
        'C' to Color(0xFF00E5FF),
        'S' to Color(0xFFCFD8DC)
    )

    val AegisMap = listOf(
        "........KK....KK..........",
        ".......KYYK..KYYK.........",
        "......KYYYYKKYYYYK........",
        ".....KYYYYYYYYYYYYK.......",
        "....KRRRRRKKKKRRRRRK......",
        "...KRRRRWWKYYKRRRRRRK.....",
        "...KRRKKKKKKKKRRRRDDK..KK.",
        "...KRRKCCWWCCKRRRDDDK.KOOK",
        "...KRRKKKKKKKKRRRDDDK.KYYK",
        "....KRRRRRRRRRRRRDDKKKOYYK",
        "..KKKSSSSSSSSSSSSKKKKOOYYK",
        ".KOOOKRRRRRRRRRRKOOOKOYYK.",
        "KOYYOKRRRWCCWRRRKOOOKYYK..",
        "KOYYOKRRRCCWWCRRKDDDKYK...",
        ".KKKK.KRRRRRRRRK.KKKKK....",
        "......KDDDDDDDDK..........",
        ".....KRRRK..KDDDK.........",
        "....KRRRRK...KDDDK........",
        "...KYYYYK.....KYYYK.......",
        "..KSSSSSK.....KSSSSK......",
        "..KKKKKKK.....KKKKKK......"
    )

    val AegisSleepMap = listOf(
        "..............................",
        "......KK...KK.................",
        ".....KYYK.KYYK................",
        "....KYYYYYYYYYK...KKKKKK......",
        "...KRRRRRRRRRRKKKKOOOOOOKK....",
        "..KRRKKKKKKKKRRRRROOYYYYOOK...",
        "..KRRKDDDDDDKRRRRRROOYYYYOK...",
        "..KRRKYYYYYYKRRRRDDDKKKKKK....",
        "..KRRKKKKKKKKRRRRWCCWDDDDK....",
        "..KSSSRRRRRRRRRRRCCWWDDDDK....",
        ".KSSSSDDDDDDDDDDDDDDDDDDK.....",
        ".KYYYYSSSSSSSSSSSSSSSSSSK.....",
        "..KKKKKKKKKKKKKKKKKKKKKK......",
        ".............................."
    )

    fun drawSpriteMap(
        drawScope: DrawScope,
        map: List<String>,
        palette: Map<Char, Color>,
        originX: Float,
        originY: Float,
        pixelSize: Float,
        flipX: Boolean = false
    ) {
        val totalCols = map.maxOfOrNull { it.length } ?: 0
        val totalRows = map.size

        for (row in 0 until totalRows) {
            val line = map[row]
            for (col in line.indices) {
                val ch = line[col]
                val color = palette[ch] ?: continue
                if (color == Color.Transparent) continue

                val drawCol = if (flipX) (totalCols - 1 - col) else col
                val x = originX + drawCol * pixelSize
                val y = originY + row * pixelSize

                drawScope.drawRect(
                    color = color,
                    topLeft = Offset(x, y),
                    size = Size(pixelSize, pixelSize)
                )
            }
        }
    }
}
