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
        "NEUTRAL" to "中性",
        "FIDELITY" to "忠实",
        "CONTENT" to "内容",
        "RAINBOW" to "彩虹",
        "FRUIT_SALAD" to "果缤纷",
        "MONOCHROMATIC" to "单色",
    )

    val PRESETS = listOf(
        0x2F6FED, // 蓝
        0x4F5BD5, // 靛
        0x6F4FB8, // 紫
        0x9A3F8F, // 紫红
        0xB23A6B, // 玫红
        0xB33B30, // 红
        0xC4512A, // 橙红
        0xC26A1F, // 橙
        0xB8860B, // 琥珀
        0x8A7A00, // 橄榄
        0x7A8F1F, // 黄绿
        0x2F7D4A, // 绿
        0x008577, // 青绿
        0x66CCFF, // 亮天蓝
        0x5F6B7A, // 中性灰蓝
        0x7A5C61, // 灰粉棕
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
