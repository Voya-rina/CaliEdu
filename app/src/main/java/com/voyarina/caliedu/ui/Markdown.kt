package com.voyarina.caliedu.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voyarina.caliedu.core.QaParser

sealed class MdNode {
    data class Head(val level: Int, val text: String) : MdNode()
    data class Para(val text: String) : MdNode()
    data class Bullet(val items: List<String>, val ordered: Boolean) : MdNode()
    data class Code(val lang: String, val code: String) : MdNode()
    data class Quote(val text: String) : MdNode()
    data class Table(val head: List<String>, val rows: List<List<String>>) : MdNode()
    data class Math(val tex: String) : MdNode()
    /** 讲义里的「Q: … A: …」：问题照常读，答案先遮住。 */
    data class Quiz(val question: String, val answer: String) : MdNode()
    data object Rule : MdNode()
}

/** 答案里的一段：普通文字，或一段围栏代码。 */
internal sealed class AnswerPart {
    data class Text(val source: String) : AnswerPart()
    data class Code(val lang: String, val code: String) : AnswerPart()
}

private val tableRule = Regex("""^:?-{2,}:?$""")
private val orderedLine = Regex("""^\d+[.)]\s+""")

fun parseMarkdown(source: String): List<MdNode> {
    val lines = source.replace("\r\n", "\n").split("\n")
    val out = mutableListOf<MdNode>()
    val para = StringBuilder()
    var i = 0

    fun flush() {
        if (para.isNotBlank()) {
            out += MdNode.Para(para.toString().trim())
            para.clear()
        }
    }

    while (i < lines.size) {
        val line = lines[i].trim()
        when {
            line.startsWith("```") -> {
                flush()
                val lang = line.removePrefix("```").trim()
                val body = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    body += lines[i]
                    i++
                }
                out += MdNode.Code(lang, body.joinToString("\n"))
                i++
            }

            line.startsWith("$$") || line.startsWith("\\[") -> {
                flush()
                // 模型偶尔会用 \[ ... \] 写独立公式，一并接住，免得整行当普通文字排出来。
                val (open, close) = if (line.startsWith("\\[")) "\\[" to "\\]" else "$$" to "$$"
                val body = StringBuilder(line.removePrefix(open))
                while (!body.contains(close) && i + 1 < lines.size) {
                    i++
                    body.append('\n').append(lines[i].trim())
                }
                val tex = body.toString().removeSuffix(close).trim()
                if (tex.isNotEmpty()) out += MdNode.Math(tex)
                i++
            }

            line.startsWith("#") -> {
                flush()
                val level = line.takeWhile { it == '#' }.length
                out += MdNode.Head(level, line.drop(level).trim())
                i++
            }

            line.startsWith(">") -> {
                flush()
                val quote = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quote += lines[i].trim().removePrefix(">").trim()
                    i++
                }
                // 保留行：引用块里常是「Q + A + 几条编号」，拼成一行会变成
                // 「三个原因 1. xxx 2. yyy」，遮罩点开之后没法读。
                out += MdNode.Quote(quote.joinToString("\n").trim())
            }

            line.startsWith("- ") || line.startsWith("* ") -> {
                flush()
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val t = lines[i].trim()
                    if (t.startsWith("- ") || t.startsWith("* ")) {
                        items += t.drop(2).trim()
                        i++
                    } else break
                }
                out += MdNode.Bullet(items, ordered = false)
            }

            orderedLine.containsMatchIn(line) -> {
                flush()
                val items = mutableListOf<String>()
                while (i < lines.size && orderedLine.containsMatchIn(lines[i].trim())) {
                    items += lines[i].trim()
                    i++
                }
                out += MdNode.Bullet(items, ordered = true)
            }

            line.startsWith("|") -> {
                flush()
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    rows += lines[i].trim().trim('|').split('|').map { it.trim() }
                    i++
                }
                val data = rows.filterNot { row -> row.all { tableRule.matches(it) } }
                when {
                    data.size >= 2 -> out += MdNode.Table(data.first(), data.drop(1))
                    data.size == 1 -> out += MdNode.Para(data.first().joinToString("  "))
                }
            }

            line == "---" || line == "***" -> {
                flush()
                out += MdNode.Rule
                i++
            }

            line.isEmpty() -> {
                flush()
                i++
            }

            else -> {
                para.append(line).append(' ')
                i++
            }
        }
    }
    flush()
    return mergeQuiz(out)
}

/**
 * 把「Q: … A: …」从普通段落和引用块里提出来。
 *
 * 三种写法都要认：同一段里一句 Q 一句 A；中间空了一行、Q 和 A 各成一段；
 * 以及讲义最常用的 `> **Q：** …`（整块引用）。
 * 弄错的代价是整段问答按正文排出来，答案直接摊在眼前。
 */
private fun mergeQuiz(nodes: List<MdNode>): List<MdNode> {
    val out = mutableListOf<MdNode>()
    var i = 0
    while (i < nodes.size) {
        val text = quizTextOf(nodes[i])
        if (text != null) {
            val same = QaParser.splitAll(text)
            if (same.isNotEmpty()) {
                // 紧跟着 A 的代码块通常还在回答它——例如「A：可以单独测这一层。」后直接贴代码。
                // 只归给最后一组问答，前面几组的答案不能把后面的代码吞进去。
                val (extra, after) = followingCode(nodes, i + 1)
                same.forEachIndexed { index, qa ->
                    out += MdNode.Quiz(qa.question, qa.answer + if (index == same.lastIndex) extra else "")
                }
                i = after
                continue
            }
            val question = QaParser.questionOf(text)
            if (question != null && i + 1 < nodes.size) {
                val answer = quizTextOf(nodes[i + 1])?.let { QaParser.answerOf(it) }
                if (answer != null) {
                    val (extra, after) = followingCode(nodes, i + 2)
                    out += MdNode.Quiz(question, answer + extra)
                    i = after
                    continue
                }
            }
        }
        out += nodes[i]
        i++
    }
    return out
}

/** 把紧跟着问答的连续代码块拼回答案文本，交给 [splitAnswerParts] 统一切成段。 */
private fun followingCode(nodes: List<MdNode>, from: Int): Pair<String, Int> {
    val out = StringBuilder()
    var i = from
    while (i < nodes.size && nodes[i] is MdNode.Code) {
        val code = nodes[i] as MdNode.Code
        out.append("\n```").append(code.lang).append('\n').append(code.code).append("\n```\n")
        i++
    }
    return out.toString() to i
}

/**
 * 把答案拆成文字段和围栏代码段。
 *
 * 之前整段答案交给 `inlineMarkdown`，它把每个反引号都当行内代码配对，
 * ` ```python … ``` ` 于是变成几段错乱的行内代码：没高亮、没换行、没底色。
 * 这里按围栏切开，代码段交给真正的 CodeBlock 渲染。
 *
 * 引用块里的答案已经被引号剥过，但兼容仍带 `>` 的写法；模型写出来的字面量 `\n` 也先还原。
 */
internal fun splitAnswerParts(raw: String): List<AnswerPart> {
    val lines = repairNewlines(raw).replace("\r\n", "\n").lines()
    val out = mutableListOf<AnswerPart>()
    val text = StringBuilder()
    val code = StringBuilder()
    var marker: Char? = null
    var lang = ""

    fun flushText() {
        val value = text.toString().trim()
        if (value.isNotBlank()) out += AnswerPart.Text(value)
        text.clear()
    }

    fun flushCode() {
        out += AnswerPart.Code(lang, code.toString().trimEnd('\n', '\r'))
        code.clear()
        lang = ""
        marker = null
    }

    lines.forEach { line ->
        val t = stripQuote(line).trim()
        if (marker == null) {
            val open = t.length >= 3 && (t.startsWith("```") || t.startsWith("~~~"))
            val rest = if (open) t.dropWhile { it == t.first() }.trim() else ""
            if (open && (rest.isEmpty() || rest.none { it.isWhitespace() })) {
                flushText()
                marker = t.first()
                lang = rest
            } else {
                text.append(line).append('\n')
            }
        } else if (t.length >= 3 && t.count { it == marker } >= 3 && t.all { it == marker || it.isWhitespace() }) {
            flushCode()
        } else {
            code.append(stripQuote(line)).append('\n')
        }
    }
    if (marker != null) flushCode()
    flushText()
    return out
}

private fun stripQuote(line: String): String {
    var out = line.trimStart()
    while (out.startsWith(">")) out = out.removePrefix(">").trimStart()
    return out
}

/**
 * 可能写着问答的节点。
 *
 * 引用块是讲义里最常见的排版；列表项也不能漏——很多人把问答写成
 * `- **Q：** … / - **A：** …`，只认段落会把整组问答原样印出来。
 * 列表里夹着普通条目时不合并，避免把正文吞进答案。
 */
private fun quizTextOf(node: MdNode): String? = when (node) {
    is MdNode.Para -> node.text
    is MdNode.Quote -> node.text
    is MdNode.Bullet -> {
        val qaItems = node.items.takeWhile {
            QaParser.questionOf(it) != null || QaParser.answerOf(it) != null
        }
        if (qaItems.isNotEmpty() && QaParser.questionOf(qaItems.first()) != null) {
            qaItems.joinToString("\n")
        } else null
    }
    else -> null
}

fun inlineMarkdown(source: String, skin: Skin): AnnotatedString {
    // \u0003 是转义后的字面美元号：\$5 应该原样显示 $5，不能和公式的 $ 配对。
    val text = repairNewlines(source)
        .replace("\\$", "\u0003")
        .replace("**", "\u0001")
        .replace("`", "\u0002")
    val out = AnnotatedString.Builder()
    var bold = false
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c == '\u0001' -> {
                bold = !bold
                i++
            }

            c == '\u0002' -> {
                val end = text.indexOf('\u0002', i + 1)
                if (end > i) {
                    out.pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = skin.bodySize * 0.9f,
                            background = skin.codeBg,
                            color = skin.text,
                        )
                    )
                    out.append(text.substring(i + 1, end))
                    out.pop()
                    i = end + 1
                } else {
                    out.append(c)
                    i++
                }
            }

            c == '\u0003' -> {
                out.append('$')
                i++
            }

            // 模型也常写 \( ... \) 和 \[ ... \]，一并当公式接住，别把反斜杠印出来。
            c == '\\' && i + 1 < text.length && (text[i + 1] == '(' || text[i + 1] == '[') -> {
                val close = if (text[i + 1] == '(') "\\)" else "\\]"
                val end = text.indexOf(close, i + 2)
                if (end > i + 2) {
                    out.pushStyle(mathStyle(skin))
                    out.append(TexLite.convert(text.substring(i + 2, end)))
                    out.pop()
                    i = end + 2
                } else {
                    out.append(c)
                    i++
                }
            }

            // 段落中间夹的 $$...$$：块级解析只在行首认它，这里兜住剩下的。
            text.startsWith("$$", i) -> {
                val end = text.indexOf("$$", i + 2)
                if (end > i + 2) {
                    out.pushStyle(mathStyle(skin))
                    out.append(TexLite.convert(text.substring(i + 2, end)))
                    out.pop()
                    i = end + 2
                } else {
                    out.append('$')
                    i++
                }
            }

            c == '$' -> {
                // 只在这一行里找闭合的 $。跨行的「公式」几乎都是模型忘了关，
                // 真按跨行配对，整段中文都会被塞进 mathStyle 里。
                val lineEnd = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                val close = text.indexOf('$', i + 1)
                if (close in (i + 2) until lineEnd && looksLikeMath(text.substring(i + 1, close))) {
                    out.pushStyle(mathStyle(skin))
                    out.append(TexLite.convert(text.substring(i + 1, close)))
                    out.pop()
                    i = close + 1
                } else if (close < 0 || close >= lineEnd) {
                    // 没闭合就认到行尾为止：宁可把这一行按公式渲染，也好过印出 `$f(a)=\frac{..}`。
                    val rest = text.substring(i + 1, lineEnd).trim()
                    if (looksLikeMathLine(rest)) {
                        out.pushStyle(mathStyle(skin))
                        out.append(TexLite.convert(rest))
                        out.pop()
                        i = lineEnd
                    } else {
                        out.append(c)
                        i++
                    }
                } else {
                    out.append(c)
                    i++
                }
            }

            else -> {
                if (bold) {
                    out.pushStyle(SpanStyle(fontWeight = FontWeight.Medium, color = skin.text))
                    out.append(c)
                    out.pop()
                } else {
                    out.append(c)
                }
                i++
            }
        }
    }
    return out.toAnnotatedString()
}

/**
 * 一对 `$` 之间的内容到底是不是公式。
 *
 * 中文段落里美元号更常见的是钱：`价格 $5，另一件 $8` 如果当公式算，
 * 中间那一段会被塞进公式字体，读起来像排版坏了。宁可漏排一个公式，
 * 也不要把正常句子切开——所以这里只做保守判断。
 */
private fun looksLikeMath(body: String): Boolean {
    if (body.isEmpty() || body.length > 90) return false
    if (body.contains('\n')) return false
    if (body.any { it in '\u4e00'..'\u9fff' } && !body.contains('\\')) return false
    return true
}

/**
 * 未闭合 `$` 之后的那一段：能按公式排就一定比印出反斜杠强，但不能把中文、
 * 也不能把「$8」「$5.5」这种价格吞进公式。长度上限比 [looksLikeMath] 宽，推导式本来就长。
 */
private fun looksLikeMathLine(body: String): Boolean {
    if (body.length < 2 || body.length > 200) return false
    if (body.any { it in '\u4e00'..'\u9fff' } && !body.contains('\\')) return false
    if (body.all { it.isDigit() || it in ".," }) return false
    return true
}

/**
 * 模型经常把换行写成字面量 `\n`（反斜杠 + n），正文于是整段粘成一行。
 *
 * 不能只看「n 后面是不是字母」——`$f(a)=0\nf'(x)>0` 里 `\n` 后面就是 f，
 * 但那是换行，不是命令。所以按完整命令名判断：只有 `\nabla`、`\neq`、`\nu`
 * 这些真实存在的命令才保留，其余一律当换行。
 */
internal fun repairNewlines(source: String): String {
    if (!source.contains("\\n")) return source
    val out = StringBuilder(source.length + 8)
    var i = 0
    while (i < source.length) {
        if (source[i] == '\\' && source.getOrNull(i + 1) == 'n') {
            var j = i + 2
            while (j < source.length && (source[j] in 'a'..'z' || source[j] in 'A'..'Z')) j++
            if (source.substring(i + 1, j) !in LATEX_N_COMMANDS) {
                out.append('\n')
                i += 2
                continue
            }
        }
        out.append(source[i])
        i++
    }
    return out.toString()
}

/** 真正以 `\n` 开头的 LaTeX 命令。除这些以外，`\n` 都是模型想换行。 */
private val LATEX_N_COMMANDS = setOf(
    "nabla", "natural", "ncong", "ne", "nearrow", "neg", "neq", "newline",
    "ngeq", "nleq", "nmid", "nonumber", "nolimits", "normalsize", "not", "notin",
    "nparallel", "nrightarrow", "nsim", "nsubseteq", "nsupseteq", "nu", "nvdash",
    "nwarrow",
)

/**
 * 正文第一行常常是一个和步骤同名的小标题：MATH_TEACH 要求「### 动作名」，
 * 模型基本照抄步骤标题，于是同一个名字上下连着出现两次。标题已经显示过了，这里去掉。
 */
internal fun dropDuplicateTitle(md: String, title: String): String {
    val lines = md.trimStart().lines()
    val first = lines.firstOrNull()?.trim().orEmpty()
    if (!first.startsWith("#")) return md
    if (first.trimStart('#').trim() != title.trim()) return md
    return lines.drop(1).joinToString("\n").trimStart()
}

private fun mathStyle(skin: Skin) = SpanStyle(
    fontFamily = FontFamily.Serif,
    fontSize = skin.bodySize * 1.02f,
    color = if (skin.style == UiStyle.PRINT) skin.accentDeep else skin.text,
)

@Composable
fun Markdown(source: String, modifier: Modifier = Modifier) {
    val skin = LocalSkin.current
    val nodes = remember(source) { parseMarkdown(source) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (skin.justify) 9.dp else 11.dp)) {
        nodes.forEach { node ->
            when (node) {
                is MdNode.Head -> HeadBlock(node, skin)

                is MdNode.Para -> {
                    val styled = remember(node.text, skin) { inlineMarkdown(node.text, skin) }
                    Text(
                        text = styled,
                        fontSize = skin.bodySize,
                        lineHeight = skin.bodyLine,
                        color = skin.text,
                        textAlign = if (skin.justify) TextAlign.Justify else TextAlign.Start,
                    )
                }

                is MdNode.Quiz -> QuizCard(node, skin)

                is MdNode.Bullet -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    node.items.forEach { item ->
                        val styled = remember(item, skin) { inlineMarkdown(item, skin) }
                        Row {
                            Text(
                                text = if (node.ordered) "" else "·",
                                fontSize = skin.bodySize,
                                lineHeight = skin.bodyLine,
                                color = skin.accent,
                                modifier = Modifier.width(if (node.ordered) 0.dp else 14.dp),
                            )
                            Text(
                                text = styled,
                                fontSize = skin.bodySize,
                                lineHeight = skin.bodyLine,
                                color = skin.text,
                            )
                        }
                    }
                }

                is MdNode.Code -> CodeBlock(node.lang, node.code, skin)

                is MdNode.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(if (skin.style == UiStyle.PRINT) skin.amber else skin.line)
                    )
                    Spacer(Modifier.width(12.dp))
                    val styled = remember(node.text, skin) { inlineMarkdown(node.text, skin) }
                    Text(
                        text = styled,
                        fontSize = skin.bodySize * 0.97f,
                        lineHeight = skin.bodyLine,
                        color = skin.sub,
                    )
                }

                is MdNode.Table -> TableBlock(node, skin)

                is MdNode.Math -> Derivation(node.tex, skin)

                MdNode.Rule -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(skin.line)
                )
            }
        }
    }
}

/**
 * 推导行：左边一道竖线，式子按 TeX 排出来。
 * 竖线用 drawBehind 画，跟着内容高度走——分式一高，线也跟着高。
 */
@Composable
private fun Derivation(tex: String, skin: Skin) {
    val tone = if (skin.style == UiStyle.PRINT) skin.accentDeep else skin.text
    Box(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    color = skin.accent.copy(alpha = 0.32f),
                    size = androidx.compose.ui.geometry.Size(1.5.dp.toPx(), size.height),
                )
            }
            .padding(start = 15.dp, top = 4.dp, bottom = 4.dp)
    ) {
        Tex.MathLine(
            tex = tex,
            size = skin.bodySize * 1.14f,
            color = tone,
        )
    }
}

@Composable
private fun HeadBlock(node: MdNode.Head, skin: Skin) {
    val size = when (node.level) {
        1 -> skin.stepTitleSize * 1.12f
        2 -> skin.stepTitleSize
        else -> skin.bodySize * 1.06f
    }
    val color = if (node.level <= 2) skin.accentDeep else skin.text
    val styled = remember(node.text, skin) { inlineMarkdown(node.text, skin) }
    val body: @Composable () -> Unit = {
        Text(
            text = styled,
            fontSize = size,
            lineHeight = size * 1.45f,
            fontWeight = if (node.level <= 2) FontWeight.Bold else skin.stepTitleWeight,
            color = color,
        )
    }
    if (skin.sectionBar && node.level <= 2) {
        Row {
            Box(
                Modifier
                    .width(5.dp)
                    .height((size.value * 1.35f).dp)
                    .background(skin.accent, RoundedCornerShape(1.dp))
            )
            Spacer(Modifier.width(11.dp))
            body()
        }
    } else {
        body()
    }
}

@Composable
private fun CodeBlock(lang: String, code: String, skin: Skin) {
    val tag = when {
        lang.startsWith("output:") -> lang.substringAfter(':')
        lang == "output" -> "unmeasured"
        else -> null
    }
    val label = when (tag) {
        "measured" -> "实测输出"
        "inferred" -> "推断输出"
        "unmeasured" -> "未实测"
        else -> null
    }
    val codeLang = if (tag != null) "text" else lang
    val shape = RoundedCornerShape(skin.radiusBlock)
    val decorated = Modifier
        .fillMaxWidth()
        .background(skin.codeBg, shape)
        .let { base ->
            if (skin.borderWidth > 0.dp && skin.codeBorder != Color.Transparent) {
                base.border(skin.borderWidth, skin.codeBorder, shape)
            } else base
        }
        .padding(horizontal = 13.dp, vertical = 11.dp)

    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }

    Column(decorated) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                label != null -> Text(
                    text = label,
                    fontSize = skin.fs(11f),
                    color = CodeHi.outputTone(tag ?: "unmeasured", skin),
                )

                lang.isNotBlank() && lang != "text" -> Text(
                    text = lang,
                    fontSize = skin.fs(11f),
                    color = skin.sub,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (copied) "已复制" else "复制",
                fontSize = skin.fs(10.5f),
                color = if (copied) skin.accent else skin.sub,
                modifier = Modifier
                    .background(skin.bg.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                    .clickable {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    }
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = CodeHi.highlight(code, codeLang, skin),
            fontFamily = skin.mono,
            fontSize = skin.fs(12.5f),
            lineHeight = skin.fs(20f),
            softWrap = true,
        )
    }
}

@Composable
private fun TableBlock(node: MdNode.Table, skin: Skin) {
    val columnWidth = if (node.head.size <= 2) 150.dp else 120.dp
    Column(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
    ) {
        Row(
            Modifier
                .background(skin.accentSoft)
                .padding(vertical = 6.dp)
        ) {
            node.head.forEach { cell -> Cell(cell, true, columnWidth, skin) }
        }
        node.rows.forEach { row ->
            Row(
                Modifier
                    .padding(vertical = 6.dp)
                    .background(Color.Transparent)
            ) {
                row.forEach { cell -> Cell(cell, false, columnWidth, skin) }
            }
        }
    }
}

@Composable
private fun Cell(text: String, header: Boolean, width: Dp, skin: Skin) {
    Text(
        text = inlineMarkdown(text, skin),
        fontSize = skin.smallSize,
        lineHeight = skin.smallSize * 1.55f,
        color = if (header) skin.accentDeep else skin.text,
        fontWeight = if (header) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 8.dp),
        textAlign = TextAlign.Start,
    )
}

/**
 * 问答卡：问题照常读，答案默认折起来。
 *
 * 读教材时先自己回想一遍，再点开对照，这部分内容才真正过脑子；
 * 一上来就把答案排在问题下面，眼睛会直接跳到答案。
 */
@Composable
private fun QuizCard(node: MdNode.Quiz, skin: Skin) {
    var open by remember(node.answer) { mutableStateOf(false) }
    // 默认涟漪是圆形波：答案在点击瞬间展开，波还按原圆心继续放大，
    // 看起来就是文字中间鼓出一个大阴影。这里换成短促的底色过渡。
    val answerBg by animateColorAsState(
        targetValue = if (open) skin.amberSoft else skin.codeBg,
        animationSpec = tween(140),
    )
    val interaction = remember { MutableInteractionSource() }
    val parts = remember(node.answer) { splitAnswerParts(node.answer) }
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                "Q",
                fontSize = skin.fs(10.5f),
                fontWeight = FontWeight.Bold,
                color = skin.accent,
                modifier = Modifier.padding(top = 4.dp, end = 8.dp),
            )
            Text(
                text = inlineMarkdown(node.question, skin),
                fontSize = skin.bodySize,
                lineHeight = skin.bodyLine,
                color = skin.text,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(7.dp))
        if (!open) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(answerBg, RoundedCornerShape(skin.radiusChoice))
                    .clickable(interactionSource = interaction, indication = null) { open = true }
                    .padding(horizontal = 13.dp, vertical = 10.dp)
            ) {
                Text("答案已遮住 · 点一下对照", fontSize = skin.fs(11.5f), color = skin.sub)
            }
            return@Column
        }
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            parts.forEach { part ->
                when (part) {
                    is AnswerPart.Text -> Box(
                        Modifier
                            .fillMaxWidth()
                            .background(answerBg, RoundedCornerShape(skin.radiusChoice))
                            // 点文字收起；代码段不套这个点击区，否则点代码会误收起。
                            .clickable(interactionSource = interaction, indication = null) { open = false }
                            .padding(horizontal = 13.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = inlineMarkdown(part.source, skin),
                            fontSize = skin.bodySize * 0.97f,
                            lineHeight = skin.bodyLine,
                            color = skin.text,
                        )
                    }

                    is AnswerPart.Code -> CodeBlock(part.lang, part.code, skin)
                }
            }
            Text(
                "收起答案",
                fontSize = skin.fs(11f),
                color = skin.sub,
                modifier = Modifier
                    .clickable(interactionSource = interaction, indication = null) { open = false }
                    .padding(vertical = 3.dp),
            )
        }
    }
}
