package com.voyarina.caliedu

import com.voyarina.caliedu.core.MdLesson
import com.voyarina.caliedu.model.OutlineNode
import com.voyarina.caliedu.ui.outlineMarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 讲义分节：自动判断 + 用户指定标记。
 *
 * 认错的代价是整份讲义白读——要么只有一节，要么被切成几十个两行的碎片。
 * 认错了总还能在阅读器里改，所以这里主要验「改得动」和「改错不崩」。
 */
class MdSectionTest {

    private val twoLevel = """
        # 鲍鱼年龄预测

        ## 读文件

        用 loadtxt 把整张表读进来，注意第一列是字符串，不能直接转 float 数组。

        ## 切分

        拿八成交训练、两成验证，切之前一定要先打乱，否则同一批样本连着进模型。

        ### 细节

        这里的小标题只是正文里的分点，不该单独成节。
    """.trimIndent()

    private val quoted = """
        # 讲义

        开头这段话属于导语，没有引用块，按理要挂到第一节。

        > 第一节
        第一节的正文，写够长度才好判断它是不是真的被切出来了。

        > 第二节
        第二节的正文，同样写够长度，避免被过滤掉。

        > 第三节
        第三节的正文，也写够长度，三节都能出现。
    """.trimIndent()

    private val mixed = """
        # 讲义

        ## 第一章

        章的导语，写够长度写够长度写够长度写够长度。

        ### 甲

        甲的正文，写够长度写够长度写够长度。

        ### 乙

        乙的正文，写够长度写够长度写够长度。

        ## 第二章

        章的导语，写够长度写够长度写够长度写够长度。
    """.trimIndent()

    @Test
    fun autoPicksSecondLevel() {
        val doc = MdLesson.parse(twoLevel, "讲义")
        assertEquals(2, doc.plan.steps.size)
        assertEquals("读文件", doc.plan.steps[0].title)
        assertEquals("切分", doc.plan.steps[1].title)
        assertEquals("auto", doc.mark)
    }

    @Test
    fun forcingLevelChangesSplit() {
        assertEquals("第一章", MdLesson.parse(mixed, "讲义").plan.steps[0].title)
        // 改成按 ### 切：两个小节各成一节，「第二章」底下没有小节，它自己就是一节
        val doc = MdLesson.parse(mixed, "讲义", "3")
        assertEquals(listOf("甲", "乙", "第二章"), doc.plan.steps.map { it.title })
        assertEquals("3", doc.mark)
        // 引言留在第一节正文里；章标题不塞进正文（否则会印在小节标题下面），改作章首提示
        assertTrue(doc.contents[1]?.blocks?.first()?.md.orEmpty().contains("章的导语"))
        assertTrue(!doc.contents[1]?.blocks?.first()?.md.orEmpty().contains("第一章"))
        assertTrue(MdLesson.groupHeaders(doc.plan).values.any { it.contains("第一章") })
    }

    @Test
    fun impossibleMarkFallsBackToAuto() {
        // 这份讲义只有 ##，指定 #### 切不出东西，不能给一个空列表
        val doc = MdLesson.parse(twoLevel, "讲义", "4")
        assertEquals(2, doc.plan.steps.size)
        assertEquals("auto", doc.mark)
    }

    @Test
    fun quoteMarkSplitsByBlockQuote() {
        val doc = MdLesson.parse(quoted, "讲义", ">")
        assertEquals(3, doc.plan.steps.size)
        assertEquals("第一节", doc.plan.steps[0].title)
        assertEquals(">", doc.mark)
        // 第一个引用块之前的导语不能丢
        assertTrue(doc.contents[1]?.blocks?.first()?.md.orEmpty().contains("导语"))
    }

    @Test
    fun everyStepGetsContent() {
        val doc = MdLesson.parse(quoted, "讲义", ">")
        doc.plan.steps.forEach { brief ->
            val body = doc.contents[brief.n]?.blocks?.first()?.md.orEmpty()
            assertTrue("第 ${brief.n} 节没正文", body.isNotBlank())
        }
    }

    @Test
    fun longSectionTitleIsKeptWhole() {
        val long = "这是一个特别长的小节标题，用来验证后面的关键字不会被截掉"
        val raw = "# 讲义\n\n## $long\n\n正文写够长度写够长度写够长度写够长度。\n"
        assertEquals(long, MdLesson.parse(raw, "讲义").plan.steps[0].title)
    }

    @Test
    fun quoteTitleKeepsUnderscores() {
        val raw = "# 讲义\n\n导语写够长度写够长度写够长度写够长度。\n\n> **numpy_数组与_matrix**\n\n正文写够长度写够长度写够长度写够长度。\n"
        assertEquals("numpy_数组与_matrix", MdLesson.parse(raw, "讲义", ">").plan.steps[0].title)
    }

    @Test
    fun markLabelsAreReadable() {
        assertEquals("自动", MdLesson.labelOf(MdLesson.MARK_AUTO))
        assertEquals("##", MdLesson.labelOf("2"))
        assertEquals("引用块 >", MdLesson.labelOf(">"))
    }

    /** 一本两层的书：`## 第 1 章` 下面挂 `### 1.1`。目录要成树，节要落在 1.x 上。 */
    private val book = buildString {
        appendLine("# 从零开始的 C 语言")
        appendLine()
        (1..3).forEach { chapter ->
            appendLine("## 第 $chapter 章 讲点东西")
            appendLine()
            appendLine("第 $chapter 章的导语，写够长度写够长度写够长度。")
            appendLine()
            (1..3).forEach { section ->
                appendLine("### $chapter.$section 小节标题")
                appendLine()
                appendLine("这是第 $chapter 章第 $section 节的正文，写够长度写够长度。")
                appendLine()
            }
        }
    }

    @Test
    fun bookSplitsOnDeepestNumberedLevel() {
        val doc = MdLesson.parse(book, "C 语言")
        assertEquals("节应该落在 1.1 这一级，而不是整章一节", 9, doc.plan.steps.size)
        assertEquals("1.1 小节标题", doc.plan.steps[0].title)
    }

    @Test
    fun bookOutlineIsATree() {
        val doc = MdLesson.parse(book, "C 语言")
        val groups = doc.plan.outline.filter { it.group }
        assertEquals(3, groups.size)
        assertTrue("章在上面，节缩进一层", groups.all { it.depth == 0 })
        // 每一章底下挂三节
        val leaves = doc.plan.outline.filterNot { it.group }
        assertEquals(9, leaves.size)
        assertTrue(leaves.all { it.depth == 1 })
        // 目录里每一节都要有编号，不能有指向空处的行
        assertEquals((0 until 9).toList(), leaves.map { it.step })
    }

    @Test
    fun chapterWithoutSectionsStaysAChapterOfItsOwn() {
        // 第 2 章底下没有小节：它的正文不能被塞进前一节的尾巴，也不能被吞掉
        val raw = """
            # 讲义

            ## 第 1 章 有小节

            ### 1.1 甲

            甲的正文写够长度写够长度写够长度。

            ## 第 2 章 没有小节

            这一章只有一段话，写够长度写够长度写够长度。
        """.trimIndent()
        val doc = MdLesson.parse(raw, "讲义", "3")
        assertEquals(listOf("1.1 甲", "第 2 章 没有小节"), doc.plan.steps.map { it.title })
        assertTrue(doc.contents[2]?.blocks?.first()?.md.orEmpty().contains("只有一段话"))
        // 两章都是目录行：第一章是分组，第二章自己成了节
        assertEquals(2, doc.plan.outline.count { it.depth == 0 })
    }

    @Test
    fun groupHeadersMarkTheFirstSectionOfEachChapter() {
        val doc = MdLesson.parse(book, "C 语言")
        val captions = MdLesson.groupHeaders(doc.plan)
        assertEquals("第 1 章 讲点东西", captions[0])
        assertEquals("第 2 章 讲点东西", captions[3])
        // 同章第二、三节不再重复章名
        assertTrue(captions[1] == null && captions[2] == null)
    }

    /** 真讲义跑一遍：节数和标题都得像人写的，不能被切成一堆两行的碎片。 */
    @Test
    fun sampleLectureSectionsAreSane() {
        val file = java.io.File("src/main/assets/samples/abalone.md")
        org.junit.Assume.assumeTrue(file.exists())
        val doc = MdLesson.parse(file.readText(), "鲍鱼年龄预测")
        println("sections=${doc.plan.steps.size} titles=${doc.plan.steps.map { it.title }}")
        assertTrue(doc.plan.steps.size in 10..60)
        assertTrue(doc.plan.steps.all { it.title.isNotBlank() })
        assertTrue(doc.plan.steps.all { doc.contents[it.n] != null })
        // 目录：每一节都要有一行，且带层级的行不能比节还多
        assertEquals(doc.plan.steps.size, doc.plan.outline.count { !it.group })
        // 按引用块切是另一套结果，但同样不能崩
        val quoted = MdLesson.parse(file.readText(), "鲍鱼年龄预测", ">")
        assertTrue(quoted.plan.steps.size > doc.plan.steps.size / 2)
    }

    @Test
    fun outlineMarksFlagDoneAndInProgressChapters() {
        val nodes = listOf(
            OutlineNode("第 1 章", 0, 0, group = true),
            OutlineNode("1.1", 1, 0),
            OutlineNode("1.2", 1, 1),
            OutlineNode("第 2 章", 0, 2, group = true),
            OutlineNode("2.1", 1, 2),
            OutlineNode("2.2", 1, 3),
        )
        // 只读完 1.1：第 1 章既在读（1.5dp）也只读了一半；第 2 章还没开始
        val half = outlineMarks(nodes, passed = setOf(0), currentIndex = 1)
        assertEquals(setOf(0), half.active)
        assertEquals(setOf(0), half.partial)
        assertTrue(half.done.isEmpty())
        // 人已经在第 2 章了：第 1 章只剩「读了一半」（1dp），第 2 章是正在读（1.5dp）
        val away = outlineMarks(nodes, passed = setOf(0), currentIndex = 2)
        assertEquals(setOf(3), away.active)
        assertEquals(setOf(0), away.partial)
        // 第 1 章读完：变色；回去重读 1.1，仍算正在读；第 2 章此时不算读了一半
        val done = outlineMarks(nodes, passed = setOf(0, 1), currentIndex = 0)
        assertEquals(setOf(0), done.done)
        assertEquals(setOf(0), done.active)
        assertTrue(1 !in done.partial)
        val next = outlineMarks(nodes, passed = setOf(0, 1), currentIndex = 2)
        assertEquals(setOf(0), next.done)
        // 第 2 章是 nodes[3]：刚翻到 2.1，正在读
        assertEquals(setOf(3), next.active)
    }
}
