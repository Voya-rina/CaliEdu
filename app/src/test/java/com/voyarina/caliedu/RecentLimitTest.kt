package com.voyarina.caliedu

import com.voyarina.caliedu.data.RecentLimit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentLimitTest {

    @Test
    fun everyOptionIsEitherCountOrTime() {
        assertEquals(7, RecentLimit.OPTIONS.size)
        RecentLimit.OPTIONS.forEach { option ->
            assertTrue(option.label, (option.count > 0) xor (option.hours > 0))
        }
    }

    @Test
    fun defaultIsThreeItems() {
        assertEquals("count3", RecentLimit.DEFAULT)
        assertEquals("3 条", RecentLimit.label(null))
    }

    @Test
    fun unknownKeyFallsBackToDefault() {
        assertEquals(RecentLimit.DEFAULT, RecentLimit.of("nonsense").key)
    }

    @Test
    fun timeOptionsHaveNoCountCap() {
        val week = RecentLimit.of("time168")
        assertEquals(168, week.hours)
        assertEquals(0, week.count)
        assertEquals("7 天", week.label)
    }
}
