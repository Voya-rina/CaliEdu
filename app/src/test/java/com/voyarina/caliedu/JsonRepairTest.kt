package com.voyarina.caliedu

import com.voyarina.caliedu.llm.JsonRepair
import com.voyarina.caliedu.llm.MathEscapes
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonRepairTest {

    private val json = Json { isLenient = true }

    @Test
    fun stripsFenceAndSmallTalk() {
        val raw = """
            好的，下面是结果：

            ```json
            {"title":"鲍鱼","steps":[]}
            ```
            希望对你有帮助。
        """.trimIndent()
        val out = JsonRepair.extract(raw)
        assertNotNull(out)
        assertEquals("鲍鱼", json.parseToJsonElement(out!!).jsonObject["title"]?.jsonPrimitive?.content)
    }

    @Test
    fun repairsIllegalEscape() {
        val raw = """{"md":"正则 \lim 不是合法转义"}"""
        val out = JsonRepair.extract(raw)!!
        val md = json.parseToJsonElement(out).jsonObject["md"]!!.jsonPrimitive.content
        assertTrue(md.contains("\\lim"))
    }

    @Test
    fun keepsRealNewlineEscape() {
        val raw = """{"md":"第一行\n第二行"}"""
        val out = JsonRepair.extract(raw)!!
        val md = json.parseToJsonElement(out).jsonObject["md"]!!.jsonPrimitive.content
        assertEquals("第一行\n第二行", md)
    }

    @Test
    fun balancesBracesInsideStrings() {
        val raw = """前缀 {"md":"含 } 花括号的字符串","n":2} 后缀"""
        val out = JsonRepair.extract(raw)!!
        assertEquals(2, json.parseToJsonElement(out).jsonObject["n"]?.jsonPrimitive?.content?.toInt())
    }

    @Test
    fun bareTopLevelArrayIsNotTruncated() {
        val raw = """[{"a":1},{"b":2},{"c":3}]"""
        val out = JsonRepair.extract(raw)!!
        val arr = json.parseToJsonElement(out).jsonArray
        assertEquals("裸数组不该被截成第一个对象", 3, arr.size)
    }

    @Test
    fun arrayInsideFenceWithSmallTalk() {
        val raw = """
            ```json
            [{"md":"第一步 \\lim"},{"md":"第二步"}]
            ```
        """.trimIndent()
        val out = JsonRepair.extract(raw)!!
        assertEquals(2, json.parseToJsonElement(out).jsonArray.size)
    }

    @Test
    fun objectContainingArrayStillExtractsFully() {
        val raw = """前缀 {"steps":[{"t":"甲"},{"t":"乙"}],"n":5} 后缀"""
        val out = JsonRepair.extract(raw)!!
        assertEquals(5, json.parseToJsonElement(out).jsonObject["n"]?.jsonPrimitive?.content?.toInt())
    }
}

class MathEscapesTest {

    private val d = "$"
    private val dd = "$$"

    @Test
    fun restoresFormfeedInsideMath() {
        val broken = "求 ${d}x'=\\frac{a}{b}${d} 的值".replace("\\f", "\u000C")
        assertTrue(MathEscapes.restore(broken).contains("\\frac"))
    }

    @Test
    fun restoresNewlineInsideMath() {
        val broken = "符号 ${d}\\nu${d} 表示自由度".replace("\\n", "\n")
        assertTrue(MathEscapes.restore(broken).contains("\\nu"))
    }

    @Test
    fun leavesTextOutsideMathAlone() {
        val text = "第一行\n第二行，cost\\text 不在公式里"
        assertEquals(text, MathEscapes.restore(text))
    }

    @Test
    fun blockMathEscapesAreRestored() {
        // $$x\frac{a}{b}$$：旧实现数单个 $ 翻转，$$ 被当成开又关，公式内容被判成正文。
        val broken = "${dd}x\\frac{a}{b}${dd}".replace("\\f", "\u000C")
        val out = MathEscapes.restore(broken)
        assertTrue("块级公式里的 \\frac 要还原：$out", out.contains("\\frac"))
    }

    @Test
    fun blockMathWithNewlineAndTab() {
        val broken = "${dd}a\\nu b\\t c${dd}".replace("\\n", "\n").replace("\\t", "\t")
        val out = MathEscapes.restore(broken)
        assertTrue(out.contains("\\nu"))
        assertTrue(out.contains("\\t"))
    }

    @Test
    fun textBetweenBlockMathIsUntouched() {
        val broken = "${dd}x=1${dd}\n两行之间\n${dd}y=2${dd}"
        val out = MathEscapes.restore(broken)
        // 公式外的换行是真实换行，不该被还原成 \n 字面量
        assertTrue("公式之间的正文要原样保留：$out", out.contains("\n两行之间\n"))
    }

    @Test
    fun singleDollarAfterBlockMathStillWorks() {
        val broken = "${dd}x=1${dd} 又 ${d}\\nu${d}".replace("\\n", "\n")
        val out = MathEscapes.restore(broken)
        assertTrue(out.contains("\\nu"))
    }
}
