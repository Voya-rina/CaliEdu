package com.voyarina.caliedu.core

import com.voyarina.caliedu.model.Block
import com.voyarina.caliedu.model.LessonPlan
import com.voyarina.caliedu.model.OutlineNode
import com.voyarina.caliedu.model.Question
import com.voyarina.caliedu.model.StepBrief
import com.voyarina.caliedu.model.StepContent

/**
 * 把一份写好的 Markdown 讲义直接变成一门课。
 *
 * 不是每道题都值得现生成一遍——教材、笔记、别人整理好的题解，本来就已经是分好节的。
 * 正文原样保留，每节不带提问（question 留空），学习页会退化成纯阅读。
 *
 * 分节这件事比看上去麻烦，几个坑都踩过：
 * 1. 代码块里以 `#` 开头的是 Python 注释，不是标题。不认围栏的话，
 *    一份讲义会被 `# ======` 这种注释切出几十个只有两行的碎片。
 * 2. 讲义常常有多个一级标题（书名、章、部分）。只按「# 和 ## 都算一节」切，
 *    章标题会变成正文只有两句话的孤儿节，而它真正的作用是给下面几节分组。
 * 3. 同一批讲义的分节习惯并不统一：有的用 `##`，有的用 `###`，有的干脆用引用块
 *    当节标题。自动判断大部分时候对，但认错了只能整份重导——所以阅读器里
 *    留了一个下拉，让每一份讲义自己说按什么切。
 * 4. 书是两三层目录（`## 第 1 章` 下面挂 `### 1.1`、`#### 1.1.1`）。只认一种标记
 *    切出来的是一张平表，「1.1 / 1.2」全挤在同一级，看不出章和节的从属。
 *
 * 所以这里分两件事：**比 leaf 浅的标题是目录分组，等于 leaf 的才是正文一节**，
 * 目录按标题的原生层级排成一棵树（见 [LessonPlan.outline]）。
 */
object MdLesson {

    data class Doc(
        val plan: LessonPlan,
        val contents: Map<Int, StepContent>,
        /** 实际生效的分节标记：`auto` 或 `1`~`6` 或 `>`。 */
        val mark: String = MARK_AUTO,
    )

    /** 交给自动判断。 */
    const val MARK_AUTO = "auto"

    /** 阅读器下拉里能选的那几个。 */
    val MARKS: List<String> = listOf(MARK_AUTO, "1", "2", "3", "4", ">")

    fun labelOf(mark: String): String = when (mark) {
        MARK_AUTO -> "自动"
        ">" -> "引用块 >"
        else -> "#".repeat(mark.toIntOrNull() ?: 2)
    }

    /** 太短的小节多半是章节封面或者分隔线，收进来只是给自己添堵。 */
    private const val MIN_BODY = 12

    private const val MAX_TITLE = 40

    /**
     * 一节超过这个数就说明切得太碎（两百多节的书谁也不会一节一节翻），
     * 自动判断往上退一级，宁可章粗一点也别给一张两百行的目录。
     */
    private const val MAX_SECTIONS = 220

    /** 这一级标题里有这个比例是「编号标题」，才算作者的目录层级。 */
    private const val NUMBERED = 0.8f

    /** `0.1 …` `14.2 …` `3．…` 这类：以数字开头就是带编号的。 */
    private val numberedStart = Regex("""^\s*\d""")

    /** `第 3 章` `第二节` `附录 A` —— 中文书最常用的编号写法。 */
    private val numberedCn = Regex("""^\s*(第\s*[0-9一二三四五六七八九十百千零〇两]+\s*[章节編编部讲课課]|附录)""")

    private data class Head(val line: Int, val level: Int, val text: String)

    fun parse(raw: String, fallbackTitle: String = "未命名讲义", mark: String = MARK_AUTO): Doc {
        val lines = raw.replace("\r\n", "\n").split("\n")
        val heads = headings(lines)

        // 指定用引用块分节：它跟 `#` 是两套完全不同的切法，单独走
        if (mark == ">") {
            val sections = quoteSections(lines)
            if (sections.isNotEmpty()) {
                val title = heads.firstOrNull()?.text?.ifBlank { fallbackTitle } ?: fallbackTitle
                return Doc(
                    planOf(title, raw, sections, flatOutline(sections)),
                    contentsOf(sections),
                    ">",
                )
            }
            return parse(raw, fallbackTitle, MARK_AUTO)
        }

        if (heads.isEmpty()) {
            // 没有任何标题：整篇当一节
            val single = listOf("正文" to raw.trim())
            return Doc(
                planOf(fallbackTitle, raw, single, flatOutline(single)),
                contentsOf(single),
                MARK_AUTO,
            )
        }

        val titleHead = heads.first()
        val title = titleHead.text.ifBlank { fallbackTitle }
        val picked = mark.toIntOrNull()
        // 指定的级别在这份讲义里根本不存在（拿 `####` 切一份只有 `##` 的讲义）：
        // 直接退回自动，别切出一节来糊弄。
        if (picked != null && heads.drop(1).none { it.level == picked }) {
            return parse(raw, fallbackTitle, MARK_AUTO)
        }
        val level = picked ?: sectionLevel(heads.drop(1))

        val built = if (level <= 0) {
            // 通篇只有一个标题：标题之后的所有内容当一节
            val single = listOf("正文" to lines.drop(titleHead.line + 1).joinToString("\n").trim())
            Built(single, flatOutline(single))
        } else {
            slice(lines, heads, level, titleHead.line + 1)
        }
        if (built.sections.isEmpty() && picked != null) {
            // 认错了标记（比如这份讲义根本没有 `###`）：退回自动，别给一个空列表
            return parse(raw, fallbackTitle, MARK_AUTO)
        }
        val (kept, outline) = mergeThin(built.sections, built.outline)
        if (kept.isEmpty()) {
            // 认错了标记又退不回去：至少给一节，别让阅读器开成空白页
            val single = listOf("正文" to raw.trim())
            return Doc(
                planOf(title, raw, single, flatOutline(single)),
                contentsOf(single),
                MARK_AUTO,
            )
        }
        return Doc(
            planOf(title, raw, kept, outline),
            contentsOf(kept),
            picked?.toString() ?: MARK_AUTO,
        )
    }

    /** 一节都没有分组时的目录：平铺成一列，和以前一样。 */
    private fun flatOutline(sections: List<Pair<String, String>>): List<OutlineNode> =
        sections.indices.map { OutlineNode(title = sections[it].first, depth = 0, step = it) }

    /**
     * 把过短的小节并进上一节。
     *
     * 原来是把短小节直接丢掉——但「短」不等于「空」，一节只有一句话也是正文，
     * 丢掉就再也读不到了。并进去时把标题留成小标题，位置和信息都在。
     *
     * 合并会让节号整体前移，目录里指向节号的条目要跟着改，所以一并返回新目录。
     */
    private fun mergeThin(
        sections: List<Pair<String, String>>,
        outline: List<OutlineNode>,
    ): Pair<List<Pair<String, String>>, List<OutlineNode>> {
        if (sections.none { it.second.length < MIN_BODY }) return sections to outline

        val out = mutableListOf<Pair<String, String>>()
        // 旧节号 -> 新节号。被并掉的节映射到它融进去的那一节。
        val remap = IntArray(sections.size)
        val merged = BooleanArray(sections.size)
        sections.forEachIndexed { index, (name, body) ->
            if (body.length >= MIN_BODY || out.isEmpty()) {
                remap[index] = out.size
                out += name to body
            } else {
                remap[index] = out.lastIndex
                merged[index] = true
                val last = out.removeAt(out.lastIndex)
                out += last.first to (last.second + "\n\n## " + name + "\n\n" + body).trim()
            }
        }
        val nodes = outline.mapNotNull { node ->
            val step = remap.getOrNull(node.step) ?: node.step
            when {
                node.group -> node.copy(step = step)
                // 已被并进上一节：它自己的目录行要去掉，否则两条指向同一节
                merged.getOrNull(node.step) == true -> null
                else -> node.copy(step = step)
            }
        }
        return out to settle(nodes, out.size)
    }

    /**
     * 收尾：把指到「不存在的节」的条目清掉，然后按节号排一下段落顺序。
     *
     * 分组标题后面如果一节都没跟（文末粘着一个「第 3 部分」），它就没有落点，留着点不动。
     */
    private fun settle(nodes: List<OutlineNode>, total: Int): List<OutlineNode> {
        if (total <= 0) return emptyList()
        val last = total - 1
        return nodes.filter { it.step in 0..last }
    }

    /**
     * 找出真正的标题行：跳过围栏代码块，只认 `#` 后面跟空格或行尾的那些。
     */
    private fun headings(lines: List<String>): List<Head> {
        val out = mutableListOf<Head>()
        var fence: String? = null

        lines.forEachIndexed { index, line ->
            val trimmed = line.trimStart()
            if (fence == null) {
                if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                    fence = trimmed.take(3)
                    return@forEachIndexed
                }
                if (trimmed.isEmpty() || trimmed[0] != '#') return@forEachIndexed
                val level = trimmed.takeWhile { it == '#' }.length
                if (level > 6) return@forEachIndexed
                val rest = trimmed.drop(level)
                // `#标题` 和 `#hashtag` 不是标题
                if (rest.isNotEmpty() && !rest.startsWith(" ")) return@forEachIndexed
                out += Head(index, level, rest.trim())
            } else if (trimmed.startsWith(fence)) {
                fence = null
            }
        }
        return out
    }

    /**
     * 这一份讲义按几级标题分节。
     *
     * 第一判据是**编号**：书里 `### 0.1` 有 146 个、`## 第 3 章` 用中文编号，
     * 两级都带编号时取最深的那一级——那才是作者眼里的「一节」。
     * 而 `## 1.1 读题` 下面跟着一堆没编号的小提问（`### 每类有多少张？`）时，
     * 只有 `##` 算编号层级，节就停在 `##`，那些小提问留作正文小标题。
     *
     * 没编号可依的讲义退回老规矩：按 `## → ### → #` 的固定偏好挑，
     * 这是这批教程一直在用的切法，不能因为换了算法就把已读的讲义切散。
     */
    private fun sectionLevel(rest: List<Head>): Int {
        if (rest.isEmpty()) return 0
        val counts = rest.groupingBy { it.level }.eachCount()
        val eligible = (2..5).filter { (counts[it] ?: 0) >= 2 }
        // 用得最多的那一级。编号还得比它更浅（或就是它）才算目录层级：
        // 有的讲义把 `#### 1. …` 当正文里的列举，那一级虽然「带编号」，
        // 但比真正的小节还深，按它切只会把一节拆成十几个碎片。
        val busiest = eligible.maxByOrNull { counts[it] ?: 0 } ?: 1

        val numbered = eligible
            .filter { it <= busiest }
            .filter { level ->
                val heads = rest.filter { it.level == level }
                heads.count { looksNumbered(it.text) } >= heads.size * NUMBERED
            }
            .maxOrNull()

        if (numbered != null) {
            if ((counts[numbered] ?: 0) <= MAX_SECTIONS) return numbered
            // 切得太碎：退到它上面那些编号级别里节数够粗的一个
            val coarser = eligible.filter { it < numbered }
                .sortedWith(compareByDescending<Int> { counts[it] ?: 0 }.thenBy { it })
            return coarser.firstOrNull { (counts[it] ?: 0) <= MAX_SECTIONS } ?: numbered
        }

        return listOf(2, 3, 1, 4, 5, 6).firstOrNull { (counts[it] ?: 0) >= 2 }
            ?: rest.minOf { it.level }
    }

    private fun looksNumbered(title: String): Boolean =
        numberedStart.containsMatchIn(title) || numberedCn.containsMatchIn(title)

    /**
     * 比 leaf 浅、但下面还挂着更深标题的行号。
     *
     * 只用来判断「这个标题是分组还是一节」：`## 第 2 章` 底下如果直接是 `## 第 3 章`，
     * 它没有小节可包，自己就该是一节；否则它的正文会被塞进下一章的第一节。
     */
    private fun hasChild(heads: List<Head>, index: Int): Boolean {
        val level = heads[index].level
        for (j in index + 1 until heads.size) {
            val other = heads[j]
            if (other.level <= level) return false
            if (other.level > level) return true
        }
        return false
    }

    private class Built(
        val sections: List<Pair<String, String>>,
        val outline: List<OutlineNode>,
    )

    /**
     * 按 [level] 切成「正文节 + 目录」。
     *
     * - 等于 [level] 的标题开新节；
     * - 比它浅、底下真有小节的（`## 第 1 章`）不开节，记成目录里的一个分组，
     *   它连同后面的引言挂到**下一节**的开头，这样「第 1 章」正好出现在它覆盖的那几节之前；
     * - 比它浅、底下空无一节的（正文只有一段导语的 `## 第 2 章`），自己就是一节；
     * - 更深的标题（`#### 1.1.1`）留在正文里，照常当小标题渲染。
     */
    private fun slice(
        lines: List<String>,
        heads: List<Head>,
        level: Int,
        from: Int,
    ): Built {
        val byLine = heads.associateBy { it.line }
        val childless = heads.indices
            .filter { heads[it].level < level && !hasChild(heads, it) }
            .map { heads[it].line }
            .toSet()

        val sections = mutableListOf<Pair<String, String>>()
        val outline = mutableListOf<OutlineNode>()
        // 当前所处的分组路径：(级别, 标题)。级别只用来判断谁是谁的父节点。
        val groups = mutableListOf<Pair<Int, String>>()
        // 还没找到归属的「部分 / 章」标题与它们的引言
        val pending = mutableListOf<String>()
        var title: String? = null
        var body = mutableListOf<String>()

        fun flush() {
            title?.let { sections += it to body.joinToString("\n").trim() }
            title = null
            body = mutableListOf()
        }

        for (i in from until lines.size) {
            val head = byLine[i]
            if (head == null) {
                if (title != null) body += lines[i] else pending += lines[i]
                continue
            }
            val asSection = head.level == level || head.line in childless
            when {
                asSection -> {
                    // 只有全文开篇（还没进任何分组、也没切出任何一节）的引言才单独成「前言」。
                    // 已经进了某一章，那段话是章的开场白，属于下一节，不能单拎成一节——
                    // 目录里在章下面挂一条「前言」纯属添乱。
                    if (title == null && sections.isEmpty() && outline.isEmpty() &&
                        pending.joinToString("\n").trim().length >= MIN_BODY
                    ) {
                        outline += OutlineNode("前言", 0, 0)
                        sections += "前言" to pending.joinToString("\n").trim()
                        pending.clear()
                    }
                    flush()
                    // 浅标题自己当一节时，先把跟它同级的旧分组弹掉，它的缩进才对
                    while (groups.isNotEmpty() && groups.last().first >= head.level) {
                        groups.removeAt(groups.lastIndex)
                    }
                    title = head.text.ifBlank { "第 ${sections.size + 1} 节" }
                    outline += OutlineNode(title.orEmpty(), groups.size, sections.size)
                    body = pending.toMutableList()
                    pending.clear()
                }

                head.level < level -> {
                    flush()
                    while (groups.isNotEmpty() && groups.last().first >= head.level) {
                        groups.removeAt(groups.lastIndex)
                    }
                    val name = head.text.ifBlank { "第 ${outline.size + 1} 部分" }
                    groups += head.level to name
                    outline += OutlineNode(name, groups.size - 1, sections.size, group = true)
                    // 组标题不当正文：塞进正文的话，它会印在第一个小标题的下面，
                    // 看着像「第 7 章」属于 7.1。章名改由通读页的章首提示渲染在节标题上方。
                }

                else -> if (title != null) body += lines[i] else pending += lines[i]
            }
        }
        flush()

        // 文末还挂着「部分」标题却没有下一节，并回最后一节，别丢
        if (pending.isNotEmpty() && sections.isNotEmpty()) {
            val last = sections.removeAt(sections.lastIndex)
            sections += last.first to (last.second + "\n" + pending.joinToString("\n")).trim()
        }
        return Built(sections, settle(outline, sections.size))
    }

    /**
     * 按引用块切段：每个引用块开一节，块里的第一句当标题，其余算正文。
     *
     * 有些讲义（尤其是从网页剪下来的、或者拿引用块当章节牌的）既没有 `#` 也没有
     * 编号，节与节的边界就是那一条竖线。这种情况下 `#` 一个都匹配不上，
     * 只能按引用块切。
     */
    private fun quoteSections(lines: List<String>): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        var title: String? = null
        var body = mutableListOf<String>()
        // 第一个引用块之前的内容（书名、导语）不能丢，挂到第一节开头
        val pending = mutableListOf<String>()
        var fence: String? = null

        fun flush() {
            title?.let { out += it to body.joinToString("\n").trim() }
            title = null
            body = mutableListOf()
        }

        fun put(line: String) {
            if (title == null) pending += line else body += line
        }

        var i = 0
        while (i < lines.size) {
            val trimmed = lines[i].trimStart()
            if (fence != null) {
                if (trimmed.startsWith(fence)) fence = null
                put(lines[i])
                i++
                continue
            }
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                fence = trimmed.take(3)
                put(lines[i])
                i++
                continue
            }
            if (!trimmed.startsWith(">")) {
                put(lines[i])
                i++
                continue
            }

            val run = mutableListOf<String>()
            while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                run += lines[i].trimStart().removePrefix(">").trim()
                i++
            }
            val headAt = run.indexOfFirst { it.isNotBlank() }
            val head = if (headAt >= 0) run[headAt] else ""
            if (head.isBlank()) {
                run.forEach { put(it) }
                continue
            }
            flush()
            // 只摘掉成对的强调标记：原来的 [*`_] 会把标题里正常的下划线、星号一起删掉。
            title = head.replace(Regex("\\*\\*|__|`"), "").trim().ifBlank { "第 ${out.size + 1} 节" }
            body = run.toMutableList()
            body.removeAt(headAt)
            if (pending.isNotEmpty()) {
                body = (pending + body).toMutableList()
                pending.clear()
            }
        }
        flush()
        return out
    }

    private fun planOf(
        title: String,
        raw: String,
        sections: List<Pair<String, String>>,
        outline: List<OutlineNode>,
    ): LessonPlan {
        val steps = sections.mapIndexed { index, (name, body) ->
            StepBrief(
                n = index + 1,
                title = name.replace(Regex("\\s+"), " ").trim(),
                // 讲义不是「第几步」，目录里挂一句「讲义」纯属占地方，留空。
                stage = "",
                goal = lead(body),
                judgeKind = "none",
            )
        }
        val track = TrackDetector.detect(raw)
        // 分类必须看内容，不能看 Track：一份用 numpy 讲回归的讲义满篇都是代码特征，
        // 但它的学科是机器学习。Track 决定怎么教，分类决定它属于哪一门。
        val guessed = Subject.guess(raw, title)
        return LessonPlan(
            title = title.take(MAX_TITLE),
            kind = track.key,
            oneLine = "${sections.size} 节",
            tags = if (guessed != null) listOf(guessed) else Subject.normalize(emptyList(), track, title),
            steps = steps,
            needsRun = false,
            outline = outline,
        )
    }

    private fun contentsOf(sections: List<Pair<String, String>>): Map<Int, StepContent> =
        sections.mapIndexed { index, (_, body) ->
            StepContent(
                n = index + 1,
                blocks = listOf(Block("core", body)),
                // 讲义类没有提问：question 留空，学习页会自动隐藏答题卡。
                question = Question(),
                hints = emptyList(),
                onCorrect = "",
                summary = emptyList(),
            )
        }.associateBy { it.n }

    /**
     * 每一章从哪一节开始，`节号 -> 章名`。通读时在节前印一行小字，翻到哪一章心里有数。
     *
     * 只给分组的第一节盖印：同一章里第二、三节不再重复章名。
     * 嵌套时印整条路径（`第二编 · 第 5 章`），只印「第 5 章」会不知道自己在哪一编。
     */
    fun groupHeaders(plan: LessonPlan): Map<Int, String> {
        if (plan.outline.isEmpty()) return emptyMap()
        val path = mutableListOf<String>()
        val out = mutableMapOf<Int, String>()
        plan.outline.forEach { node ->
            if (!node.group) return@forEach
            while (path.size > node.depth) path.removeAt(path.lastIndex)
            while (path.size < node.depth) path += ""
            if (path.size == node.depth) path += node.title else path[node.depth] = node.title
            out[node.step] = path.joinToString(" · ")
        }
        return out
    }

    /** 取正文第一句当这节的摘要，目录里能看到「这节讲什么」。 */
    private fun lead(body: String): String {
        val first = body.lines()
            .asSequence()
            .map { it.trim() }
            .firstOrNull {
                it.isNotEmpty() && !it.startsWith("```") && !it.startsWith("#") &&
                    !it.startsWith("|") && !it.startsWith(">") && !it.startsWith("---")
            }
            ?: return ""
        return first.replace(Regex("[*`_]"), "").take(38)
    }
}
