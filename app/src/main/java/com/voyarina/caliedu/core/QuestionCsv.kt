package com.voyarina.caliedu.core

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.max

/** 题库里一道题的题型。 */
@Serializable
enum class QuizType(val label: String) {
    SINGLE("单选"),
    MULTIPLE("多选"),
    JUDGE("判断"),
    FILL("填空"),
    ESSAY("简答"),
}

@Serializable
data class QuizOption(val key: String, val text: String)

/**
 * 从 CSV 题库里读出来的一道题。
 *
 * [answer] 统一成便于判定的写法：单选是 `B`，多选是按字母排好的 `ABC`，
 * 判断是 `√` / `×`，填空保留原文（多空时形如 `(1) 72.70\n(2) 76.20`）。
 */
@Serializable
data class QuizQuestion(
    val id: String,
    val type: QuizType,
    val stem: String,
    val options: List<QuizOption> = emptyList(),
    val answer: String = "",
    val analysis: String = "",
    val source: String = "",
    val note: String = "",
    val blanks: Int = 0,
    val attachments: String = "",
) {
    /** 填空的逐空答案；拆不出来时是 null（按整段比对）。 */
    val answerBlanks: List<String>? get() = QuestionCsv.blankAnswers(this)

    /** 选择题的正确选项字母，按顺序排好。 */
    val correctKeys: List<String>
        get() = when (type) {
            QuizType.MULTIPLE -> answer.uppercase().filter { it in 'A'..'H' }.toSet().sorted().joinToString("").map { it.toString() }
            QuizType.SINGLE -> listOf(answer.uppercase()).filter { it.isNotBlank() }
            else -> emptyList()
        }

    /** 判一道题。选择题 / 判断传选项字母或 `√` `×`；填空传各空用换行拼起来的答案。 */
    fun check(response: String): Boolean = when (type) {
        QuizType.SINGLE -> response.trim().uppercase() == answer.uppercase()
        QuizType.MULTIPLE ->
            response.uppercase().filter { it in 'A'..'H' }.map { it.toString() }.toSet() == correctKeys.toSet() && correctKeys.isNotEmpty()
        QuizType.JUDGE -> QuestionCsv.normalizeJudge(response) == answer
        QuizType.ESSAY -> false
        QuizType.FILL -> {
            val expected = answerBlanks
            val got = response.split('\n').map { it.trim() }
            if (expected != null && got.size == expected.size) {
                expected.zip(got).all { (want, have) -> QuestionCsv.sameFill(want, have) }
            } else {
                QuestionCsv.sameFill(answer, response.trim())
            }
        }
    }
}

/** 一份 CSV 的解析结果。[error] 非空表示连表头都没认出来。 */
data class QuizCsvResult(
    val questions: List<QuizQuestion>,
    val skipped: Int = 0,
    val error: String? = null,
)

/**
 * 题库 CSV 解析。兼容 BOM、CRLF、带引号的多行字段（填空题的答案就是多行的）。
 *
 * 认的表头与「总输出题库_csv」一致：
 *  - 单选 / 多选：编号,题干,A,B,C,D,答案,解析,来源,备注
 *  - 判断：编号,题干,答案,解析,来源,备注
 *  - 填空：编号,题干,空数,答案,解析,附件,来源
 */
object QuestionCsv {

    private val OPTION_HEADERS = ('A'..'H').map { it.toString() }.toSet()

    fun parse(text: String, fileName: String = ""): QuizCsvResult {
        val rows = splitRows(text)
        if (rows.isEmpty()) return QuizCsvResult(emptyList(), error = "文件是空的")

        val headerRowIndex = rows.indexOfFirst { row -> row.any { it.isNotBlank() } }
        if (headerRowIndex < 0) return QuizCsvResult(emptyList(), error = "文件是空的")
        val header = rows[headerRowIndex].map { it.trim().removePrefix("\uFEFF") }
        val stemIdx = header.indexOfFirst { it == "题干" || it == "题目" || it == "问题" }
        val answerIdx = header.indexOfFirst { it == "答案" || it == "正确答案" || it == "参考答案" }
        if (stemIdx < 0 || answerIdx < 0) {
            return QuizCsvResult(emptyList(), error = "表头里没找到「题干」和「答案」")
        }

        fun col(vararg names: String): Int = header.indexOfFirst { h -> names.any { h == it } }

        val idIdx = col("编号", "题号", "ID", "id")
        val analysisIdx = col("解析", "分析", " explanation")
        val sourceIdx = col("来源")
        val noteIdx = col("备注")
        val blanksIdx = col("空数", "空格数")
        val attachIdx = col("附件")
        val optionCols = header.mapIndexedNotNull { index, name ->
            val key = name.trim().uppercase()
            if (key in OPTION_HEADERS) key to index else null
        }.sortedBy { it.first }
        val hasOptions = optionCols.size >= 2
        val judgeByName = fileName.contains("判断")
        val multiByName = fileName.contains("多选")
        val essayByName = listOf("简答", "论述", "问答", "主观").any { fileName.contains(it) }

        val questions = mutableListOf<QuizQuestion>()
        var skipped = 0
        for (index in headerRowIndex + 1 until rows.size) {
            val row = rows[index]
            fun cell(at: Int): String = if (at in row.indices) row[at].trim() else ""
            val stem = cell(stemIdx)
            val rawAnswer = cell(answerIdx)
            if (stem.isBlank() && rawAnswer.isBlank()) continue
            if (stem.isBlank() || rawAnswer.isBlank()) {
                skipped++
                continue
            }

            val type: QuizType
            val answer: String
            if (hasOptions) {
                val letters = rawAnswer.uppercase().filter { ch -> optionCols.any { it.first[0] == ch } }
                type = if (letters.length > 1 || (letters.isEmpty() && multiByName)) QuizType.MULTIPLE else QuizType.SINGLE
                answer = when (type) {
                    QuizType.MULTIPLE -> letters.toList().distinct().sorted().joinToString("")
                    else -> letters.take(1).ifEmpty { rawAnswer.uppercase().take(1) }
                }
            } else {
                val judged = normalizeJudge(rawAnswer)
                val hasBlankHeader = blanksIdx >= 0
                if (judged != null || judgeByName) {
                    type = QuizType.JUDGE
                    answer = judged ?: rawAnswer.trim()
                } else if (essayByName || (!hasBlankHeader && rawAnswer.trim().length > 80 && !stem.contains("____"))) {
                    type = QuizType.ESSAY
                    answer = rawAnswer.trim()
                } else {
                    type = QuizType.FILL
                    answer = rawAnswer.trim()
                }
            }

            val options = if (hasOptions) optionCols.mapNotNull { (key, at) ->
                val body = cell(at)
                if (body.isBlank()) null else QuizOption(key, body)
            } else emptyList()
            if (hasOptions && options.size < 2) {
                skipped++
                continue
            }

            val id = cell(idIdx).ifBlank { "${fileName.substringBeforeLast('.').ifBlank { "Q" }}-${index - headerRowIndex}" }
            questions += QuizQuestion(
                id = id,
                type = type,
                stem = stem,
                options = options,
                answer = answer,
                analysis = cell(analysisIdx),
                source = cell(sourceIdx),
                note = cell(noteIdx),
                blanks = cell(blanksIdx).toIntOrNull() ?: 0,
                attachments = cell(attachIdx),
            )
        }
        if (questions.isEmpty()) {
            return QuizCsvResult(emptyList(), skipped, error = if (skipped > 0) "有 $skipped 行缺题干或答案" else "没有读到题目")
        }
        return QuizCsvResult(questions, skipped)
    }

    /** 判断题答案统一成 `√` / `×`；认不出来返回 null。 */
    fun normalizeJudge(raw: String): String? {
        val s = raw.trim().trimEnd('.', '。', ' ').uppercase()
        return when (s) {
            "√", "✓", "✔", "对", "正确", "是", "T", "TRUE", "Y", "YES", "1" -> "√"
            "×", "✗", "✘", "X", "错", "错误", "否", "F", "FALSE", "N", "NO", "0" -> "×"
            else -> null
        }
    }

    /**
     * 把填空答案拆成逐空列表。答案形如：
     * ```
     * (1) 72.70
     * (2) 76.20
     * ```
     * 单空或没有编号时按整段算一空；多空但拆不出来返回 null。
     */
    fun blankAnswers(q: QuizQuestion): List<String>? {
        val n = q.blanks.coerceAtLeast(0)
        val matches = Regex("""\(\s*(\d+)\s*\)""").findAll(q.answer).toList()
        if (matches.isEmpty()) {
            return if (n <= 1) listOf(q.answer.trim()) else null
        }
        val map = mutableMapOf<Int, String>()
        matches.forEachIndexed { i, m ->
            val start = m.range.last + 1
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else q.answer.length
            map[m.groupValues[1].toInt()] = q.answer.substring(start, end).trim()
        }
        val count = maxOf(n, map.keys.maxOrNull() ?: 0)
        if (count <= 0) return null
        return (1..count).map { map[it] ?: "" }
    }

    /** 填空比对：数字按数值比（72.70 与 72.7 算同一个），其余忽略空白和大小写。 */
    fun sameFill(expected: String, got: String): Boolean {
        val a = expected.trim()
        val b = got.trim()
        if (a == b) return true
        val na = a.toDoubleOrNull()
        val nb = b.toDoubleOrNull()
        if (na != null && nb != null) return abs(na - nb) <= 1e-6 * max(1.0, abs(na))
        fun norm(s: String) = s.filterNot { it.isWhitespace() }.replace('，', ',').lowercase()
        return norm(a) == norm(b)
    }

    /** 标准 CSV 切分：引号内可含逗号、换行，`""` 表示一个引号。空行丢掉。 */
    fun splitRows(text: String): List<List<String>> {
        val src = text.removePrefix("\uFEFF")
        val out = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endField() {
            row.add(field.toString())
            field.setLength(0)
        }
        fun endRow() {
            endField()
            if (row.any { it.isNotBlank() }) out.add(row)
            row = mutableListOf()
        }
        while (i < src.length) {
            val c = src[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < src.length && src[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> if (field.isEmpty()) inQuotes = true else field.append(c)
                    ',' -> endField()
                    '\r' -> {
                        if (i + 1 < src.length && src[i + 1] == '\n') i++
                        endRow()
                    }
                    '\n' -> endRow()
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return out
    }
}
