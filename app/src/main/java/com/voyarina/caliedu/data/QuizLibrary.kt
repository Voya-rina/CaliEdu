package com.voyarina.caliedu.data

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import com.voyarina.caliedu.core.QuestionCsv
import com.voyarina.caliedu.core.QuizCsvResult
import com.voyarina.caliedu.core.QuizType
import kotlinx.serialization.Serializable
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** 题库里的一个 CSV 文件。扫一轮时就把题数、题型分布算好，列表不用等打开才摸底。 */
@Serializable
@Immutable
data class QuizFile(
    val name: String = "",
    val uri: String = "",
    val relPath: String = "",
    val size: Long = 0L,
    val modified: Long = 0L,
    val total: Int = 0,
    val single: Int = 0,
    val multiple: Int = 0,
    val judge: Int = 0,
    val fill: Int = 0,
    val essay: Int = 0,
    val skipped: Int = 0,
    val error: String = "",
) {
    val title: String get() = name.substringBeforeLast('.').ifBlank { name }

    /** 所在子目录（不含文件名）；直接在根目录下时为空。 */
    val groupKey: String get() = relPath.substringBeforeLast('/', "")

    val breakdown: String
        get() = buildList {
            if (single > 0) add("单选 $single")
            if (multiple > 0) add("多选 $multiple")
            if (judge > 0) add("判断 $judge")
            if (fill > 0) add("填空 $fill")
            if (essay > 0) add("简答 $essay")
        }.joinToString(" · ")
}

/** 一个被扫描的题库目录（可以是本机专用目录，也可以是用户用 SAF 选进来的文件夹）。 */
@Serializable
@Immutable
data class QuizFolder(
    val treeUri: String = "",
    val folderName: String = "",
    val folderPath: String = "",
    val scannedAt: Long = 0L,
    val files: List<QuizFile> = emptyList(),
) {
    val vault: Boolean get() = treeUri.startsWith(VAULT_PREFIX)

    val label: String
        get() = folderPath.ifBlank { folderName.ifBlank { "题库文件夹" }.trimEnd('\\', '/') + "\\" }

    val total: Int get() = files.sumOf { it.total }

    val validFiles: List<QuizFile> get() = files.filter { it.error.isBlank() && it.total > 0 }

    companion object {
        const val VAULT_PREFIX = "vault:"
        const val VAULT_QUIZ_URI = "vault:quiz"
    }
}

@Serializable
@Immutable
data class QuizLibrary(
    val folders: List<QuizFolder> = emptyList(),
    /** 用户自定义标签：key 是 CSV 的 uri。 */
    val tags: Map<String, List<String>> = emptyMap(),
    /** 文件夹顺序（含本机题库的 treeUri）；本机题库目录不落盘，靠这个保住它被拖到的位置。 */
    val folderOrder: List<String> = emptyList(),
    /** 用户手动移出题库列表的 CSV，重扫也继续藏着。 */
    val hidden: List<String> = emptyList(),
) {
    val useable: List<QuizFolder> get() = folders.filter { it.vault || it.treeUri.isNotBlank() }
    val allFiles: List<QuizFile> get() = folders.flatMap { it.files }
    val totalQuestions: Int get() = folders.sumOf { it.total }
}

object TextDecode {
    private val GB18030: Charset = Charset.forName("GB18030")

    /**
     * 严格按 UTF-8 解码，只有字节序列本身不合法时才退回 GB18030
     * （Windows 上导出的 CSV 常见）。
     *
     * 不能看解出来有没有 \uFFFD：讲义正文里本来就可能写着「�」这种示例字符，
     * 看到它就整篇改用 GB18030，会把一份好好的 UTF-8 全解成乱码。
     */
    fun decode(bytes: ByteArray): String {
        val utf8 = decodeStrict(bytes, Charsets.UTF_8)
        if (utf8 != null) return utf8.removePrefix("\uFEFF")
        val gb = decodeStrict(bytes, GB18030)
        if (gb != null) return gb.removePrefix("\uFEFF")
        return String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }

    /** 解不动（有非法或无法映射的字节）就返回 null，不拿替换符兜底。 */
    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? = runCatching {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    }.getOrNull()
}

/** 递归扫描题库目录：只收 `.csv`，子目录多深都跟下去（有上限）。 */
object QuizScanner {

    private const val MAX_DEPTH = 6
    private const val MAX_FILES = 400

    private val projection = arrayOf(
        android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
        android.provider.DocumentsContract.Document.COLUMN_SIZE,
        android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )

    fun readBytes(ctx: Context, uri: Uri): ByteArray? = runCatching {
        val stream = if (uri.scheme == "file") {
            File(uri.path ?: return@runCatching null).inputStream()
        } else {
            ctx.contentResolver.openInputStream(uri) ?: return@runCatching null
        }
        stream.use { it.readBytes() }
    }.getOrNull()

    fun readText(ctx: Context, uri: Uri): String? = readBytes(ctx, uri)?.let { TextDecode.decode(it) }

    private fun describe(
        name: String,
        uri: String,
        relPath: String,
        size: Long,
        modified: Long,
        parsed: QuizCsvResult,
    ): QuizFile = QuizFile(
        name = name,
        uri = uri,
        relPath = relPath,
        size = size,
        modified = modified,
        total = parsed.questions.size,
        single = parsed.questions.count { it.type == QuizType.SINGLE },
        multiple = parsed.questions.count { it.type == QuizType.MULTIPLE },
        judge = parsed.questions.count { it.type == QuizType.JUDGE },
        fill = parsed.questions.count { it.type == QuizType.FILL },
        essay = parsed.questions.count { it.type == QuizType.ESSAY },
        skipped = parsed.skipped,
        error = parsed.error.orEmpty(),
    )

    fun scanSAFFile(
        ctx: Context,
        uri: Uri,
        name: String,
        relPath: String,
        size: Long,
        modified: Long,
    ): QuizFile {
        val text = readText(ctx, uri)
        val parsed = if (text.isNullOrBlank()) {
            QuizCsvResult(emptyList(), error = "读不出内容")
        } else {
            QuestionCsv.parse(text, name)
        }
        return describe(name, uri.toString(), relPath, size, modified, parsed)
    }

    fun scanLocalFile(ctx: Context, file: File, relPath: String): QuizFile {
        val text = runCatching { TextDecode.decode(file.readBytes()) }.getOrNull()
        val parsed = if (text.isNullOrBlank()) {
            QuizCsvResult(emptyList(), error = "读不出内容")
        } else {
            QuestionCsv.parse(text, file.name)
        }
        return describe(file.name, Uri.fromFile(file).toString(), relPath, file.length(), file.lastModified(), parsed)
    }

    fun scanFolder(ctx: Context, tree: Uri): QuizFolder {
        val resolver = ctx.contentResolver
        val rootId = runCatching { android.provider.DocumentsContract.getTreeDocumentId(tree) }.getOrNull()
            ?: return QuizFolder(treeUri = tree.toString())
        val folderName = runCatching {
            resolver.query(
                android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, rootId),
                arrayOf(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull().orEmpty()
        val out = mutableListOf<QuizFile>()
        walkSaf(ctx, resolver, tree, rootId, 0, "", out)
        return QuizFolder(
            treeUri = tree.toString(),
            folderName = folderName.ifBlank { "题库文件夹" },
            folderPath = PdfScanner.folderPathFromDocumentId(rootId),
            scannedAt = System.currentTimeMillis(),
            files = out.sortedWith(compareBy({ it.relPath.lowercase() })),
        )
    }

    private fun walkSaf(
        ctx: Context,
        resolver: android.content.ContentResolver,
        tree: Uri,
        documentId: String,
        depth: Int,
        prefix: String,
        out: MutableList<QuizFile>,
    ) {
        if (depth > MAX_DEPTH || out.size >= MAX_FILES) return
        val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        runCatching {
            resolver.query(children, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext() && out.size < MAX_FILES) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2).orEmpty()
                    val size = cursor.getLong(3)
                    val modified = cursor.getLong(4)
                    val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                    when {
                        mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR ->
                            walkSaf(ctx, resolver, tree, id, depth + 1, rel, out)

                        name.endsWith(".csv", ignoreCase = true) -> {
                            val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id)
                            out += scanSAFFile(ctx, uri, name, rel, size, modified)
                        }
                    }
                }
            }
        }
    }

    fun scanLocalDir(ctx: Context, root: File, treeUri: String, folderName: String, folderPath: String): QuizFolder {
        val out = mutableListOf<QuizFile>()
        walkLocal(ctx, root, root, 0, out)
        return QuizFolder(
            treeUri = treeUri,
            folderName = folderName,
            folderPath = folderPath,
            scannedAt = System.currentTimeMillis(),
            files = out.sortedBy { it.relPath.lowercase() },
        )
    }

    private fun walkLocal(ctx: Context, root: File, dir: File, depth: Int, out: MutableList<QuizFile>) {
        if (depth > MAX_DEPTH || out.size >= MAX_FILES) return
        val children = dir.listFiles()?.sortedBy { it.name.lowercase() } ?: return
        for (child in children) {
            if (out.size >= MAX_FILES) return
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                walkLocal(ctx, root, child, depth + 1, out)
            } else if (child.name.endsWith(".csv", ignoreCase = true)) {
                val rel = child.relativeTo(root).invariantSeparatorsPath
                out += scanLocalFile(ctx, child, rel)
            }
        }
    }
}

/**
 * CaliEdu 自己的资料夹：应用外部文件目录下的 `CaliEdu/`，不需要存储权限，
 * 用数据线连电脑就能直接往里放文件。
 *
 * ```
 * Android/data/com.voyarina.caliedu/files/CaliEdu/
 *   阅读/   md、txt、tex
 *   答题/   csv 题库（可以再按科目建子文件夹）
 * ```
 */
object Vault {
    const val VAULT_READING_URI = "vault:reading"
    const val READING_DIR = "阅读"
    const val QUIZ_DIR = "答题"
    private const val GUIDE = "使用说明.txt"

    fun root(ctx: Context): File {
        val base = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        return File(base, "CaliEdu")
    }

    fun readingDir(ctx: Context): File = File(root(ctx), READING_DIR)

    fun quizDir(ctx: Context): File = File(root(ctx), QUIZ_DIR)

    /** 建好目录并放一份说明；已经存在就只补缺的。 */
    fun ensure(ctx: Context): File {
        val root = root(ctx)
        readingDir(ctx).mkdirs()
        quizDir(ctx).mkdirs()
        val guide = File(root, GUIDE)
        if (!guide.exists()) {
            runCatching { guide.writeText(GUIDE_TEXT, Charsets.UTF_8) }
        }
        return root
    }

    /** 路径显示成手机文件管理器里习惯的样子。 */
    fun prettyPath(file: File): String {
        val abs = file.absolutePath.replace('\\', '/')
        val marker = "/storage/emulated/0/"
        return if (abs.startsWith(marker)) "内部存储\\" + abs.removePrefix(marker).replace('/', '\\')
        else abs.replace('/', '\\')
    }

    /** 扫「阅读」目录，永远作为一个内置资料夹存在（空也保留，用来放引导）。 */
    fun scanReading(ctx: Context): LibraryFolder {
        ensure(ctx)
        val dir = readingDir(ctx)
        val items = mutableListOf<PdfItem>()
        walkReading(dir, dir, 0, items)
        return LibraryFolder(
            treeUri = VAULT_READING_URI,
            folderName = "本机资料夹 · $READING_DIR",
            folderPath = prettyPath(dir) + "\\",
            scannedAt = System.currentTimeMillis(),
            items = items.sortedBy { it.relPath.lowercase() },
        )
    }

    private fun walkReading(root: File, dir: File, depth: Int, out: MutableList<PdfItem>) {
        if (depth > 6 || out.size >= 1000) return
        val children = dir.listFiles()?.sortedBy { it.name.lowercase() } ?: return
        for (child in children) {
            if (out.size >= 1000) return
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                walkReading(root, child, depth + 1, out)
            } else if (PdfItem.TEXT_SUFFIXES.any { child.name.endsWith(it, ignoreCase = true) }) {
                out += PdfItem(
                    name = child.name,
                    uri = Uri.fromFile(child).toString(),
                    size = child.length(),
                    modified = child.lastModified(),
                    relPath = child.relativeTo(root).invariantSeparatorsPath,
                )
            }
        }
    }

    /** 扫「答题」目录（含子目录）里的全部 CSV。 */
    fun scanQuiz(ctx: Context): QuizFolder {
        ensure(ctx)
        val dir = quizDir(ctx)
        return QuizScanner.scanLocalDir(
            ctx = ctx,
            root = dir,
            treeUri = QuizFolder.VAULT_QUIZ_URI,
            folderName = "本机题库 · $QUIZ_DIR",
            folderPath = prettyPath(dir) + "\\",
        )
    }

    /** 资料目录里一个真实存在的文件，文件管理页用。 */
    data class VaultFileInfo(
        val path: String = "",
        val relPath: String = "",
        val size: Long = 0L,
        val modified: Long = 0L,
    )

    /** 列出 CaliEdu 自己目录里的全部阅读资料与题库文件（含子目录）。 */
    fun listFiles(ctx: Context): List<VaultFileInfo> {
        val out = mutableListOf<VaultFileInfo>()
        fun walk(dir: File, prefix: String, depth: Int) {
            if (depth > 5 || out.size >= 500) return
            dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))?.forEach { f ->
                if (f.name.startsWith(".")) return@forEach
                if (f.isDirectory) {
                    walk(f, "$prefix${f.name}/", depth + 1)
                } else if (PdfItem.TEXT_SUFFIXES.any { f.name.endsWith(it, ignoreCase = true) } ||
                    f.name.endsWith(".csv", ignoreCase = true)
                ) {
                    out += VaultFileInfo(f.absolutePath, prefix + f.name, f.length(), f.lastModified())
                }
            }
        }
        walk(readingDir(ctx), "$READING_DIR/", 0)
        walk(quizDir(ctx), "$QUIZ_DIR/", 0)
        return out
    }

    private val GUIDE_TEXT = """
        CaliEdu 资料夹
        ==============

        这个目录专门给 CaliEdu 读文件，App 里的「资料」页会自动扫描这里。

        阅读/
          放 .md / .txt / .tex 文件，在「资料 › 阅读」里阅读、做成讲义或出题。

        答题/
          放 .csv 题库文件，在「资料 › 答题」里刷题。
          可以按科目建子文件夹，例如：
            答题/人工智能通识/单选.csv
            答题/人工智能通识/多选.csv
            答题/人工智能通识/判断.csv
            答题/人工智能通识/填空.csv

        CSV 表头（第一行）：
          单选 / 多选：编号,题干,A,B,C,D,答案,解析,来源,备注
          判断：       编号,题干,答案,解析,来源,备注
          填空：       编号,题干,空数,答案,解析,附件,来源

        答案写法：
          单选填 B；多选填 ABC；判断填 √ 或 ×；
          填空按空分行写：「(1) 答案一」「(2) 答案二」。

        在文件管理器里直接放文件不方便时，可以用数据线连电脑，
        打开 手机内部存储/Android/data/com.voyarina.caliedu/files/CaliEdu/ 操作。
    """.trimIndent()
}
