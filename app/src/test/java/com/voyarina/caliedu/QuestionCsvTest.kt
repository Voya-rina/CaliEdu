package com.voyarina.caliedu

import com.voyarina.caliedu.core.QuestionCsv
import com.voyarina.caliedu.core.QuizType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionCsvTest {

    @Test
    fun parsesFourTypesWithBomAndQuotedNewlines() {
        val single = QuestionCsv.parse(
            "\uFEFF编号,题干,A,B,C,D,答案,解析,来源,备注\n" +
                "S0001,内存速度最快的是（）,机械硬盘,固态硬盘,U盘,光盘,B,闪存更快。,题库,\n",
            "单选.csv",
        )
        assertEquals(1, single.questions.size)
        val q1 = single.questions[0]
        assertEquals(QuizType.SINGLE, q1.type)
        assertEquals("B", q1.answer)
        assertEquals("固态硬盘", q1.options[1].text)
        assertTrue(q1.check("b"))
        assertFalse(q1.check("A"))

        val multi = QuestionCsv.parse(
            "编号,题干,A,B,C,D,答案,解析,来源,备注\n" +
                "M0001,低三层包括（）,物理层,数据链路层,网络层,应用层,CBA,低三层,题库,\n",
            "多选.csv",
        ).questions.single()
        assertEquals(QuizType.MULTIPLE, multi.type)
        assertEquals("ABC", multi.answer)
        assertTrue(multi.check("ABC"))
        assertTrue(multi.check("cbA"))
        assertFalse(multi.check("AB"))

        val judge = QuestionCsv.parse(
            "编号,题干,答案,解析,来源,备注\n" +
                "J0001,电脑要装系统才能用,√,对,题库,\n" +
                "J0002,AI会取代所有工作,×,错,题库,\n",
            "判断.csv",
        )
        assertEquals(2, judge.questions.size)
        assertEquals(QuizType.JUDGE, judge.questions[0].type)
        assertTrue(judge.questions[0].check("对"))
        assertTrue(judge.questions[1].check("错"))
        assertFalse(judge.questions[1].check("√"))

        // 答案是多行、带引号、夹逗号的填空
        val fill = QuestionCsv.parse(
            "编号,题干,空数,答案,解析,附件,来源\n" +
                "F0001,求平均值与方程系数：____,2,\"(1) 72.70\n(2) 76.20\",均值算法,1-2.xlsx,题库\n",
            "填空.csv",
        )
        assertEquals(1, fill.questions.size)
        val f = fill.questions.single()
        assertEquals(QuizType.FILL, f.type)
        assertEquals(listOf("72.70", "76.20"), f.answerBlanks)
        assertEquals("1-2.xlsx", f.attachments)
        assertTrue(f.check("72.7\n76.20"))
        assertFalse(f.check("72.7\n76.21"))
    }

    @Test
    fun csvSplitKeepsCommasAndQuotesInsideQuotedFields() {
        val rows = QuestionCsv.splitRows("a,\"b,c\",\"say \"\"hi\"\"\"\r\n1,2,3\r\n")
        assertEquals(listOf(listOf("a", "b,c", "say \"hi\""), listOf("1", "2", "3")), rows)
    }

    @Test
    fun essayAndExtraOptionColumnsAreRecognised() {
        val essay = QuestionCsv.parse(
            "编号,题干,答案,解析,章节,来源,备注\n" +
                "Q0001,如何理解共同富裕？,共同富裕是全体人民共同富裕，是人民群众物质生活和精神生活都富裕。,要点,导论,题库,\n",
            "简答.csv",
        ).questions.single()
        assertEquals(QuizType.ESSAY, essay.type)

        val choice = QuestionCsv.parse(
            "编号,题干,A,B,C,D,E,F,答案,解析,章节,来源,备注\n" +
                "M0001,下列属于低三层的有（）,物理层,数据链路层,网络层,应用层,会话层,表示层,ABE,解析,第一章,题库,\n",
            "多选.csv",
        ).questions.single()
        assertEquals(6, choice.options.size)
        assertTrue(choice.check("ABE"))
        assertFalse(choice.check("ABC"))
    }

    @Test
    fun badHeaderReportsError() {
        val r = QuestionCsv.parse("foo,bar\n1,2\n")
        assertTrue(r.error != null)
        assertTrue(r.questions.isEmpty())
    }
}
