package com.voyarina.caliedu

import androidx.compose.ui.text.font.FontFamily
import com.voyarina.caliedu.ui.MdNode
import com.voyarina.caliedu.ui.UiStyle
import com.voyarina.caliedu.ui.inlineMarkdown
import com.voyarina.caliedu.ui.isArtBlock
import com.voyarina.caliedu.ui.normalizeIndent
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
        // 长串空格后的注释整段挪到下一行，`sum += 1;` 不拆；续行与上一行缩进对齐（8 空格）
        val sum = "        sum += 1;                     /* \u95f0\u5e74\u4e14\u5df2\u8fc7 2 \u6708\uff0c\u8865\u4e00\u5929 */"
        assertEquals(
            "        sum += 1;\n        /* \u95f0\u5e74\u4e14\u5df2\u8fc7 2 \u6708\uff0c\u8865\u4e00\u5929 */",
            wrapCode(sum, 40),
        )
        // `m++)`、`+=` 这类记号绝不拆开；注释前的空白是断点
        val loop = wrapCode(
            "    for (int m = 1; m < month; m++)   /* \u628a\u524d month-1 \u4e2a\u6708\u7684\u5929\u6570\u52a0\u8d77\u6765 */",
            40,
        )
        assertTrue("不能出现 m+ / ++) 这种断法：$loop", loop.lines().none { it.endsWith("m+") || it.startsWith("+)") })
        assertTrue("m++ 要留在一起：$loop", loop.contains("m++)"))
        assertTrue("续行缩进和上一行对齐：$loop", loop.lines().drop(1).all { it.startsWith("    ") })
        // 放得下的行一字不动
        assertEquals("int a = 1;", wrapCode("int a = 1;", 40))
    }

    @Test
    fun wrappedContinuationIndentsWithLineAndAtMostOneParenLevel() {
        // 没有括号：续行与上一行同缩进
        val plain = wrapCode("        url = very_long_function_name_here(alpha) + beta", 30)
        assertTrue(plain.lines().drop(1).all { it.startsWith("        ") && !it.startsWith("            ") })
        // 括号里没闭合也不再多缩：续行只与上一行对齐（wrappingIndent = same）
        val call = wrapCode(
            "        resp = requests.get(url, timeout=10, headers={\"User-Agent\": UA})",
            36,
        )
        val cont = call.lines().drop(1)
        assertTrue(cont.isNotEmpty())
        assertTrue("续行只与上一行对齐：$call", cont.all { it.startsWith("        ") && !it.startsWith("            ") })
        // Python 井号注释也整体挪到下一行，不把 `[0]` 单独甩下去
        val py = wrapCode("    query = query.split()[0]   # \u53ea\u7559\u7b2c\u4e00\u4e2a\u8bcd\uff0c\u89c1\u4e8b\u5b9e\u2460", 40)
        assertEquals(
            "    query = query.split()[0]\n    # \u53ea\u7559\u7b2c\u4e00\u4e2a\u8bcd\uff0c\u89c1\u4e8b\u5b9e\u2460",
            py,
        )
    }

    @Test
    fun overDeepHangingIndentIsPulledBackToOneLevel() {
        // md 原文里 `headers=` 为了对齐括号垫了 28 个空格；显示时收回到上一行 +1 级（12 格）
        val raw = "        resp = requests.get(url, timeout=10,\n" +
            "                            headers={\"User-Agent\": UA})"
        val tidy = normalizeIndent(raw)
        assertEquals(
            "        resp = requests.get(url, timeout=10,\n" +
                "            headers={\"User-Agent\": UA})",
            tidy,
        )
        // 正常的逐级缩进原样保留
        val normal = "def f(x):\n    if x:\n        return 1\n    return 0"
        assertEquals(normal, normalizeIndent(normal))
        // 连续两行同样是深对齐，一起收回同一级
        val two = "        foo(a,\n" +
            "                            b,\n" +
            "                            c)"
        assertEquals("        foo(a,\n            b,\n            c)", normalizeIndent(two))
        // 2 空格一级的块也统一换算成 4 空格一级
        val twoSpace = "def f(x):\n  if x:\n    return 1\n  return 0"
        assertEquals("def f(x):\n    if x:\n        return 1\n    return 0", normalizeIndent(twoSpace))
        // 含 tab 的块同样按 4 格换算
        assertEquals("def f():\n    return 1", normalizeIndent("def f():\n\treturn 1"))
    }

    @Test
    fun wrappedLinesAreMarkedAsContinuationWithIndentCells() {
        val src = androidx.compose.ui.text.AnnotatedString(
            "    value = some_function(alpha, beta, gamma)   # 注释"
        )
        val lines = com.voyarina.caliedu.ui.layoutCodeLines(src, 30)
        assertTrue("这么长应当拆成多行", lines.size >= 3)
        assertFalse("首行不是续行", lines.first().continuation)
        assertTrue("后面的都是续行", lines.drop(1).all { it.continuation })
        assertEquals("续行补的缩进是原行的 4 格", 4, lines[1].indentCells)
        // 续行开头正好是 4 个空格
        assertTrue(lines[1].text.text.startsWith("    "))
        // 原行和它的续行同组（竖线按组括起来），组里记着原行的缩进 4 格
        assertTrue("整段来自同一个原行", lines.all { it.group == lines.first().group })
        assertTrue("整组都记着原行的缩进格数", lines.all { it.baseIndentCells == 4 })
    }

    @Test
    fun indentOnlyGrowsOneLevelPerLine() {
        // 上一行 4 格、下一行原写 10 格（对齐括号）；即便块里后面还有 8 格的嵌套块，
        // 这一行也只能比上一行多一级（8 格），不能跳到 12 格
        val raw = "    print(\"输入张量:\", tuple(x.shape), \" 范围:\", round(x.min().item(), 3),\n" +
            "          \"~\", round(x.max().item(), 3))\n" +
            "    with torch.no_grad():\n" +
            "        logits = net(x)[0]\n" +
            "        prob = F.softmax(logits, dim=0)"
        val tidy = normalizeIndent(raw)
        assertEquals(
            "    print(\"输入张量:\", tuple(x.shape), \" 范围:\", round(x.min().item(), 3),\n" +
                "        \"~\", round(x.max().item(), 3))\n" +
                "    with torch.no_grad():\n" +
                "        logits = net(x)[0]\n" +
                "        prob = F.softmax(logits, dim=0)",
            tidy,
        )
    }

    @Test
    fun indentedContinuationAfterCommaLinksToPreviousLine() {
        val code = "    print(\"输入张量:\", tuple(x.shape), \" 范围:\", round(x.min().item(), 3),\n" +
            "        \"~\", round(x.max().item(), 3))\n" +
            "    net.eval()"
        val lines = com.voyarina.caliedu.ui.layoutCodeLines(androidx.compose.ui.text.AnnotatedString(code), 30)
        assertTrue("第一行应当折行", lines.count { it.group == 0 } > 1)
        assertTrue("逗号续行应当折行", lines.count { it.group == 1 } > 1)
        val second = lines.first { it.group == 1 }
        assertEquals("续行缩进 8 格", 8, second.baseIndentCells)
        assertEquals("上一行以逗号结尾，横线连回 4 格处", 4, second.linkTo)
        // 下一行不以逗号结尾，不连
        val third = lines.first { it.group == 2 }
        assertEquals(-1, third.linkTo)
    }

    @Test
    fun commentMarkerStaysWithCommentWhenWrapped() {
        // 源码注释前的长对齐空白把行宽撑满时，`#` 不能留在上一行末尾、正文被切到下一行
        val wrapped = wrapCode("        prob = F.softmax(logits, dim=0)             # 转成概率", 36)
        val rows = wrapped.lines()
        assertTrue("没有哪一行以孤零零的 # 结尾：$wrapped", rows.none { it.trimEnd().endsWith("#") })
        assertTrue("`#` 应当和注释正文一起在下一行：$wrapped", rows.any { it.trim() == "# 转成概率" })
        assertTrue("代码 sum 要完整：$wrapped", rows.any { it.trim() == "prob = F.softmax(logits," })
    }

    @Test
    fun longUnbreakableIndentedLineKeepsIndentAndGroup() {
        // 长中文串里没有空格：折行不能在开头缩进里断开，否则原行缩进丢掉、
        // 整行被误标成上一行的续行，后面所有组的 baseIndentCells 都会错位（竖线跑偏）
        val code = "    def count(x):\n" +
            "        \"\"\"pos_frac：每个位置(列或行)上\"相邻像素差 > thr\"的占比\"\"\"\n" +
            "        lo, hi = 0.03 * total, 0.97 * total\n" +
            "        return groups"
        val lines = com.voyarina.caliedu.ui.layoutCodeLines(androidx.compose.ui.text.AnnotatedString(code), 34)
        val doc = lines.first { it.text.text.contains("pos_frac") }
        assertFalse("原行不是续行", doc.continuation)
        assertTrue("原行的 8 格缩进必须还在：${doc.text.text}", doc.text.text.startsWith("        "))
        assertEquals(8, doc.baseIndentCells)
        val lo = lines.first { it.text.text.contains("lo, hi") }
        assertTrue("后一行要另起一组：${doc.group} vs ${lo.group}", lo.group > doc.group)
        assertEquals("后一行缩进 8 格", 8, lo.baseIndentCells)
        // 每行第一片都带着自己的原始缩进，不能出现只剩空白的碎片
        assertTrue(lines.none { it.text.text.isNotEmpty() && it.text.text.isBlank() })
    }
}
