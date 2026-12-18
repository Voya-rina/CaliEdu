package com.voyarina.caliedu.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

private val tableRule = Regex("""^:?-{1,}:?$""")
private val orderedLine = Regex("""^\d+[.)]\s+""")

/**
 * 把一行表格切成格子。
 *
 * 直接从 `|` 上切会把 `` `a || b` `` 这种行内代码切成两半，后面的列就整排错位；
 * 所以进反引号之后就不再认分隔符，`\|` 按字面量放进格子里。
 */
private fun splitRow(line: String): List<String> {
    val body = line.trim().removePrefix("|").removeSuffix("|")
    val out = mutableListOf<String>()
    val cell = StringBuilder()
    var tick = false
    var i = 0
    while (i < body.length) {
        val c = body[i]
        when {
            c == '\\' && i + 1 < body.length && body[i + 1] == '|' -> {
                cell.append('|')
                i += 2
            }

            c == '`' -> {
                tick = !tick
                cell.append(c)
                i++
            }

            c == '|' && !tick -> {
                out += cell.toString().trim()
                cell.clear()
                i++
            }

            else -> {
                cell.append(c)
                i++
            }
        }
    }
    out += cell.toString().trim()
    return out
}

/**
 * 补齐表格的行宽。
 *
 * 少一格的行会让后面整列左移，多出来的（行内代码里漏网的 `|`）塞回最后一格——
 * 表格是给人对照着看的，错位一次就废了，宁可把内容挤在一格里。
 */
private fun normalize(rows: List<List<String>>): MdNode.Table {
    val head = rows.first()
    val columns = head.size.coerceAtLeast(2)
    val body = rows.drop(1).map { row ->
        when {
            row.size == columns -> row
            row.size > columns ->
                row.take(columns - 1) + row.drop(columns - 1).joinToString(" | ")
            else -> row + List(columns - row.size) { "" }
        }
    }
    return MdNode.Table(head, body)
}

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
                    rows += splitRow(lines[i].trim())
                    i++
                }
                val data = rows.filterNot { row -> row.all { tableRule.matches(it) } }
                when {
                    data.size >= 2 -> out += normalize(data)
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
 * 引用块里的答案已经被引号剥过，但兼容仍带 `>` 的写法。
 *
 * [repairNl] 控制要不要把字面量 `\n` 还原成换行：讲义正文里那是模型写坏的换行，
 * 但问答的答案里 `\n` 常常就是答案本身（例如讲 `print` 的 end 参数），必须原样印出来。
 */
internal fun splitAnswerParts(raw: String, repairNl: Boolean = true): List<AnswerPart> {
    val source = if (repairNl) repairNewlines(raw) else raw
    val lines = source.replace("\r\n", "\n").lines()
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

fun inlineMarkdown(source: String, skin: Skin, repairNl: Boolean = true): AnnotatedString {
    val text = inlineTokens(source, repairNl)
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
                    out.append(TexLite.styled(text.substring(i + 2, end), skin.bodySize * 0.72f))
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
                    out.append(TexLite.styled(text.substring(i + 2, end), skin.bodySize * 0.72f))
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
                    out.append(TexLite.styled(text.substring(i + 1, close), skin.bodySize * 0.72f))
                    out.pop()
                    i = close + 1
                } else if (close < 0 || close >= lineEnd) {
                    // 没闭合就认到行尾为止：宁可把这一行按公式渲染，也好过印出 `$f(a)=\frac{..}`。
                    val rest = text.substring(i + 1, lineEnd).trim()
                    if (looksLikeMathLine(rest)) {
                        out.pushStyle(mathStyle(skin))
                        out.append(TexLite.styled(rest, skin.bodySize * 0.72f))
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
 * 把行内标记一次性换成单字符占位符，交给 [inlineMarkdown] 逐字扫描。
 *
 * \u0001 = `**`，\u0002 = 行内代码的起止，\u0003 = 转义的 `\$`（显示成字面 `$`）。
 * 代码段必须最先切出来，并且里面的内容一个字都不动：既不做 `**` 与 `\$` 的转换，
 * 也不跑 [repairNewlines]（`'\n'` 写在反引号里就是两个字符的反斜杠 n）。
 * 否则 `int **pp` 的 `**` 会变成粗体开关，一个落单就串到段尾，代码本身也被吃掉。
 */
internal fun inlineTokens(source: String, repairNl: Boolean = true): String {
    fun plain(text: String): String = if (repairNl) repairNewlines(text) else text
    val out = StringBuilder(source.length + 8)
    var i = 0
    while (i < source.length) {
        val tick = source.indexOf('`', i)
        val close = if (tick >= 0) source.indexOf('`', tick + 1) else -1
        if (tick < 0 || close < 0) {
            // 没有配对的 ` 就当普通字符，照常处理剩下的正文
            out.append(escapeInline(plain(source.substring(i))))
            break
        }
        out.append(escapeInline(plain(source.substring(i, tick))))
        out.append('\u0002').append(source, tick + 1, close).append('\u0002')
        i = close + 1
    }
    return out.toString()
}

/** 行内代码之外的 `\$` → 字面美元号，`**` → 粗体开关。 */
private fun escapeInline(text: String): String {
    if (!text.contains('\\') && !text.contains('*')) return text
    val out = StringBuilder(text.length + 4)
    var i = 0
    while (i < text.length) {
        when {
            text[i] == '\\' && text.getOrNull(i + 1) == '$' -> {
                out.append('\u0003')
                i += 2
            }

            text[i] == '*' && text.getOrNull(i + 1) == '*' -> {
                out.append('\u0001')
                i += 2
            }

            else -> {
                out.append(text[i])
                i++
            }
        }
    }
    return out.toString()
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
        MarkdownNodes(nodes, skin)
    }
}

/** 一组节点照原样排下来。引用块里如果塞的是表格 / 列表 / 代码，也复用这一套。 */
@Composable
private fun MarkdownNodes(nodes: List<MdNode>, skin: Skin) {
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

            is MdNode.Quote -> QuoteBlock(node, skin)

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

/**
 * 引用块：左边一道竖线，里面照常排版。
 *
 * 讲义里常用 `>` 把一整段知识框起来，框里常常是表格、列表或者相邻的两段话。
 * 原来把整块按一行普通文字交给 inlineMarkdown，表格就成了 `| 装几个值 | 1 个 |` 这样的字面量。
 * 所以这里先按同样的规则把块内再解析一遍：是整块内容就交给节点渲染，是纯文字才走单行排版。
 * 竖线用 drawBehind 画——比 IntrinsicSize 那一套稳，块里有表格也量得出高度。
 */
@Composable
private fun QuoteBlock(node: MdNode.Quote, skin: Skin) {
    val inner = remember(node.text) { parseMarkdown(node.text) }
    val blocky = inner.any {
        it is MdNode.Table || it is MdNode.Code || it is MdNode.Bullet ||
            it is MdNode.Head || it is MdNode.Math || it is MdNode.Quiz || it is MdNode.Rule
    }
    Box(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    color = if (skin.style == UiStyle.PRINT) skin.amber else skin.line,
                    size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height),
                )
            }
            .padding(start = 15.dp)
    ) {
        if (blocky) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MarkdownNodes(inner, skin)
            }
        } else {
            val styled = remember(node.text, skin) { inlineMarkdown(node.text, skin) }
            Text(
                text = styled,
                fontSize = skin.bodySize * 0.97f,
                lineHeight = skin.bodyLine,
                color = skin.sub,
            )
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

/**
 * 这一块要不要当字符画对待。
 *
 * 只认「没写语言」远远不够：教材里的流程图、知识地图常常是 ```text 包起来的——
 * `text` 只是在说「这不是代码」，不代表它是一条能折行的普通文字。
 * 所以再看一眼内容：有制表符/箭头这类图字、有几行明显偏宽、或者成列对齐（行内连着两个空格）。
 */
internal fun isArtBlock(lang: String, code: String): Boolean {
    val tag = lang.trim().lowercase()
    if (tag.isEmpty()) return true
    if (tag != "text" && tag != "txt" && tag != "plain" && tag != "plaintext") return false
    var glyphs = 0
    var wide = 0
    var columns = 0
    code.lines().forEach { line ->
        glyphs += line.count { it in ART_GLYPHS }
        if (line.length >= 44) wide++
        if (line.contains("  ")) columns++
    }
    return glyphs >= 4 || wide >= 2 || (wide >= 1 && columns >= 3)
}

/** 只是「不写语言」的围栏标签；非字符画时按普通文字折行。 */
private val PLAIN_LANGS = setOf("text", "txt", "plain", "plaintext")

/**
 * 代码 / 纯文本块：照旧自动折行，但只在空白处断，不拆记号。
 *
 * Compose 自带的折行会断在 `+`、`+=` 这类运算符后面：`for (...; m++)` 被拆成
 * `m+` / `++)`，`sum += 1;` 后面隔了一长串空格再跟注释时，`1;` 会被甩到下一行。
 * 这里自己按「格」量宽度，只在空白处折：注释前的空格是断点，`sum += 1;` 留在上一行、
 * 注释整段挪到下一行；`m++`、`+=`、`1;` 这类记号不拆开（单个记号比一整行还长才硬断）。
 */
@Composable
private fun CodeLines(code: String, lang: String, skin: Skin) {
    // 作者为了在宽屏上对齐参数，常把续行缩进写成十几二十格；手机上这点缩进会吃掉大半行宽。
    // 显示前先把缩进统一成 4 空格一级，并把过深的悬挂对齐收回到一级。
    val tidy = remember(code, lang) {
        if (lang.trim().lowercase() in PLAIN_LANGS) code else normalizeIndent(code)
    }
    val styled = remember(tidy, lang, skin) { CodeHi.highlight(tidy, lang, skin) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fontScale = density.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthPx = constraints.maxWidth
        val layout = remember(styled, widthPx, skin, fontScale) {
            // 量宽和画字必须同一套样式：MaterialTheme 的正文默认挂着 0.5sp 字距，
            // 原来量「M」宽时没算它，字实际比量出来的宽，折行后右缘就顶出代码框了。
            val style = TextStyle(
                fontFamily = skin.mono,
                fontSize = skin.fs(12.5f),
                lineHeight = skin.fs(20f),
                letterSpacing = 0.sp,
            )
            // 关键字是粗体，字宽偶尔比常规体宽一点；两种都量，取大的，再留一列余量。
            val regular = measurer.measure("MMMMMMMMMM", style, softWrap = false).size.width
            val bold = measurer.measure("MMMMMMMMMM", style.copy(fontWeight = FontWeight.Bold), softWrap = false).size.width
            val cellW = maxOf(regular, bold) / 10f
            val cols = if (cellW > 0f) (widthPx / cellW).toInt() - 1 else 40
            val lines = layoutCodeLines(styled, cols.coerceAtLeast(8)).map { line ->
                CodeRow(
                    layout = measurer.measure(line.text, style, softWrap = false),
                    group = line.group,
                    baseIndentCells = line.baseIndentCells,
                    linkTo = line.linkTo,
                )
            }
            // cellW 也要带出来：竖线跟着原行的缩进列走，得按格宽算 x
            lines to cellW
        }
        val rows = layout.first
        val cellW = layout.second
        val lineH = with(density) { skin.fs(20f).toPx() }
        val heightDp = with(density) { (rows.size.coerceAtLeast(1) * lineH).toDp() }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(heightDp)
        ) {
            val guide = skin.sub.copy(alpha = 0.30f)
            // 一条原行和它折出的续行算一组：竖线把整组括起来，位置跟着原行的缩进走
            var i = 0
            while (i < rows.size) {
                var j = i
                while (j + 1 < rows.size && rows[j + 1].group == rows[i].group) j++
                if (j > i) {
                    val baseCells = rows[i].baseIndentCells
                    // 放在原行代码内容的左侧（跟着缩进），和代码留 6dp 空。
                    // 顶格代码也走同一个偏移：必须允许落到内容左缘外（代码块自己的 13dp 内边距里），
                    // 否则会被钳回内容区、压在第一个字上。
                    val x = baseCells * cellW - 6.dp.toPx()
                    val top = i * lineH + 2.dp.toPx()
                    drawLine(
                        color = guide,
                        start = Offset(x, top),
                        end = Offset(x, (j + 1) * lineH - 2.dp.toPx()),
                        strokeWidth = 1.dp.toPx(),
                    )
                    // 与上一行相连的缩进（上一行以逗号结尾、本行深一级）：顶部横线连回上一行那条竖线
                    val link = rows[i].linkTo
                    if (link >= 0 && link < baseCells) {
                        val prevX = link * cellW - 6.dp.toPx()
                        drawLine(
                            color = guide,
                            start = Offset(prevX, top),
                            end = Offset(x, top),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                }
                i = j + 1
            }
            rows.forEachIndexed { index, row ->
                val top = index * lineH
                drawText(row.layout, topLeft = Offset(0f, top + (lineH - row.layout.size.height) / 2f))
            }
        }
    }
}

private class CodeRow(
    val layout: TextLayoutResult,
    val group: Int,
    val baseIndentCells: Int,
    val linkTo: Int,
)

/**
 * 收拢缩进，统一成 4 空格一级。
 *
 * 原文里既有 4 空格一级，也有 2 空格一级；还有为了让 `headers=` 对齐到上一行
 * `requests.get(` 的括号里垫的一二十个空格。手机上这些深缩进会吃掉大半行宽。
 * 这里按原有缩进宽度换算层级（按块里最常见的 2/4 格步长），每层输出 4 格，
 * 并限制一行最多比上一档多缩一级：正常的 `def` → `if` → `return` 层级保留，
 * 过深的悬挂对齐收回成「上一档 + 1 级」。
 */
internal fun normalizeIndent(code: String): String {
    val unitText = indentUnit(code)
    val srcUnit = (if (unitText == "\t") 4 else unitText.length).coerceAtLeast(2)
    val lines = code.split('\n')
    val levelOf = mutableMapOf(0 to 0)
    var prevLevel = 0
    var hasPrev = false
    val out = mutableListOf<String>()
    lines.forEach { line ->
        val leadEnd = line.indexOfFirst { it != ' ' && it != '\t' }
        if (leadEnd < 0) {
            out += line
            return@forEach
        }
        var raw = 0
        for (ch in line.substring(0, leadEnd)) raw += if (ch == '\t') 4 else 1
        val level = levelOf[raw] ?: run {
            // 先按原块步长换算到 4 空格一级，再限制「比上一行最多多缩一级」：
            // 上一行 4 格、这一行原写 10 格（为了对齐括号），换算后也只落在 8 格，
            // 不会因为块里别处有 8 格的行就被挤成 12 格。
            val natural = if (raw == 0) 0 else maxOf(1, (raw + srcUnit / 2) / srcUnit)
            val capped = if (hasPrev && raw > 0) minOf(natural, prevLevel + 1) else natural
            levelOf[raw] = capped
            capped
        }
        prevLevel = level
        hasPrev = true
        out += " ".repeat(level * 4) + line.substring(leadEnd)
    }
    return out.joinToString("\n")
}

/**
 * 折行后的一行在原文里的范围（end 不含）。
 * [indent] 是自动折出的续行前面补的缩进（与上一行对齐）；[continuation] 标明它是折出来的续行。
 */
internal data class CodeSlice(
    val start: Int,
    val end: Int,
    val indent: String = "",
    val continuation: Boolean = false,
)

/** 把代码按「格」折行（宽字符占两格，只在空白处断），返回每一行对应的原文区间。 */
internal fun wrapCodeRanges(code: String, maxCols: Int): List<CodeSlice> {
    val cols = maxCols.coerceAtLeast(8)
    val out = mutableListOf<CodeSlice>()
    var lineStart = 0
    while (true) {
        val nl = code.indexOf('\n', lineStart)
        val lineEnd = if (nl < 0) code.length else nl
        wrapLine(code, lineStart, lineEnd, cols, out)
        if (nl < 0) break
        lineStart = nl + 1
    }
    return out
}

/**
 * 屏幕上一行代码：带高亮样式、自动补的缩进格数、是不是折出来的续行，
 * [group] 是它来自原代码的第几行（同一原行折出的续行共用），
 * [baseIndentCells] 是那一原行自己原本的缩进格数。
 */
internal data class CodeLine(
    val text: AnnotatedString,
    val indentCells: Int,
    val continuation: Boolean,
    val group: Int = 0,
    val baseIndentCells: Int = 0,
    /** 上一行以逗号结尾、本行缩进正好深一级时，记上一行的缩进格数（横线连回那里）；否则 -1。 */
    val linkTo: Int = -1,
)

/** 把带高亮的原文切成显示行，续行已补好对齐缩进。 */
internal fun layoutCodeLines(src: AnnotatedString, maxCols: Int): List<CodeLine> {
    val slices = wrapCodeRanges(src.text, maxCols)
    val source = src.text.split('\n')
    val starts = IntArray(source.size)
    var at = 0
    source.forEachIndexed { i, line ->
        starts[i] = at
        at += line.length + 1
    }
    val leads = source.map { leadingCells(it, 0, it.length) }
    val endsComma = source.map { it.trimEnd().endsWith(',') }
    return slices.map { slice ->
        // 组号按切片起点落在第几原行算，不依赖 continuation 标记的连续性
        val group = lineIndexAt(starts, slice.start)
        val baseCells = leads.getOrElse(group) { 0 }
        val prevBase = if (group > 0) leads[group - 1] else 0
        val linkTo = if (group > 0 && endsComma[group - 1] && baseCells > prevBase) prevBase else -1
        val b = AnnotatedString.Builder()
        if (slice.indent.isNotEmpty()) b.append(slice.indent)
        if (slice.end > slice.start) b.append(src.subSequence(slice.start, slice.end))
        CodeLine(
            text = b.toAnnotatedString(),
            indentCells = cellWidth(slice.indent, 0, slice.indent.length),
            continuation = slice.continuation,
            group = group,
            baseIndentCells = baseCells,
            linkTo = linkTo,
        )
    }
}

/** 字符偏移落在第几原行（行首下标单调递增，二分找最后一个 ≤ offset）。 */
private fun lineIndexAt(starts: IntArray, offset: Int): Int {
    var lo = 0
    var hi = starts.size - 1
    while (lo < hi) {
        val mid = (lo + hi + 1) / 2
        if (starts[mid] <= offset) lo = mid else hi = mid - 1
    }
    return lo
}

/** 一行开头原有缩进占几格（tab 按 4 格）。 */
private fun leadingCells(code: String, from: Int, to: Int): Int {
    var i = from
    while (i < to && (code[i] == ' ' || code[i] == '\t')) i++
    return cellWidth(code, from, i)
}

/** 折行后的纯文本（测试用）。 */
internal fun wrapCode(code: String, maxCols: Int): String =
    wrapCodeRanges(code, maxCols).joinToString("\n") { it.indent + code.substring(it.start, it.end) }

/** 保留高亮样式的折行：每行是「自动补的缩进 + 原文切片」，拼回一整段。 */
internal fun wrapAnnotated(src: AnnotatedString, maxCols: Int): AnnotatedString {
    val lines = layoutCodeLines(src, maxCols)
    val b = AnnotatedString.Builder()
    lines.forEachIndexed { index, line ->
        if (index > 0) b.append('\n')
        b.append(line.text)
    }
    return b.toAnnotatedString()
}

/**
 * 这个代码块原本用几格一级：有 tab 用 tab；两格风格（约三分之一以上的缩进行落在 2 mod 4）用两格；其余按四格。
 *
 * 不能只看所有缩进的最大公约数：4 空格代码里常有一两行为了对齐括号写成 6/10/14 格，
 * 和 4/8 混在一起 gcd 就成了 2，整块会被误判成两格风格、缩进翻倍。
 */
private fun indentUnit(code: String): String {
    var tabs = 0
    var odd = 0
    var indented = 0
    code.lineSequence().forEach { line ->
        var i = 0
        while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
        if (i == 0) return@forEach
        val lead = line.substring(0, i)
        if (lead.contains('\t')) {
            tabs++
            return@forEach
        }
        indented++
        if (lead.length % 4 == 2) odd++
    }
    return when {
        tabs > 0 -> "\t"
        odd > 0 && odd * 3 >= indented -> "  "
        else -> "    "
    }
}

private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

/** 从 [from, to) 里找第一个前面隔着空白的行尾注释（块注释、双斜杠或井号）。 */
private fun commentStart(code: String, from: Int, to: Int): Int? {
    var i = from + 1
    while (i < to) {
        val c = code[i]
        val spaced = code[i - 1] == ' ' || code[i - 1] == '\t'
        if (spaced) {
            if (c == '/' && i + 1 < to && (code[i + 1] == '*' || code[i + 1] == '/')) return i
            // Python / Shell 的行尾注释：`x = 1   # 说明`
            if (c == '#') return i
        }
        i++
    }
    return null
}

/** 这段文字在等宽格里占几格：宽字符两格，制表符四格。 */
private fun cellWidth(code: String, from: Int, to: Int): Int {
    var w = 0
    var i = from
    while (i < to) {
        val cp = code.codePointAt(i)
        val n = Character.charCount(cp)
        w += when {
            cp == '\t'.code -> 4
            isWide(cp) -> 2
            else -> 1
        }
        i += n
    }
    return w
}

private fun wrapLine(
    code: String,
    start: Int,
    end: Int,
    cols: Int,
    out: MutableList<CodeSlice>,
) {
    if (start == end) {
        out += CodeSlice(start, start)
        return
    }
    // 这一行自己的缩进；折出来的续行只跟它对齐，不再额外多缩（VS Code 的 wrappingIndent=same）
    var lead = start
    while (lead < end && (code[lead] == ' ' || code[lead] == '\t')) lead++
    val baseIndent = code.substring(start, lead)
    var pos = start
    while (pos < end) {
        val continuation = pos != start
        val indent = if (continuation) baseIndent else ""
        val indentW = cellWidth(indent, 0, indent.length)
        val avail = (cols - indentW).coerceAtLeast(8)
        // 行尾跟的注释（中间隔了空白）：代码本身放得下、连注释放不下时，
        // 断在注释前，整段注释挪到下一行——而不是把 `sum += 1;` 拆成两截。
        val commentAt = commentStart(code, pos, end)
        if (commentAt != null) {
            var head = commentAt
            while (head > pos && (code[head - 1] == ' ' || code[head - 1] == '\t')) head--
            val headWidth = cellWidth(code, pos, head)
            if (head > pos && headWidth <= avail &&
                (cellWidth(code, pos, end) > avail || headWidth + cellWidth(code, commentAt, end) > avail)
            ) {
                // 注释整体挪到下一行，连 `#` / `//` 一起：不能让 `#` 留在上一行末尾、
                // 正文被切到下一行（长对齐空白把行宽撑满时就会出现这种切法）。
                out += CodeSlice(pos, head, indent, continuation)
                pos = commentAt
                continue
            }
        }
        var width = 0
        var i = pos
        while (i < end) {
            val cp = code.codePointAt(i)
            val n = Character.charCount(cp)
            val w = when {
                cp == '\t'.code -> 4
                isWide(cp) -> 2
                else -> 1
            }
            if (width + w > avail) break
            width += w
            i += n
        }
        if (i >= end) {
            out += CodeSlice(pos, end, indent, continuation)
            return
        }
        // 首个片段：缩进空格不能当断点，至少要把第一个非空字符带上；
        // 否则长记号（比如没有空格的 CJK 注释）会在缩进里断开，把整行误标成续行、
        // 还会把原行缩进弄丢，后面的目录组跟着错位。
        if (!continuation && i <= lead && lead < end) i = minOf(end, lead + 1)
        // 正好断在空白上就地断；否则往前找最近的空白，把整个记号挪到下一行
        val atSpace = code[i] == ' ' || code[i] == '\t'
        val floor = if (continuation) pos else lead
        val cut = if (atSpace) {
            i
        } else {
            var j = i - 1
            while (j > floor && code[j] != ' ' && code[j] != '\t') j--
            if (j > floor && (code[j] == ' ' || code[j] == '\t')) j else i
        }
        var trimmed = cut
        while (trimmed > pos && (code[trimmed - 1] == ' ' || code[trimmed - 1] == '\t')) trimmed--
        if (trimmed > pos) out += CodeSlice(pos, trimmed, indent, continuation)
        // 跳过断点处的空白；全是空白的行到这儿就结束了
        var next = cut
        while (next < end && (code[next] == ' ' || code[next] == '\t')) next++
        if (next <= pos) next = minOf(end, i.coerceAtLeast(pos + 1))
        pos = next
    }
}

/** 制表符、方块、箭头：字符画里才会成串出现的那些字。 */
private const val ART_GLYPHS = "─│┌┐└┘├┤┬┴┼━┃═║╔╗╚╝╠╣╦╩╬→←↑↓⇒⇐▶◀●○■□"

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
    // 纯文本块（无语言标签或 text/txt/plain/plaintext）：默认按自动识别的结果，
    // 右上角可手动在「代码逻辑（折行）」与「字符画逻辑（横向拖 + 放大）」之间切换。
    val textBlock = tag == null && (lang.isBlank() || lang.trim().lowercase() in PLAIN_LANGS)
    var artMode by remember(code, lang) { mutableStateOf(isArtBlock(lang, code)) }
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
    var zoom by remember(code) { mutableStateOf(false) }
    val scroll = rememberScrollState()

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
            if (textBlock) {
                Box(
                    Modifier
                        .size(skin.ui(26f))
                        .clickable { artMode = !artMode },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (artMode) Icons.Rounded.GridOn else Icons.Rounded.Code,
                        contentDescription = if (artMode) "按代码逻辑处理" else "按字符画逻辑处理",
                        tint = if (artMode) skin.accent else skin.sub,
                        modifier = Modifier.size(skin.ui(15f)),
                    )
                }
                Spacer(Modifier.width(2.dp))
            }
            if (artMode) {
                Box(
                    Modifier
                        .size(skin.ui(26f))
                        .clickable { zoom = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.ZoomIn,
                        contentDescription = "放大",
                        tint = skin.sub,
                        modifier = Modifier.size(skin.ui(15f)),
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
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
        if (artMode) {
            // 横向拖动而不是折行：字符画的每一列都得对齐，折一次就散了。
            // 也不走行排版：按格宽自己画，汉字占两格，竖线才落在作者写的那一列上。
            val art = rememberArt(code, skin, skin.fs(12.5f))
            val density = LocalDensity.current
            Box(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
                Canvas(Modifier.size(with(density) { art.width.toDp() }, with(density) { art.height.toDp() })) {
                    drawArt(art, skin.codePlain)
                }
            }
        } else {
            CodeLines(code, codeLang, skin)
        }
    }

    if (zoom) {
        CodeZoom(code, skin) { zoom = false }
    }
}

/**
 * 字符画放大镜。
 *
 * 一张流程图摊在手机上是没法读的：一屏只能看到十来列，剩下的要靠拖。
 * 打开时先缩到「整幅都能看见」，再两指放大到自己顺眼的大小、单指拖着走。
 *
 * 缩放平移都自己算了再交给画布画，不用 graphicsLayer：图画在固定大小的格子上，
 * 视口只管裁切和定位——否则一幅宽过屏幕的图会被先裁掉一半，放大也只看得到剩下那半。
 * 底和字都跟着当前皮肤走：浅色模式是纸底黑字，深色模式是深底亮字，不再硬切成一深一浅。
 */
@Composable
private fun CodeZoom(code: String, skin: Skin, onDismiss: () -> Unit) {
    val art = rememberArt(code, skin, skin.fs(12.5f))
    val ink = skin.codePlain
    val pad = with(LocalDensity.current) { 26.dp.toPx() }

    Dialog(
        onDismissRequest = onDismiss,
        // 不关掉平台默认宽度的话，弹出来的只是中间那一小块，根本铺不满屏
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(skin.bg),
            contentAlignment = Alignment.Center,
        ) {
            val viewW = constraints.maxWidth.toFloat()
            val viewH = constraints.maxHeight.toFloat()
            val contentW = art.width
            val contentH = art.height
            var rotated by remember(code) { mutableStateOf(false) }
            // 横过来看：宽图转到竖屏的长边上，字能大一圈
            val boxW = if (rotated) contentH else contentW
            val boxH = if (rotated) contentW else contentH
            // 开屏先让整幅图都进来；最小只缩到三成，再小字就成了一条灰线，不如让人横着拖。
            val fit = minOf(1f, (viewW - pad) / boxW, (viewH - pad) / boxH)
                .coerceAtLeast(0.25f)
            var scale by remember(code, fit, rotated) { mutableStateOf(fit) }
            var offset by remember(code, rotated) { mutableStateOf(Offset.Zero) }

            fun clamp(raw: Offset, next: Float): Offset {
                val maxX = maxOf(0f, (boxW * next - viewW) / 2f)
                val maxY = maxOf(0f, (boxH * next - viewH) / 2f)
                return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
            }

            fun zoomTo(next: Float) {
                val target = next.coerceIn(fit * 0.9f, maxOf(fit * 8f, 3f))
                // 按钮以屏幕中心为锚点缩放
                offset = clamp(offset * (target / scale), target)
                scale = target
            }

            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(code, viewW, viewH, fit, rotated) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val next = (scale * zoom).coerceIn(fit * 0.9f, maxOf(fit * 8f, 3f))
                            val center = Offset(viewW / 2f, viewH / 2f)
                            // 双指中心底下的那行字要留在原地，不然一放大就跑出屏
                            val anchor = centroid - center
                            val moved = anchor - (anchor - offset) * (next / scale) + pan
                            scale = next
                            offset = clamp(moved, next)
                        }
                    }
            ) {
                if (rotated) {
                    val cx = size.width / 2f + offset.x
                    val cy = size.height / 2f + offset.y
                    withTransform({
                        translate(cx, cy)
                        rotate(90f, pivot = Offset.Zero)
                        scale(scale, scale, pivot = Offset.Zero)
                        translate(-contentW / 2f, -contentH / 2f)
                    }) {
                        drawArt(art, ink)
                    }
                } else {
                    val left = (size.width - contentW * scale) / 2f + offset.x
                    val top = (size.height - contentH * scale) / 2f + offset.y
                    translate(left, top) {
                        scale(scale, scale, pivot = Offset.Zero) {
                            drawArt(art, ink)
                        }
                    }
                }
            }
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
            ) {
                ZoomKey(icon = Icons.Rounded.ScreenRotation) { rotated = !rotated }
                Spacer(Modifier.width(8.dp))
                ZoomKey("−") { zoomTo(scale / 1.4f) }
                Spacer(Modifier.width(8.dp))
                ZoomKey("+") { zoomTo(scale * 1.4f) }
                Spacer(Modifier.width(8.dp))
                ZoomKey("×", onClick = onDismiss)
            }
        }
    }
}

@Composable
private fun ZoomKey(label: String = "", icon: ImageVector? = null, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Box(
        Modifier
            .size(skin.ui(34f))
            .background(skin.text.copy(alpha = 0.10f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = "横屏",
                tint = skin.text,
                modifier = Modifier.size(skin.ui(16f)),
            )
        } else {
            Text(label, fontSize = skin.fs(15f), color = skin.text)
        }
    }
}

/** 字符画里一个非空白字符：第几行、从第几格起、占几格。 */
internal data class ArtCell(val row: Int, val col: Int, val cells: Int, val text: String)

internal data class ArtGrid(val cols: Int, val rows: Int, val cells: List<ArtCell>)

/**
 * 把字符画拆成「第几行第几列」的格子。
 *
 * 电脑上的等宽字体里汉字正好顶两个字母宽，作者就按这个格数摆竖线和对齐；
 * 手机上汉字回退到系统字体，比两个字母略窄，整行交给 Text 排版时每过一个汉字就
 * 往前缩一点，越往右错得越多。这里不交给行排版：自己数格子，每格定宽、汉字占两格，
 * 每格里的字居中画，竖线就都落回作者写的那一列上。
 */
internal fun parseArt(code: String): ArtGrid {
    val cells = mutableListOf<ArtCell>()
    var maxCol = 0
    val lines = code.split('\n')
    lines.forEachIndexed { row, raw ->
        val line = raw.trimEnd('\r')
        var col = 0
        var i = 0
        while (i < line.length) {
            val cp = line.codePointAt(i)
            val n = Character.charCount(cp)
            val text = line.substring(i, i + n)
            i += n
            when {
                cp == '\t'.code -> col += 4 - col % 4
                // 变体选择符、零宽连字不占格
                cp == 0xFE0F || cp == 0xFE0E || cp == 0x200B || cp == 0x200D -> Unit
                else -> {
                    val cellsWide = if (isWide(cp)) 2 else 1
                    if (cp != ' '.code) cells += ArtCell(row, col, cellsWide, text)
                    col += cellsWide
                }
            }
        }
        if (col > maxCol) maxCol = col
    }
    return ArtGrid(maxCol, lines.size.coerceAtLeast(1), cells)
}

/** 东亚宽字符：汉字、假名、谚文、全角标点，在等宽格里都占两格。 */
private fun isWide(cp: Int): Boolean = when (cp) {
    in 0x1100..0x115F, in 0x2E80..0x303E, in 0x3041..0x33FF,
    in 0x3400..0x4DBF, in 0x4E00..0x9FFF, in 0xA000..0xA4CF,
    in 0xAC00..0xD7A3, in 0xF900..0xFAFF, in 0xFE30..0xFE4F,
    in 0xFF00..0xFF60, in 0xFFE0..0xFFE6, in 0x1F300..0x1FAFF,
    in 0x20000..0x3FFFD -> true
    else -> false
}

/** 量好的一套字符画：格宽、行高、每个字形的排版结果，画的时候只做加法。 */
private class ArtRender(
    val grid: ArtGrid,
    val cellW: Float,
    val lineH: Float,
    val layouts: Map<String, TextLayoutResult>,
) {
    val width: Float = grid.cols * cellW
    val height: Float = grid.rows * lineH
}

@Composable
private fun rememberArt(code: String, skin: Skin, size: TextUnit): ArtRender {
    val measurer = rememberTextMeasurer()
    val fontScale = LocalDensity.current.fontScale
    // 字号、字体、系统字体缩放任一变动，量出来的格宽行高都得重算。
    return remember(code, skin.mono, size, fontScale) {
        val style = TextStyle(fontFamily = skin.mono, fontSize = size)
        val grid = parseArt(code)
        val layouts = grid.cells.map { it.text }.distinct()
            .associateWith { measurer.measure(it, style, softWrap = false) }
        // 一格宽取十个字母的平均，免得单字宽度被取整放大误差。
        val cellW = (measurer.measure("MMMMMMMMMM", style, softWrap = false).size.width / 10f)
            .coerceAtLeast(1f)
        // 行高按「字母 + 制表线」这套量：竖线要上下接得上，行距不能比字形本身高。
        val lineH = maxOf(
            measurer.measure("M", style, softWrap = false).size.height,
            measurer.measure("│─┌┼└", style, softWrap = false).size.height,
        ).coerceAtLeast(1).toFloat()
        ArtRender(grid, cellW, lineH, layouts)
    }
}

/** 按格子逐个画字：宽字符在自己那两格里居中，窄字符在一格里居中。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawArt(art: ArtRender, ink: Color) {
    art.grid.cells.forEach { cell ->
        val layout = art.layouts[cell.text] ?: return@forEach
        val x = cell.col * art.cellW + (cell.cells * art.cellW - layout.size.width) / 2f
        val y = cell.row * art.lineH + (art.lineH - layout.size.height) / 2f
        drawText(layout, color = ink, topLeft = Offset(x, y))
    }
}

/**
 * 表格。
 *
 * 原来的写法每列写死 150dp，四列就是 600dp —— 手机上三分之一直接甩到屏幕外，
 * 而且各列不跟着内容分配宽度，短列空一大块、长列挤成竖排。现在按字数分宽度：
 * 能塞进屏幕就铺满，塞不下（列多、或有窄列被压得太窄）就整体横着拖。
 */
@Composable
private fun TableBlock(node: MdNode.Table, skin: Skin) {
    val columns = maxOf(node.head.size, node.rows.maxOfOrNull { it.size } ?: 0)
    if (columns == 0) return
    // 每列按最长的那个格子的字宽（中文算两个）估权重，夹在 2~24 之间：
    // 一列里有个超长句子不该把那列撑到半屏。
    val weights = remember(node) {
        (0 until columns).map { c ->
            val widest = (listOf(node.head) + node.rows).maxOfOrNull { row ->
                displayWidth(row.getOrNull(c).orEmpty())
            } ?: 0
            widest.coerceIn(2, 24).toFloat()
        }
    }
    val rows = remember(node) {
        node.rows.map { row -> (0 until columns).map { row.getOrNull(it).orEmpty() } }
    }
    val scroll = rememberScrollState()
    val head = remember(node) { (0 until columns).map { node.head.getOrNull(it).orEmpty() } }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val total = weights.sum().coerceAtLeast(1f)
        // 每列至少占一成四，否则一列三个字的表头会被挤成一字数行。
        val shares = weights.map { (it / total).coerceAtLeast(0.14f) }
        val shareSum = shares.sum()
        // 六列以上再横着拖：四列以内靠分配宽度就能读，拖动反而更容易看漏列。
        val needScroll = columns >= 6
        val widths = if (needScroll) {
            weights.map { (it * 13f).dp.coerceAtLeast(70.dp) }
        } else {
            shares.map { this.maxWidth * (it / shareSum) }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .let { if (needScroll) it.horizontalScroll(scroll) else it }
        ) {
            Row {
                head.forEachIndexed { index, cell ->
                    TableCell(cell, header = true, skin = skin, width = widths[index])
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(skin.accent.copy(alpha = 0.35f))
            )
            rows.forEach { row ->
                Row {
                    row.forEachIndexed { index, cell ->
                        TableCell(cell, header = false, skin = skin, width = widths[index])
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(skin.line.copy(alpha = 0.6f))
                )
            }
        }
    }
}

@Composable
private fun TableCell(text: String, header: Boolean, skin: Skin, width: Dp) {
    Text(
        text = inlineMarkdown(text, skin),
        fontSize = if (header) skin.fs(12f) else skin.fs(12.5f),
        lineHeight = skin.fs(19f),
        color = if (header) skin.accentDeep else skin.text,
        fontWeight = if (header) FontWeight.Medium else FontWeight.Normal,
        modifier = Modifier
            .width(width)
            .padding(horizontal = if (header) 8.dp else 8.dp, vertical = 7.dp),
    )
}

/** 估算一格有多宽：中文和全角符号算两个字符宽，其余算一个。 */
private fun displayWidth(text: String): Int {
    var width = 0
    text.forEach { c ->
        width += when {
            c.code > 0x2E80 -> 2
            else -> 1
        }
    }
    return width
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
    // 答案是教材原文，`\n` 是讲转义时写的字面量，不当换行处理。
    val parts = remember(node.answer) { splitAnswerParts(node.answer, repairNl = false) }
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
                            text = inlineMarkdown(part.source, skin, repairNl = false),
                            fontSize = skin.bodySize * 0.97f,
                            lineHeight = skin.bodyLine,
                            color = skin.text,
                        )
                    }

                    is AnswerPart.Code -> CodeBlock(part.lang, part.code, skin)
                }
            }
        }
    }
}
