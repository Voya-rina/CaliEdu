package com.voyarina.caliedu.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

/**
 * 六色高亮，配色照搬 md2pdf：关键字紫、字符串绿、数字棕、注释灰斜体、函数名蓝。
 *
 * 认得的语言才上色，其它一律纯文本——猜错高亮比不高亮更难看。
 * 现在覆盖：Python、C 系（C / C++）、Java、前端三件套（JS / TS、HTML / XML、CSS），
 * 外加 JSON。每一套都是一条带命名组的大正则，组名对到 [Tone]。
 */
object CodeHi {

    /** 一处着色要用哪支笔。名字对应 [Skin] 里的 code* 配色。 */
    private enum class Tone { PLAIN, KW, STR, NUM, CMT, FN, BI }

    /** 一套词法：正则 + 它真实拥有的命名组（取不存在的组会直接抛异常）。 */
    private class Lexer(val pattern: Regex, val tones: Map<String, Tone>)

    private val py = Regex(
        "(?<cmt>#[^\\n]*)" +
            "|(?<str>(?:[fFrRbB]{0,2})(?:'{3}[\\s\\S]*?'{3}|\"{3}[\\s\\S]*?\"{3}" +
            "|'(?:[^'\\\\\\n]|\\\\.)*'|\"(?:[^\"\\\\\\n]|\\\\.)*\"))" +
            "|(?<kw>\\b(?:def|return|if|elif|else|for|while|in|not|and|or|None|True|False" +
            "|import|from|with|as|lambda|class|pass|break|continue|try|except|raise|is|del" +
            "|yield|global|assert|finally|async|await)\\b)" +
            "|(?<bi>\\b(?:print|input|range|len|sum|map|list|dict|set|tuple|int|float|str" +
            "|sorted|enumerate|open|abs|max|min|isinstance|type|zip|reversed|repr|format" +
            "|round|super|self|np|pd|paddle)\\b)" +
            "|(?<fn>\\b[A-Za-z_]\\w*(?=\\())" +
            "|(?<num>\\b\\d+\\.?\\d*\\b)"
    )

    /** C 与 C++ 共用一套：C++ 那几个词在 C 里出现的概率太低，多认几个不会看错。 */
    private val cWords = listOf(
        "auto", "break", "case", "char", "const", "continue", "default", "do", "double",
        "else", "enum", "extern", "float", "for", "goto", "if", "inline", "int", "long",
        "register", "restrict", "return", "short", "signed", "sizeof", "static", "struct",
        "switch", "typedef", "union", "unsigned", "void", "volatile", "while",
        "bool", "true", "false", "NULL", "size_t",
        "class", "namespace", "template", "typename", "public", "private", "protected",
        "virtual", "using", "new", "delete", "nullptr", "this", "operator", "friend",
        "explicit", "override", "final", "try", "catch", "throw", "constexpr", "noexcept",
        "static_cast", "dynamic_cast", "const_cast", "reinterpret_cast",
    )

    private val c = Regex(
        "(?<cmt>//[^\\n]*|/\\*[\\s\\S]*?\\*/)" +
            // 预处理指令整行算一个记号：后面的 <stdio.h> 单独标色只会更乱。
            "|(?<pre>^[ \\t]*#[^\\n]*)" +
            "|(?<str>\"(?:[^\"\\\\\\n]|\\\\.)*\"|'(?:[^'\\\\\\n]|\\\\.)*')" +
            "|(?<kw>\\b(?:${cWords.joinToString("|")})\\b)" +
            "|(?<fn>\\b[A-Za-z_]\\w*(?=\\s*\\())" +
            "|(?<num>\\b(?:0[xX][0-9a-fA-F]+|\\d+\\.?\\d*(?:[eE][+-]?\\d+)?)[fFuUlL]*\\b)",
        RegexOption.MULTILINE,
    )

    /**
     * Java：和 C 系共用大半关键字，但多出注解、字符字面量、文本块和一批自己的词。
     * 文本块 `"""…"""` 排在普通字符串前面，否则会被当成一个空的 `""` 加一串散字。
     */
    private val javaWords = listOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class",
        "const", "continue", "default", "do", "double", "else", "enum", "extends", "final",
        "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int",
        "interface", "long", "native", "new", "package", "private", "protected", "public",
        "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this",
        "throw", "throws", "transient", "try", "var", "void", "volatile", "while",
        "record", "sealed", "non-sealed", "permits", "yield", "true", "false", "null",
    )

    private val java = Regex(
        "(?<cmt>//[^\\n]*|/\\*[\\s\\S]*?\\*/)" +
            "|(?<ann>(?<![\\w$])@[A-Za-z_][\\w.]*)" +
            "|(?<str>\"\"\"[\\s\\S]*?\"\"\"|\"(?:[^\"\\\\\\n]|\\\\.)*\"|'(?:[^'\\\\\\n]|\\\\.)*')" +
            "|(?<kw>\\b(?:${javaWords.joinToString("|")})\\b)" +
            "|(?<fn>\\b[A-Za-z_$][\\w$]*(?=\\s*\\())" +
            "|(?<num>\\b(?:0[xX][0-9a-fA-F_]+|0[bB][01_]+|\\d[\\d_]*(?:\\.\\d[\\d_]*)?(?:[eE][+-]?\\d+)?)[fFdDlL]?\\b)"
    )

    /**
     * JS / TS。
     *
     * 模板字符串按整段算一个字符串，`${}` 里嵌套的表达式不再细分——真细分的代价是
     * 一条谁也看不懂的正则，而讲义里出现 `${a + b}` 时整段绿色也已经够读了。
     */
    private val js = Regex(
        "(?<cmt>//[^\\n]*|/\\*[\\s\\S]*?\\*/)" +
            "|(?<str>`(?:[^`\\\\]|\\\\.)*`|\"(?:[^\"\\\\\\n]|\\\\.)*\"|'(?:[^'\\\\\\n]|\\\\.)*')" +
            "|(?<kw>\\b(?:const|let|var|function|return|if|else|for|while|do|switch|case|break" +
            "|continue|new|class|extends|super|this|import|export|from|default|async|await" +
            "|try|catch|finally|throw|typeof|instanceof|in|of|delete|void|yield|static|get|set" +
            "|null|undefined|true|false|interface|type|implements|public|private|protected" +
            "|readonly|enum|declare|as|satisfies)\\b)" +
            "|(?<bi>\\b(?:console|document|window|Math|JSON|Object|Array|String|Number|Boolean" +
            "|Promise|Map|Set|Date|RegExp|Error|fetch|require|module|exports|process" +
            "|localStorage|sessionStorage|setTimeout|setInterval|requestAnimationFrame)\\b)" +
            "|(?<fn>\\b[A-Za-z_$][\\w$]*(?=\\s*\\())" +
            "|(?<num>\\b(?:0[xX][0-9a-fA-F]+|\\d+\\.?\\d*(?:[eE][+-]?\\d+)?)\\b)"
    )

    /**
     * HTML / XML / SVG / Vue 模板。
     *
     * 注释和属性值排在标签名前面：`<a href="x">` 里先认出引号里的东西，
     * 剩下的 `<a`、`href` 才各自成组，否则 `>` 会被并进属性值。
     */
    private val html = Regex(
        "(?<cmt><!--[\\s\\S]*?-->)" +
            "|(?<decl><![^>]*>|<\\?[\\s\\S]*?\\?>)" +
            "|(?<str>\"[^\"]*\"|'[^']*')" +
            "|(?<tag></?[A-Za-z][\\w:.-]*|/?>)" +
            "|(?<attr>\\b[A-Za-z_:@#][\\w:.@#-]*(?=\\s*=))" +
            "|(?<ent>&[a-zA-Z#][\\w]*;)"
    )

    /**
     * CSS / SCSS / Less。
     *
     * 属性名靠「后面跟冒号」认，所以 `color:` 上色而 `color` 这句中文里的词不上色；
     * `#fff` 在数字组里，避免和 `id` 选择器的 `#` 混淆（那本来也不该算颜色）。
     */
    private val css = Regex(
        "(?<cmt>/\\*[\\s\\S]*?\\*/|//[^\\n]*)" +
            "|(?<str>\"(?:[^\"\\\\\\n]|\\\\.)*\"|'(?:[^'\\\\\\n]|\\\\.)*')" +
            "|(?<at>@[a-zA-Z-]+)" +
            "|(?<prop>[-a-zA-Z]+(?=\\s*:))" +
            "|(?<num>#[0-9a-fA-F]{3,8}\\b|\\b\\d*\\.?\\d+(?:px|em|rem|%|vh|vw|vmin|vmax|s|ms|deg|fr|pt|ch)?)" +
            "|(?<kw>!important|\\b(?:important|inherit|initial|unset|none|auto|flex|grid|block" +
            "|inline|inline-block|absolute|relative|fixed|sticky|bold|normal|center)\\b)" +
            "|(?<fn>[-a-zA-Z]+(?=\\())"
    )

    private val json = Regex(
        "(?<key>\"(?:[^\"\\\\]|\\\\.)*\"(?=\\s*:))" +
            "|(?<str>\"(?:[^\"\\\\]|\\\\.)*\")" +
            "|(?<kw>\\b(?:true|false|null)\\b)" +
            "|(?<num>-?\\b\\d+\\.?\\d*(?:[eE][+-]?\\d+)?)"
    )

    private val pyLexer = Lexer(
        py,
        mapOf(
            "cmt" to Tone.CMT, "str" to Tone.STR, "kw" to Tone.KW,
            "bi" to Tone.BI, "fn" to Tone.FN, "num" to Tone.NUM,
        ),
    )

    private val cLexer = Lexer(
        c,
        mapOf(
            "cmt" to Tone.CMT, "pre" to Tone.KW, "str" to Tone.STR,
            "kw" to Tone.KW, "fn" to Tone.FN, "num" to Tone.NUM,
        ),
    )

    private val javaLexer = Lexer(
        java,
        mapOf(
            "cmt" to Tone.CMT, "ann" to Tone.KW, "str" to Tone.STR,
            "kw" to Tone.KW, "fn" to Tone.FN, "num" to Tone.NUM,
        ),
    )

    private val jsLexer = Lexer(
        js,
        mapOf(
            "cmt" to Tone.CMT, "str" to Tone.STR, "kw" to Tone.KW,
            "bi" to Tone.BI, "fn" to Tone.FN, "num" to Tone.NUM,
        ),
    )

    /** 标签名用函数色（蓝），属性名用关键字色（紫）：一眼能分出「盒子」和「盒子的参数」。 */
    private val htmlLexer = Lexer(
        html,
        mapOf(
            "cmt" to Tone.CMT, "decl" to Tone.CMT, "str" to Tone.STR,
            "tag" to Tone.FN, "attr" to Tone.KW, "ent" to Tone.NUM,
        ),
    )

    private val cssLexer = Lexer(
        css,
        mapOf(
            "cmt" to Tone.CMT, "str" to Tone.STR, "at" to Tone.KW,
            "prop" to Tone.FN, "num" to Tone.NUM, "kw" to Tone.KW, "fn" to Tone.FN,
        ),
    )

    private val jsonLexer = Lexer(
        json,
        mapOf("key" to Tone.FN, "str" to Tone.STR, "kw" to Tone.KW, "num" to Tone.NUM),
    )

    private fun lexerOf(lang: String): Lexer? = when (lang.trim().lowercase()) {
        "python", "py", "python3" -> pyLexer
        "c", "h", "cpp", "c++", "cc", "cxx", "hpp", "hxx" -> cLexer
        "java" -> javaLexer
        "js", "javascript", "jsx", "mjs", "cjs", "node" -> jsLexer
        "ts", "typescript", "tsx" -> jsLexer
        "html", "htm", "xhtml", "xml", "svg", "vue", "astro" -> htmlLexer
        "css", "scss", "sass", "less", "stylus" -> cssLexer
        "json", "jsonc", "json5" -> jsonLexer
        // 语言声明漏了的（只写了 ```）不算——那多半是字符画或纯输出，上色只会更乱
        else -> null
    }

    fun highlight(code: String, lang: String, skin: Skin): AnnotatedString {
        val plain = SpanStyle(color = skin.codePlain)
        val lexer = lexerOf(lang) ?: return buildAnnotatedString {
            pushStyle(plain)
            append(code)
            pop()
        }

        val styles = mapOf(
            Tone.PLAIN to plain,
            Tone.KW to SpanStyle(color = skin.codeKw, fontWeight = FontWeight.Bold),
            Tone.STR to SpanStyle(color = skin.codeStr),
            Tone.NUM to SpanStyle(color = skin.codeNum),
            Tone.CMT to SpanStyle(color = skin.codeCmt, fontStyle = FontStyle.Italic),
            Tone.FN to SpanStyle(color = skin.codeFn),
            Tone.BI to SpanStyle(color = skin.codePlain),
        )

        return buildAnnotatedString {
            var cursor = 0
            for (m in lexer.pattern.findAll(code)) {
                if (m.range.first > cursor) {
                    pushStyle(plain)
                    append(code.substring(cursor, m.range.first))
                    pop()
                }
                val hit = lexer.tones.entries.firstOrNull { m.groups[it.key] != null }
                pushStyle(hit?.let { styles.getValue(it.value) } ?: plain)
                append(m.value)
                pop()
                cursor = m.range.last + 1
            }
            if (cursor < code.length) {
                pushStyle(plain)
                append(code.substring(cursor))
                pop()
            }
        }
    }

    fun outputTone(tag: String, skin: Skin): Color = when (tag) {
        "measured" -> skin.codeStr
        "inferred" -> skin.codeNum
        else -> skin.codeCmt
    }
}
