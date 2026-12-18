package com.voyarina.caliedu

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.voyarina.caliedu.ui.UiStyle
import com.voyarina.caliedu.ui.skinOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 皮肤表：每种风格都必须有亮/暗两套，且暗色真的换了底色。 */
class SkinTest {

    @Test
    fun everyStyleHasLightAndDarkSkin() {
        UiStyle.entries.forEach { style ->
            val light = skinOf(style, dark = false)
            val dark = skinOf(style, dark = true)
            assertEquals(style, light.style)
            assertEquals(style, dark.style)
            assertNotEquals("${style.label} 的暗色没换底色", light.bg, dark.bg)
            assertNotEquals("${style.label} 的暗色没换文字色", light.text, dark.text)
        }
    }

    @Test
    fun miuiFollowsMiuixPalette() {
        val s = skinOf(UiStyle.MIUI)
        assertEquals(UiStyle.MIUI, s.style)
        assertEquals(Color(0xFF3482FF), s.accent)
        assertEquals(Color(0xFFFFFFFF), s.surface)
        assertEquals(16.dp, s.radiusCard)
        assertFalse(s.justify)
        assertFalse(s.sectionBar)
        assertTrue(s.filledCorrect)
    }

    @Test
    fun miuiDarkHasReadableContrast() {
        val s = skinOf(UiStyle.MIUI, dark = true)
        assertNotEquals(s.bg, s.text)
        assertNotEquals(s.surface, s.text)
        assertEquals(Color(0xFF277AF7), s.accent)
    }

    @Test
    fun styleOrderAndPrintLabelMatchSettingsPage() {
        assertEquals(
            listOf(UiStyle.MATERIAL, UiStyle.MIUI, UiStyle.APPLE, UiStyle.PRINT),
            UiStyle.entries,
        )
        assertEquals("阅读器", UiStyle.PRINT.label)
    }

    @Test
    fun unknownStyleKeyFallsBackToPrint() {
        assertEquals(UiStyle.PRINT, UiStyle.of("not-a-style"))
        assertEquals("miui", UiStyle.MIUI.key)
        assertEquals(UiStyle.MIUI, UiStyle.of("miui"))
    }
}
