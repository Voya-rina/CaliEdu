package com.voyarina.caliedu.data

/**
 * CaliEdu 自己的 Material You 取色配置：种子色 + 色调风格，存在本地，只影响应用内皮肤。
 * 取值与原系统 Monet 的风格名保持一致，方便对照。
 */
object Monet {
    const val DEFAULT_SEED = 0x6750A4
    const val DEFAULT_STYLE = "TONAL_SPOT"

    val STYLES = listOf(
        "TONAL_SPOT" to "默认",
        "VIBRANT" to "鲜明",
        "EXPRESSIVE" to "表现力",
        "SPRITZ" to "柔和",
        "RAINBOW" to "彩虹",
        "FRUIT_SALAD" to "果缤纷",
        "MONOCHROMATIC" to "单色",
    )

    val PRESETS = listOf(
        0x3482FF, 0x6750A4, 0x1B6C4A, 0xB3261E, 0x9A4C00, 0x7D5260, 0x00658F, 0x6B5E00,
        0x4A5C92, 0xC2185B, 0x2E7D32, 0xE65100, 0x00897B, 0x5E35B1, 0xD81B60, 0xF9A825,
    )

    fun hex(rgb: Int): String = "#%06X".format(rgb and 0xFFFFFF)

    /** 只认 6 位十六进制，带不带 # 都行。 */
    fun parseHex(text: String): Int? {
        val raw = text.trim().removePrefix("#")
        if (raw.length != 6) return null
        return raw.toIntOrNull(16)
    }

    fun normalizeStyle(style: String?): String =
        STYLES.firstOrNull { it.first == style }?.first ?: DEFAULT_STYLE
}
