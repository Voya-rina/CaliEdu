package com.voyarina.caliedu.ui

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Material You 的 scheme variant，调色板定义照 material-color-utilities 2021 规范。
 * key 与本地存档、Monet.STYLES 一致。
 */
internal enum class MonetVariant(val key: String) {
    TONAL_SPOT("TONAL_SPOT"),
    VIBRANT("VIBRANT"),
    EXPRESSIVE("EXPRESSIVE"),
    NEUTRAL("NEUTRAL"),
    FIDELITY("FIDELITY"),
    CONTENT("CONTENT"),
    RAINBOW("RAINBOW"),
    FRUIT_SALAD("FRUIT_SALAD"),
    MONOCHROME("MONOCHROMATIC"),
    ;

    companion object {
        fun of(key: String?): MonetVariant = entries.firstOrNull { it.key == key } ?: TONAL_SPOT
    }
}

/** 一条 tonal palette：固定色相与色度，按 tone（0–100，等同 Material 的 tone）取色。 */
internal class TonePalette(private val hue: Float, private val chroma: Float) {
    private val cache = HashMap<Int, Int>()

    fun tone(tone: Int): Int {
        val t = tone.coerceIn(0, 100)
        return cache.getOrPut(t) { lchToArgb(t.toFloat(), chroma, hue) }
    }
}

/**
 * 一个 Material You 配色方案：variant 决定 primary / secondary / tertiary / neutral /
 * neutralVariant 五条调色板（含 VIBRANT、EXPRESSIVE 的分段色相旋转），角色色再按
 * Material 3 的 tone 取值。色空间用 CIELAB LCh 近似 HCT——tone 就是 L*，色度与 HCT
 * 的 chroma 数值基本对齐（#6750A4 在 tone 40 下 C*≈51.5），超色域时把色度二分收敛到边界。
 */
internal class MonetScheme(seedRgb: Int, variant: MonetVariant, val dark: Boolean) {
    val primary: TonePalette
    val secondary: TonePalette
    val tertiary: TonePalette
    val neutral: TonePalette
    val neutralVariant: TonePalette
    val errorPalette: TonePalette

    init {
        val source = argbToLch(seedRgb)
        val hue = source[2]
        val chroma = source[1].coerceIn(0f, 120f)
        when (variant) {
            MonetVariant.TONAL_SPOT -> {
                primary = TonePalette(hue, 36f)
                secondary = TonePalette(hue, 16f)
                tertiary = TonePalette(rotate(hue, 60f), 24f)
                neutral = TonePalette(hue, 6f)
                neutralVariant = TonePalette(hue, 8f)
            }

            MonetVariant.VIBRANT -> {
                val bp = floatArrayOf(0f, 41f, 61f, 101f, 131f, 181f, 251f, 301f, 360f)
                primary = TonePalette(hue, 200f)
                secondary = TonePalette(
                    rotatedHue(hue, bp, floatArrayOf(18f, 15f, 10f, 12f, 15f, 18f, 15f, 12f, 12f)),
                    24f,
                )
                tertiary = TonePalette(
                    rotatedHue(hue, bp, floatArrayOf(35f, 30f, 20f, 25f, 30f, 35f, 30f, 25f, 25f)),
                    32f,
                )
                neutral = TonePalette(hue, 10f)
                neutralVariant = TonePalette(hue, 12f)
            }

            MonetVariant.EXPRESSIVE -> {
                val bp = floatArrayOf(0f, 21f, 51f, 121f, 151f, 191f, 271f, 321f, 360f)
                primary = TonePalette(rotate(hue, 240f), 40f)
                secondary = TonePalette(
                    rotatedHue(hue, bp, floatArrayOf(45f, 95f, 45f, 20f, 45f, 90f, 45f, 45f, 45f)),
                    24f,
                )
                tertiary = TonePalette(
                    rotatedHue(hue, bp, floatArrayOf(120f, 120f, 20f, 45f, 20f, 15f, 20f, 120f, 120f)),
                    32f,
                )
                neutral = TonePalette(rotate(hue, 15f), 8f)
                neutralVariant = TonePalette(rotate(hue, 15f), 12f)
            }

            MonetVariant.NEUTRAL -> {
                primary = TonePalette(hue, 12f)
                secondary = TonePalette(hue, 8f)
                tertiary = TonePalette(hue, 16f)
                neutral = TonePalette(hue, 2f)
                neutralVariant = TonePalette(hue, 2f)
            }

            MonetVariant.FIDELITY -> {
                // 尽量保留种子色本身：主色直接用种子的色度，中性色只带一点色相
                primary = TonePalette(hue, chroma)
                secondary = TonePalette(hue, max(chroma - 32f, chroma * 0.5f))
                tertiary = TonePalette(rotate(hue, 180f), chroma)
                neutral = TonePalette(hue, chroma / 8f)
                neutralVariant = TonePalette(hue, chroma / 8f + 4f)
            }

            MonetVariant.CONTENT -> {
                primary = TonePalette(hue, chroma)
                secondary = TonePalette(hue, max(chroma - 32f, chroma * 0.5f))
                tertiary = TonePalette(rotate(hue, 60f), chroma)
                neutral = TonePalette(hue, chroma / 8f)
                neutralVariant = TonePalette(hue, chroma / 8f + 4f)
            }

            MonetVariant.RAINBOW -> {
                primary = TonePalette(hue, 48f)
                secondary = TonePalette(hue, 16f)
                tertiary = TonePalette(rotate(hue, 60f), 24f)
                neutral = TonePalette(hue, 0f)
                neutralVariant = TonePalette(hue, 0f)
            }

            MonetVariant.FRUIT_SALAD -> {
                primary = TonePalette(rotate(hue, -50f), 48f)
                secondary = TonePalette(rotate(hue, -50f), 36f)
                tertiary = TonePalette(hue, 36f)
                neutral = TonePalette(hue, 10f)
                neutralVariant = TonePalette(hue, 16f)
            }

            MonetVariant.MONOCHROME -> {
                primary = TonePalette(hue, 0f)
                secondary = TonePalette(hue, 0f)
                tertiary = TonePalette(hue, 0f)
                neutral = TonePalette(hue, 0f)
                neutralVariant = TonePalette(hue, 0f)
            }
        }
        errorPalette = TonePalette(25f, 84f)
    }

    // ---- Material 3 角色色：亮色取 40/90/10，暗色取 80/30/90 ----
    val accent: Int get() = primary.tone(if (dark) 80 else 40)
    val onAccent: Int get() = primary.tone(if (dark) 20 else 100)
    val accentSoft: Int get() = primary.tone(if (dark) 30 else 90)
    val accentDeep: Int get() = primary.tone(if (dark) 90 else 30)
    val secondaryColor: Int get() = secondary.tone(if (dark) 80 else 40)
    val tertiaryColor: Int get() = tertiary.tone(if (dark) 80 else 40)
    val tertiarySoft: Int get() = tertiary.tone(if (dark) 30 else 90)
    val bg: Int get() = neutral.tone(if (dark) 6 else 98)
    val surface: Int get() = neutral.tone(if (dark) 12 else 99)
    val text: Int get() = neutral.tone(if (dark) 90 else 10)
    val sub: Int get() = neutralVariant.tone(if (dark) 80 else 30)
    val line: Int get() = neutralVariant.tone(if (dark) 30 else 80)
    val outline: Int get() = neutralVariant.tone(if (dark) 60 else 50)
    val codeBg: Int get() = neutral.tone(if (dark) 17 else 94)
    val error: Int get() = errorPalette.tone(if (dark) 80 else 40)
    val errorSoft: Int get() = errorPalette.tone(if (dark) 30 else 90)
    val okSoft: Int get() = secondary.tone(if (dark) 30 else 90)
}

// ---------------------------------------------------------------- 色彩换算

private const val D65_X = 0.95047f
private const val D65_Y = 1f
private const val D65_Z = 1.08883f

private fun linearize(c: Float): Float =
    if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

private fun gamma(c: Float): Float =
    if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f

private fun labF(t: Float): Float = if (t > 0.008856f) cbrt(t) else 7.787f * t + 16f / 116f

private fun labFInv(t: Float): Float = if (t > 0.206893f) t * t * t else (t - 16f / 116f) / 7.787f

/** ARGB → (L*, C*, h)。 */
private fun argbToLch(argb: Int): FloatArray {
    val r = linearize(((argb shr 16) and 0xFF) / 255f)
    val g = linearize(((argb shr 8) and 0xFF) / 255f)
    val b = linearize((argb and 0xFF) / 255f)
    val x = 0.4124564f * r + 0.3575761f * g + 0.1804375f * b
    val y = 0.2126729f * r + 0.7151522f * g + 0.0721750f * b
    val z = 0.0193339f * r + 0.1191920f * g + 0.9503041f * b
    val fx = labF(x / D65_X)
    val fy = labF(y / D65_Y)
    val fz = labF(z / D65_Z)
    val l = 116f * fy - 16f
    val a = 500f * (fx - fy)
    val bb = 200f * (fy - fz)
    val c = hypot(a, bb)
    val deg = Math.toDegrees(atan2(bb, a).toDouble())
    return floatArrayOf(l, c, (((deg % 360.0) + 360.0) % 360.0).toFloat())
}

/** Lab → 线性 sRGB（可能超出 0..1）。 */
private fun labToLinear(l: Float, a: Float, b: Float): FloatArray {
    val fy = (l + 16f) / 116f
    val fx = fy + a / 500f
    val fz = fy - b / 200f
    val x = D65_X * labFInv(fx)
    val y = D65_Y * labFInv(fy)
    val z = D65_Z * labFInv(fz)
    return floatArrayOf(
        3.2404542f * x - 1.5371385f * y - 0.4985314f * z,
        -0.9692660f * x + 1.8760108f * y + 0.0415560f * z,
        0.0556434f * x - 0.2040259f * y + 1.0572252f * z,
    )
}

private fun inGamut(rgb: FloatArray): Boolean =
    rgb[0] >= -0.001f && rgb[0] <= 1.001f &&
        rgb[1] >= -0.001f && rgb[1] <= 1.001f &&
        rgb[2] >= -0.001f && rgb[2] <= 1.001f

private fun packChannel(linear: Float): Int =
    (gamma(linear.coerceIn(0f, 1f)) * 255f + 0.5f).toInt().coerceIn(0, 255)

/** LCh → ARGB；色度超出 sRGB 色域时二分收敛，保证 tone 不变。 */
private fun lchToArgb(l: Float, chroma: Float, hue: Float): Int {
    if (l <= 0.05f) return 0xFF000000.toInt()
    if (l >= 99.95f) return 0xFFFFFFFF.toInt()
    val rad = hue * PI / 180.0
    val cosH = cos(rad).toFloat()
    val sinH = sin(rad).toFloat()
    var c = chroma.coerceAtLeast(0f)
    var rgb = labToLinear(l, c * cosH, c * sinH)
    if (!inGamut(rgb)) {
        var lo = 0f
        var hi = c
        repeat(14) {
            val mid = (lo + hi) * 0.5f
            if (inGamut(labToLinear(l, mid * cosH, mid * sinH))) lo = mid else hi = mid
        }
        c = lo
        rgb = labToLinear(l, c * cosH, c * sinH)
    }
    val r = packChannel(rgb[0])
    val g = packChannel(rgb[1])
    val b = packChannel(rgb[2])
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

private fun rotate(hue: Float, delta: Float): Float {
    var d = (hue + delta) % 360f
    if (d < 0f) d += 360f
    return d
}

/** MCU 的分段旋转：按种子色相落在哪一段，叠加对应的色相偏移。 */
private fun rotatedHue(hue: Float, breakpoints: FloatArray, rotations: FloatArray): Float {
    val n = minOf(breakpoints.size - 1, rotations.size)
    for (i in 0 until n) {
        if (hue >= breakpoints[i] && hue < breakpoints[i + 1]) return rotate(hue, rotations[i])
    }
    return hue
}
