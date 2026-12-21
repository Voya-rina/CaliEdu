package com.voyarina.caliedu

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import com.voyarina.caliedu.ui.CodeHi
import com.voyarina.caliedu.ui.UiStyle
import com.voyarina.caliedu.ui.skinOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 代码高亮。
 *
 * 两条底线：字符一个不能丢（丢了代码就编译不过，学生照着抄也抄不对），
 * 认得的语言要真的上色，不认得的宁可不上色。
 */
class CodeHiTest {

    private val skin = skinOf(UiStyle.PRINT, dark = false)

    private fun colorAt(text: AnnotatedString, index: Int): Color? =
        text.spanStyles.lastOrNull { index >= it.start && index < it.end }?.item?.color

    private fun colourOf(code: String, lang: String, needle: String): Color? {
        val out = CodeHi.highlight(code, lang, skin)
        val at = out.text.indexOf(needle)
        assertTrue("原文里没有「$needle」", at >= 0)
        return colorAt(out, at)
    }

    @Test
    fun cKeepsEveryCharacter() {
        val code = """
            #include <stdio.h>

            int main(void) {
                // 求和
                int s = 0;
                for (int i = 1; i <= n; i++) s += i;
                printf("%d\n", s);
                return 0;
            }
        """.trimIndent()
        assertEquals(code, CodeHi.highlight(code, "c", skin).text)
    }

    @Test
    fun cKeywordCommentStringAndNumber() {
        val code = "int x = 1; // 初值\nchar *s = \"hi\";\n"
        assertEquals(skin.codeKw, colourOf(code, "c", "int"))
        assertEquals(skin.codeCmt, colourOf(code, "c", "// 初值"))
        assertEquals(skin.codeStr, colourOf(code, "c", "\"hi\""))
        assertEquals(skin.codeNum, colourOf(code, "c", "1"))
    }

    @Test
    fun preprocessorLineIsOneToken() {
        val code = "#include <stdio.h>\nint main(void) { return 0; }\n"
        assertEquals(skin.codeKw, colourOf(code, "c", "#include"))
    }

    @Test
    fun blockCommentSpansLines() {
        val code = "/* 第一行\n   第二行 */\nint a = 2;\n"
        val out = CodeHi.highlight(code, "c", skin)
        assertEquals(skin.codeCmt, colorAt(out, out.text.indexOf("第一行")))
        assertEquals("跨行注释的后半段也要算注释", skin.codeCmt, colorAt(out, out.text.indexOf("第二行")))
        assertEquals(skin.codeKw, colorAt(out, out.text.indexOf("int")))
    }

    @Test
    fun functionCallIsMarked() {
        val code = "printf(\"%d\", n);\n"
        assertEquals(skin.codeFn, colourOf(code, "c", "printf"))
    }

    @Test
    fun cppAndHeaderTagsUseTheSameGrammar() {
        listOf("cpp", "c++", "cc", "h", "hpp").forEach { tag ->
            assertEquals(tag, skin.codeKw, colourOf("int main() { return 0; }", tag, "int"))
        }
    }

    @Test
    fun pythonStillHighlights() {
        val code = "def add(a, b):\n    return a + b  # 相加\n"
        assertEquals(skin.codeKw, colourOf(code, "python", "def"))
        assertEquals(skin.codeCmt, colourOf(code, "python", "# 相加"))
        assertEquals(code, CodeHi.highlight(code, "py", skin).text)
    }

    @Test
    fun jsHighlightsKeywordsStringsAndCalls() {
        // \u0024 是美元号：模板字符串里的 ${…} 在 Kotlin 源码里会被当插值
        val code = "const a = 1; // 注释\nconsole.log(`x\u0024{a}`);\n"
        assertEquals(code, CodeHi.highlight(code, "js", skin).text)
        assertEquals(skin.codeKw, colourOf(code, "js", "const"))
        assertEquals(skin.codeCmt, colourOf(code, "js", "// 注释"))
        assertEquals(skin.codeStr, colourOf(code, "js", "`x\u0024{a}`"))
        assertEquals(skin.codeFn, colourOf(code, "js", "log"))
        assertEquals(skin.codeNum, colourOf(code, "js", "1"))
        // ts 走同一套词法
        assertEquals(skin.codeKw, colourOf("const x: number = 2", "ts", "const"))
    }

    @Test
    fun htmlHighlightsTagsAttributesAndValues() {
        val code = "<div class=\"box\">hi</div>\n"
        assertEquals(code, CodeHi.highlight(code, "html", skin).text)
        assertEquals(skin.codeFn, colourOf(code, "html", "div"))
        assertEquals(skin.codeKw, colourOf(code, "html", "class"))
        assertEquals(skin.codeStr, colourOf(code, "html", "\"box\""))
        // 注释整段算一个记号，里面的中文也是注释色
        val withComment = "<!-- 隐藏 -->\n<p>x</p>\n"
        val out = CodeHi.highlight(withComment, "html", skin)
        assertEquals(skin.codeCmt, colorAt(out, out.text.indexOf("隐藏")))
    }

    @Test
    fun cssHighlightsPropertiesColoursAndUnits() {
        val code = ".a { color: #fff; margin: 8px; }\n"
        assertEquals(code, CodeHi.highlight(code, "css", skin).text)
        assertEquals(skin.codeFn, colourOf(code, "css", "color"))
        assertEquals(skin.codeNum, colourOf(code, "css", "#fff"))
        assertEquals(skin.codeNum, colourOf(code, "css", "8px"))
    }

    @Test
    fun javaHighlightsKeywordsAnnotationsAndCalls() {
        val code = "@Override\npublic static void main(String[] args) {\n    // 入口\n    System.out.println(\"hi\");\n    int n = 0x1F;\n}\n"
        assertEquals(code, CodeHi.highlight(code, "java", skin).text)
        assertEquals(skin.codeKw, colourOf(code, "java", "@Override"))
        assertEquals(skin.codeKw, colourOf(code, "java", "public"))
        assertEquals(skin.codeCmt, colourOf(code, "java", "// 入口"))
        assertEquals(skin.codeStr, colourOf(code, "java", "\"hi\""))
        assertEquals(skin.codeFn, colourOf(code, "java", "println"))
        assertEquals(skin.codeNum, colourOf(code, "java", "0x1F"))
    }

    @Test
    fun javaTextBlockIsOneString() {
        val code = "String sql = \"\"\"\nselect 1\n\"\"\";\nboolean ok = true;\n"
        val out = CodeHi.highlight(code, "java", skin)
        assertEquals(code, out.text)
        assertEquals(skin.codeStr, colorAt(out, out.text.indexOf("select")))
        assertEquals(skin.codeKw, colorAt(out, out.text.indexOf("boolean")))
    }

    @Test
    fun unknownLanguageStaysPlain() {
        val code = "SELECT * FROM t WHERE id = 1;"
        val out = CodeHi.highlight(code, "sql", skin)
        assertEquals(code, out.text)
        assertEquals("整段只有一个样式，等于没高亮", 1, out.spanStyles.size)
        assertEquals(skin.codePlain, out.spanStyles.single().item.color)
    }
}
