package com.voyarina.caliedu

import androidx.compose.ui.text.font.FontFamily
import com.voyarina.caliedu.ui.MdNode
import com.voyarina.caliedu.ui.UiStyle
import com.voyarina.caliedu.ui.inlineMarkdown
import com.voyarina.caliedu.ui.isArtBlock
import com.voyarina.caliedu.ui.parseArt
import com.voyarina.caliedu.ui.wrapCode
import com.voyarina.caliedu.ui.parseMarkdown
import com.voyarina.caliedu.ui.skinOf
import com.voyarina.caliedu.ui.stepBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 块级解析的几条底线：包在引用块里的表格不能退化成一行字面量，
 * 字符画不管作者有没有写 `text` 都得被认出来。
 */
class MarkdownTest {

    @Test
    fun tableInsideQuoteSurvives() {
        val src = "> 两种东西的区别：\n>\n> | 变量 | 数组 |\n> |---|---|\n> | 装一个 | 装多个 |\n"
        val quote = parseMarkdown(src).filterIsInstance<MdNode.Quote>().single()
        val inner = parseMarkdown(quote.text)
        val table = inner.filterIsInstance<MdNode.Table>().single()
        assertEquals(listOf("变量", "数组"), table.head)
        assertEquals(listOf("装一个", "装多个"), table.rows.first())
    }

    @Test
    fun artInTextFenceIsStillArt() {
        // 教材里的流程图就用 ```text 包着，它并不是一条能折行的普通文字
        val art = """
            |      ┌──────────┐      │
            |      │ 第 0 章  │      │
            |      └────┬─────┘      │
        """.trimMargin()
        assertTrue(isArtBlock("text", art))
        assertTrue("没写语言一律按字符画", isArtBlock("", "anything"))
    }

    @Test
    fun plainOutputIsNotArt() {
        assertFalse(isArtBlock("text", "Hello, World!\n5 + 3 = 8"))
        assertFalse("代码块不走字符画那套", isArtBlock("python", "print('hi')"))
    }

    @Test
    fun artCellsFollowWideCharacterGrid() {
        // 汉字占两格，后面的字母得从第 2 格起——电脑上作者就是这么对齐的
        val art = parseArt("第x\n  ┌─")
        // 第二行「  ┌─」到第 4 格，整幅的宽度按最宽的那行算
        assertEquals(4, art.cols)
        assertEquals(2, art.rows)
        val x = art.cells.single { it.text == "x" }
        assertEquals(0, x.row)
        assertEquals(2, x.col)
        val corner = art.cells.single { it.text == "┌" }
        assertEquals(1, corner.row)
        assertEquals(2, corner.col)
        assertEquals(1, corner.cells)
        // 制表符按 4 格对齐，不参与画字
        assertEquals(4, parseArt("\tx").cells.single().col)
    }

    @Test
    fun badgePrefersNumberInTitle() {
        assertEquals("0.1" to "你写的字，机器不认识", stepBadge("0.1 你写的字，机器不认识", 4))
        assertEquals("17.2" to "概念澄清速查", stepBadge("17.2 概念澄清速查", 12))
        // 没有编号才退回顺序号，标题原样保留
        assertEquals("5" to "静态变量", stepBadge("静态变量", 4))
        // 三位数、不带点也不是章节编号
        assertEquals("9" to "2024 年计划", stepBadge("2024 年计划", 8))
        assertEquals("9" to "8 个定时器", stepBadge("8 个定时器", 8))
        assertEquals("1" to "引言", stepBadge("1. 引言", 8))
    }

    @Test
    fun inlineCodeKeepsDoubleStarLiteral() {
        // 行内代码里的 ** 不能再被当成粗体开关：int **pp 原样显示，也不串染后面的正文
        val s = inlineMarkdown("用 `int **pp` 声明二级指针，**重点**在这里", skinOf(UiStyle.PRINT))
        assertEquals("用 int **pp 声明二级指针，重点在这里", s.text)
        assertTrue("不应残留占位符", s.text.none { it in '\u0001'..'\u0003' })

        val code = s.spanStyles.single { it.item.fontFamily == FontFamily.Monospace }
        assertEquals("int **pp", s.text.substring(code.start, code.end))

        val bold = s.spanStyles.filter { it.item.fontWeight != null }
        assertEquals("重点", bold.joinToString("") { s.text.substring(it.start, it.end) })
    }

    @Test
    fun escapedDollarInsideCodeStaysLiteral() {
        // 代码段里的 \$ 不做反转义；段外的 \$ 仍显示成字面 $
        val s = inlineMarkdown("`printf(\"\\$5\")` 与 \\$5", skinOf(UiStyle.PRINT))
        assertEquals("printf(\"\\$5\") 与 $5", s.text)
        assertTrue(s.text.none { it in '\u0001'..'\u0003' })
    }

    @Test
    fun newlineEscapeInsideCodeStaysTwoChars() {
        // 行内代码里的 \n 是反斜杠 + n 两个字符，不能被 repairNewlines 当成换行
        val s = inlineMarkdown("换行符写成 `'\\n'`，正文里的 \\n 才是换行", skinOf(UiStyle.PRINT))
        assertEquals("换行符写成 '\\n'，正文里的 \n 才是换行", s.text)
        val code = s.spanStyles.single { it.item.fontFamily == FontFamily.Monospace }
        assertEquals("'\\n'", s.text.substring(code.start, code.end))
    }

    @Test
    fun strayBacktickStaysVisible() {
        // 落单的反引号应原样显示，而不是漏出占位符
        val s = inlineMarkdown("价格 ` 没闭合", skinOf(UiStyle.PRINT))
        assertEquals("价格 ` 没闭合", s.text)
        assertTrue(s.text.none { it in '\u0001'..'\u0003' })
    }

    @Test
    fun codeWrapKeepsTokensAndMovesAlignedCommentDown() {
        // 截图里那两行：长串空格后的注释整段挪到下一行，`sum += 1;` 不再被拆成 `sum +=` / `1;`
        val sum = "        sum += 1;                     /* \u95f0\u5e74\u4e14\u5df2\u8fc7 2 \u6708\uff0c\u8865\u4e00\u5929 */"
        assertEquals(
            "        sum += 1;\n/* \u95f0\u5e74\u4e14\u5df2\u8fc7 2 \u6708\uff0c\u8865\u4e00\u5929 */",
            wrapCode(sum, 33),
        )
        // `m++)`、`+=` 这类记号绝不拆开
        val loop = wrapCode(
            "    for (int m = 1; m < month; m++)   /* \u628a\u524d month-1 \u4e2a\u6708\u7684\u5929\u6570\u52a0\u8d77\u6765 */",
            33,
        )
        assertTrue("不能出现 m+ / ++) 这种断法：$loop", loop.lines().none { it.endsWith("m+") || it.startsWith("+)") })
        assertTrue("m++ 要留在一起：$loop", loop.contains("m++)"))
        // 放得下的行一字不动
        assertEquals("int a = 1;", wrapCode("int a = 1;", 33))
    }
}
