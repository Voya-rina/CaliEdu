package com.voyarina.caliedu

import com.voyarina.caliedu.data.TextDecode
import org.junit.Assert.assertEquals
import org.junit.Test

class TextDecodeTest {

    @Test
    fun keepsLiteralReplacementCharsInValidUtf8() {
        val text = "# 编码讲义\n\n出现 `锟斤拷`、`���` 说明字节坏过一次。\n"
        val bytes = text.toByteArray(Charsets.UTF_8)
        assertEquals(text, TextDecode.decode(bytes))
    }

    @Test
    fun fallsBackToGb18030WhenBytesAreNotUtf8() {
        val text = "编号,题干,A,B,答案\n1,内存速度最快的是,机械硬盘,固态硬盘,B\n"
        val bytes = text.toByteArray(java.nio.charset.Charset.forName("GB18030"))
        assertEquals(text, TextDecode.decode(bytes))
    }

    @Test
    fun stripsUtf8Bom() {
        val bytes = "\uFEFF# 标题".toByteArray(Charsets.UTF_8)
        assertEquals("# 标题", TextDecode.decode(bytes))
    }
}
