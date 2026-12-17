package com.voyarina.caliedu

import com.voyarina.caliedu.core.QuestionCsv
import com.voyarina.caliedu.data.WrongBook
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class WrongBookTest {
    private val q = QuestionCsv.parse(
        "编号,题干,A,B,答案,解析\n1,太阳从哪边升起,东,西,A,常识\n",
        "单选.csv",
    ).questions.single()

    @Test
    fun addDedupesAndCountsAndRemoveClears() {
        var book = WrongBook()
        book = book.add(q, "地理", "content://geo.csv", 10L)
        book = book.add(q, "地理二轮", "content://geo2.csv", 20L)
        assertEquals(1, book.total)
        assertEquals(2, book.entries.single().wrongCount)
        assertEquals("地理", book.entries.single().from)
        assertEquals("content://geo.csv", book.entries.single().origin)
        assertEquals(20L, book.entries.single().updatedAt)

        val round = Json { ignoreUnknownKeys = true }.decodeFromString<WrongBook>(Json.encodeToString(book))
        assertEquals(1, round.total)
        assertEquals("太阳从哪边升起", round.entries.single().question.stem)
        assertEquals("A", round.entries.single().question.options.first().key)

        book = book.remove(q)
        assertEquals(0, book.total)
    }
}
