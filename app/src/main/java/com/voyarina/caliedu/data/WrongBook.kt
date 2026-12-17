package com.voyarina.caliedu.data

import androidx.compose.runtime.Immutable
import com.voyarina.caliedu.core.QuizQuestion
import kotlinx.serialization.Serializable

/** 错题本里的一条：题目快照 + 从哪来、错过几次。 */
@Serializable
@Immutable
data class WrongEntry(
    val question: QuizQuestion,
    val from: String = "",
    /** 题目原始 CSV 的 uri，用来把错题归到具体题库 / 分组。 */
    val origin: String = "",
    val wrongCount: Int = 1,
    val addedAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val key: String get() = keyOf(question)

    companion object {
        fun keyOf(q: QuizQuestion): String = "${q.type.name}:${q.id}:${q.stem.hashCode()}"
    }
}

/**
 * 跨题库累计的错题本。
 *
 * 答错记进来、再答对自动划掉；同一道题换了一轮又错，只加次数不重复记。
 */
@Serializable
@Immutable
data class WrongBook(
    val entries: List<WrongEntry> = emptyList(),
) {
    val total: Int get() = entries.size
    val ordered: List<WrongEntry> get() = entries.sortedByDescending { it.updatedAt }
    val sources: Int get() = entries.map { it.from }.filter { it.isNotBlank() }.distinct().size

    fun add(question: QuizQuestion, from: String, origin: String, now: Long): WrongBook {
        val key = WrongEntry.keyOf(question)
        val old = entries.firstOrNull { it.key == key }
        val entry = if (old == null) {
            WrongEntry(question = question, from = from, origin = origin, wrongCount = 1, addedAt = now, updatedAt = now)
        } else {
            old.copy(
                question = question,
                from = old.from.ifBlank { from },
                origin = old.origin.ifBlank { origin },
                wrongCount = old.wrongCount + 1,
                updatedAt = now,
            )
        }
        return copy(entries = listOf(entry) + entries.filterNot { it.key == key })
    }

    fun remove(question: QuizQuestion): WrongBook = removeKey(WrongEntry.keyOf(question))

    fun removeKey(key: String): WrongBook = copy(entries = entries.filterNot { it.key == key })

    fun clear(): WrongBook = WrongBook()
}
