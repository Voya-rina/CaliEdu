package com.voyarina.caliedu

import com.voyarina.caliedu.data.Monet
import com.voyarina.caliedu.ui.UiStyle
import com.voyarina.caliedu.ui.monetSkin
import com.voyarina.caliedu.ui.skinOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MonetTest {

    @Test
    fun hexParsesBothForms() {
        assertEquals("#00FFAA", Monet.hex(0x00FFAA))
        assertEquals(0x00FFAA, Monet.parseHex("#00FFAA"))
        assertEquals(0x00FFAA, Monet.parseHex("00ffaa"))
        assertNull(Monet.parseHex("#12345"))
    }

    @Test
    fun unknownStyleFallsBackToDefault() {
        assertEquals(Monet.DEFAULT_STYLE, Monet.normalizeStyle("NOPE"))
        assertEquals("VIBRANT", Monet.normalizeStyle("VIBRANT"))
    }

    @Test
    fun customSeedChangesMaterialAccent() {
        val plain = skinOf(UiStyle.MATERIAL, dark = false)
        val seeded = skinOf(UiStyle.MATERIAL, dark = false, monetSeed = 0x3482FF, monetStyle = "TONAL_SPOT")
        assertNotEquals(plain.accent, seeded.accent)
        assertTrue("蓝色种子应偏蓝", seeded.accent.blue > seeded.accent.red)
        assertNotEquals(seeded.bg, seeded.surface)
    }

    @Test
    fun darkMonetSkinStaysDarkAndMonochromeStaysGray() {
        val light = monetSkin(0x3482FF, "TONAL_SPOT", dark = false)
        val dark = monetSkin(0x3482FF, "TONAL_SPOT", dark = true)
        assertTrue(dark.bg.red < light.bg.red)
        assertTrue(dark.text.red > light.text.red)
        val mono = monetSkin(0x3482FF, "MONOCHROMATIC", dark = false)
        assertTrue(abs(mono.accent.red - mono.accent.blue) < 0.12f)
    }
}
