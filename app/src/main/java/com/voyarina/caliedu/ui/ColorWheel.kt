package com.voyarina.caliedu.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voyarina.caliedu.data.Monet
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 自定义颜色：色环上角度定色相、半径定饱和度，滑条调明度；底部实时预览，#应用 才写回种子色。
 */
@Composable
internal fun ColorWheelScreen(
    initial: Int,
    onApply: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val skin = LocalSkin.current
    val start = remember(initial) { argbToHsv(initial) }
    var hue by remember(initial) { mutableFloatStateOf(start[0]) }
    var sat by remember(initial) { mutableFloatStateOf(start[1]) }
    var value by remember(initial) { mutableFloatStateOf(start[2]) }
    val current = hsvToArgb(hue, sat, value)
    val hueStops = remember {
        List(13) { i -> Color(hsvToArgb(i * 30f, 1f, 1f)) }
    }
    val shape = RoundedCornerShape(skin.radiusChoice)

    Column(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
            .padding(horizontal = 22.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        PageHeader("自定义颜色", onBack)

        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            val diameter = minOf(maxWidth, maxHeight, 300.dp)
            Canvas(
                Modifier
                    .size(diameter)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val radius = minOf(size.width, size.height) / 2f

                            fun pick(p: Offset) {
                                val dx = p.x - cx
                                val dy = p.y - cy
                                val dist = hypot(dx, dy)
                                sat = (dist / radius).coerceIn(0f, 1f)
                                // 圆心附近色相没有意义，保留上一次的值，免得抖
                                if (dist > 1f) {
                                    val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                                    hue = ((deg % 360f) + 360f) % 360f
                                }
                            }

                            pick(down.position)
                            down.consume()
                            drag(down.id) { change ->
                                pick(change.position)
                                change.consume()
                            }
                        }
                    }
            ) {
                val radius = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                // 底：色相扫掠环（角度 = 色相）
                drawCircle(
                    brush = Brush.sweepGradient(colors = hueStops, center = center),
                    radius = radius,
                    center = center,
                )
                // 中心白 → 边缘透明：半径 = 饱和度（HSV value 固定 1）
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White, Color.White.copy(alpha = 0f)),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )
                // 明度：整体压一层黑
                if (value < 0.999f) {
                    drawCircle(
                        color = Color.Black.copy(alpha = 1f - value),
                        radius = radius,
                        center = center,
                    )
                }
                drawCircle(
                    color = skin.line,
                    radius = radius - 0.5.dp.toPx(),
                    center = center,
                    style = Stroke(1.dp.toPx()),
                )
                // 选择点：黑圈垫底 + 白圈，压在任何底色上都看得见
                val angle = Math.toRadians(hue.toDouble())
                val marker = Offset(
                    center.x + (radius * sat * cos(angle)).toFloat(),
                    center.y + (radius * sat * sin(angle)).toFloat(),
                )
                drawCircle(
                    color = Color.Black.copy(alpha = 0.35f),
                    radius = 11.dp.toPx(),
                    center = marker,
                    style = Stroke(width = 5.dp.toPx()),
                )
                drawCircle(
                    color = Color.White,
                    radius = 10.dp.toPx(),
                    center = marker,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Brightness6,
                contentDescription = "明度",
                tint = skin.sub,
                modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(12.dp))
            Slider(
                value = value,
                onValueChange = { value = it },
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = skin.accent,
                    activeTrackColor = skin.accent,
                    inactiveTrackColor = skin.line,
                ),
            )
        }
        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(current))
                    .border(0.5.dp, skin.line, CircleShape)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                Monet.hex(current),
                fontFamily = skin.mono,
                fontSize = skin.bodySize,
                color = skin.text,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(skin.accent)
                    .clickable { onApply(current) }
                    .padding(horizontal = 22.dp, vertical = 10.dp)
            ) {
                Text(
                    "应用",
                    fontSize = skin.bodySize,
                    fontWeight = FontWeight.Medium,
                    color = skin.onAccent,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}

/** HSV → ARGB；h 0..360，s/v 0..1。 */
private fun hsvToArgb(h: Float, s: Float, v: Float): Int {
    val hh = ((h % 360f) + 360f) % 360f
    val c = v * s
    val x = c * (1f - kotlin.math.abs((hh / 60f) % 2f - 1f))
    val m = v - c
    val (r, g, b) = when {
        hh < 60f -> Triple(c, x, 0f)
        hh < 120f -> Triple(x, c, 0f)
        hh < 180f -> Triple(0f, c, x)
        hh < 240f -> Triple(0f, x, c)
        hh < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val ri = ((r + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    val gi = ((g + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    val bi = ((b + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
}

/** ARGB → [h, s, v]。 */
private fun argbToHsv(argb: Int): FloatArray {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val d = max - min
    var h = when {
        d == 0f -> 0f
        max == r -> 60f * (((g - b) / d) % 6f)
        max == g -> 60f * (((b - r) / d) + 2f)
        else -> 60f * (((r - g) / d) + 4f)
    }
    if (h < 0f) h += 360f
    val s = if (max == 0f) 0f else d / max
    return floatArrayOf(h, s, max)
}
