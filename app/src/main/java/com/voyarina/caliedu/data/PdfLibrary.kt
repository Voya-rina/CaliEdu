package com.voyarina.caliedu.data
import androidx.compose.runtime.Immutable

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.serialization.Serializable

/**
 * 抽 PDF 文字层暂时不可用，先把整条入口藏起来：
 * 扫描跳过 PDF、收文件拒收、列表不显示，已经收过的 PDF 也不再列出来。
 * 引擎修好后把这里改成 true 就全恢复。
 */
const val PDF_ENABLED = false

/** 拒收时说清认哪些类型。PDF 关掉时别把人往 PDF 上引。 */
val SUPPORTED_HINT: String get() = if (PDF_ENABLED) "只认 PDF、md、txt、tex" else "只认 md、txt、tex"

/** 资料夹里的一个文件。uri 是 SAF 的 document uri，带持久授权。 */
@Serializable
data class PdfItem(
    val name: String = "",
    val uri: String = "",
    val size: Long = 0L,
    val modified: Long = 0L,
    /** 在所选文件夹内的相对路径；单独挑进来的文件留空。 */
    val relPath: String = "",
) {
    /** PDF 只能打开看（Android 上没有可靠的文字层抽取）；纯文本这类能直接拿来出题。 */
    val isText: Boolean get() = TEXT_SUFFIXES.any { name.endsWith(it, ignoreCase = true) }

    val isPdf: Boolean get() = name.endsWith(".pdf", ignoreCase = true)

    /** 有分节结构的 md：能当讲义读，也能当素材出题。 */
    val isMarkdown: Boolean get() = name.endsWith(".md", ignoreCase = true) || name.endsWith(".markdown", ignoreCase = true)

    val supported: Boolean get() = isText || (isPdf && PDF_ENABLED)

    companion object {
        val TEXT_SUFFIXES = listOf(".md", ".markdown", ".txt", ".tex", ".text")
    }
}

/** 一个被选进来的资料文件夹（或内置的本机资料夹）的扫描结果。 */
@Serializable
@Immutable
data class LibraryFolder(
    val treeUri: String = "",
    val folderName: String = "",
    val folderPath: String = "",
    val scannedAt: Long = 0L,
    val items: List<PdfItem> = emptyList(),
) {
    val vault: Boolean get() = treeUri.startsWith("vault:")

    /** 文件夹栏显示：优先完整路径；旧记录没有路径时退回文件夹名，也带上末尾分隔符。 */
    val label: String
        get() = folderPath.ifBlank { folderName.ifBlank { "已选文件夹" }.trimEnd('\\', '/') + "\\" }
}

/**
 * 用户收进资料夹的文件。
 *
 * [folders] 是选进来的文件夹扫描结果（可以有多个），[extraItems] 是单独挑进来的几个文件。
 * 两者分开存：重新扫描文件夹时不能把单独挑的那些冲掉。
 *
 * [treeUri] / [folderName] / [folderPath] / [items] 是单文件夹时代的旧字段，
 * 只用来读老存档；新数据一律写进 [folders]。
 */
@Serializable
@Immutable
data class PdfLibrary(
    val treeUri: String = "",
    val folderName: String = "",
    /** 从 SAF documentId 解析出的可读文件夹路径（含末尾分隔符）；拿不到时留空。 */
    val folderPath: String = "",
    val scannedAt: Long = 0L,
    val items: List<PdfItem> = emptyList(),
    val extraItems: List<PdfItem> = emptyList(),
    /** 用户手动移出列表的那几个。重扫文件夹时会照着这份名单把它们继续藏起来。 */
    val hidden: List<String> = emptyList(),
    val folders: List<LibraryFolder> = emptyList(),
    /** 用户自定义标签：key 是条目稳定标识（文件 uri，或没有文件的讲义用记录 id）。 */
    val tags: Map<String, List<String>> = emptyMap(),
    /** 已经邀请过分类的条目 key；每份讲义只在第一次打开时提醒一次。 */
    val tagPrompted: List<String> = emptyList(),
) {
    /** 统一视图：新数据看 [folders]，老存档退回单文件夹字段。 */
    val allFolders: List<LibraryFolder>
        get() = if (folders.isNotEmpty()) folders
        else if (treeUri.isNotBlank() || folderName.isNotBlank() || items.isNotEmpty())
            listOf(LibraryFolder(treeUri, folderName, folderPath, scannedAt, items))
        else emptyList()

    val picked: Boolean get() = allFolders.isNotEmpty()

    /** 文件夹栏显示：单个时显示路径；多个时只说个数，各目录在列表里分别展开。 */
    val folderLabel: String
        get() = when {
            allFolders.isEmpty() -> "已选文件夹\\"
            allFolders.size == 1 -> allFolders[0].label
            else -> "${allFolders.size} 个文件夹"
        }

    /** 列表里真正要显示的：各文件夹扫描结果在前，单独挑的在后，同一个文件只留一条。 */
    val allItems: List<PdfItem>
        get() = (allFolders.flatMap { it.items } + extraItems).distinctBy { it.uri }

    /** 界面上看得见的那些。PDF 关掉之后，之前收过的也不会再冒出来。 */
    val visibleItems: List<PdfItem>
        get() = allItems.filter { it.supported && it.uri !in hidden }

    val totalSize: Long get() = visibleItems.sumOf { it.size }

    val usableCount: Int get() = visibleItems.count { it.isText }

    val pdfCount: Int get() = visibleItems.count { it.isPdf }

    val hasAny: Boolean get() = visibleItems.isNotEmpty()

    /** 用户自己选的 SAF 文件夹（不含内置本机资料夹）。 */
    val userFolders: List<LibraryFolder> get() = allFolders.filterNot { it.vault }

    /**
     * 把文件夹列表整个换掉。旧字段同步清空，避免下次序列化还把老的单文件夹数据带出去。
     */
    fun withFolders(list: List<LibraryFolder>): PdfLibrary = copy(
        folders = list.distinctBy { it.treeUri },
        treeUri = "",
        folderName = "",
        folderPath = "",
        scannedAt = 0L,
        items = emptyList(),
    )

    /** 收一个单独挑的文件。已经在文件夹扫描里出现的，不再重复记一份。 */
    fun plus(item: PdfItem): PdfLibrary {
        if (allItems.any { it.uri == item.uri }) return this.copy(hidden = hidden - item.uri)
        return copy(extraItems = extraItems + item, hidden = hidden - item.uri)
    }

    /**
     * 移出列表。只解除引用，不动磁盘上的源文件。
     *
     * 文件夹里扫出来的那些不能靠删 extraItems 消失，所以统一记进 [hidden]，
     * 重扫时也照着它继续藏。
     */
    fun minus(item: PdfItem): PdfLibrary = copy(
        extraItems = extraItems.filterNot { it.uri == item.uri },
        hidden = (hidden + item.uri).distinct(),
    )
}

/** 阅读标签统一存进 PdfLibrary.tags 的 key；与 LibraryScreen 的 Entry.tagKey 保持一致。 */
fun readingTagKey(record: LessonRecord?, items: List<PdfItem> = emptyList(), fallbackId: String = ""): String {
    if (record == null) return fallbackId
    val uri = record.uri.ifBlank {
        items.firstOrNull {
            it.isMarkdown && it.name.substringBeforeLast('.').equals(record.headline, ignoreCase = true)
        }?.uri.orEmpty()
    }
    return uri.ifBlank { record.id.ifBlank { fallbackId } }
}

/**
 * 用 SAF 递归扫一个文件夹。不引 DocumentFile，直接查 DocumentsContract，
 * 少一个依赖、也少一次 IPC 往返。
 */
object PdfScanner {

    private fun join(prefix: String, name: String): String = if (prefix.isEmpty()) name else "$prefix/$name"

    /**
     * SAF 只肯给末级文件名，但 documentId 里藏着路径：
     * externalstorage provider 用 `home:Download/markdown` 或 `raw:/storage/emulated/0/Download/markdown`。
     * 解析出来给文件夹栏显示完整位置；别的 provider 拿不到就返回空，界面退回文件夹名。
     */
    fun folderPathFromDocumentId(documentId: String?): String {
        val id = documentId ?: return ""
        val parts: List<String>
        val prefix: String
        when {
            id.startsWith("home:") -> {
                parts = id.substringAfter(':').split('/').filter { it.isNotBlank() }
                prefix = "内部存储"
            }
            id.startsWith("raw:") -> {
                val raw = id.substringAfter(':').trimStart('/').trimEnd('/')
                if (raw.startsWith("storage/emulated/0/")) {
                    parts = raw.removePrefix("storage/emulated/0/").split('/').filter { it.isNotBlank() }
                    prefix = "内部存储"
                } else {
                    parts = raw.split('/').filter { it.isNotBlank() }
                    prefix = ""
                }
            }
            else -> return ""
        }
        if (parts.isEmpty()) return ""
        return (if (prefix.isEmpty()) "\\" else "$prefix\\") + parts.joinToString("\\") + "\\"
    }

    private const val MAX_DEPTH = 6
    private const val MAX_FILES = 1000

    private val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )

    fun scan(context: Context, tree: Uri): PdfLibrary =
        PdfLibrary().withFolders(listOf(scanFolder(context, tree)))

    fun scanFolder(context: Context, tree: Uri): LibraryFolder {
        val resolver = context.contentResolver
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()
            ?: return LibraryFolder(treeUri = tree.toString(), folderName = "已选文件夹")

        val folderName = runCatching {
            resolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, rootId), arrayOf(
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            ), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull().orEmpty()

        val items = mutableListOf<PdfItem>()
        walk(resolver, tree, rootId, 0, "", items)

        return LibraryFolder(
            treeUri = tree.toString(),
            folderName = folderName.ifBlank { "已选文件夹" },
            folderPath = folderPathFromDocumentId(rootId),
            scannedAt = System.currentTimeMillis(),
            items = items.sortedBy { it.name.lowercase() },
        )
    }

    private fun walk(
        resolver: android.content.ContentResolver,
        tree: Uri,
        documentId: String,
        depth: Int,
        prefix: String,
        out: MutableList<PdfItem>,
    ) {
        if (depth > MAX_DEPTH || out.size >= MAX_FILES) return
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)

        runCatching {
            resolver.query(children, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext() && out.size < MAX_FILES) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2).orEmpty()
                    val size = cursor.getLong(3)
                    val modified = cursor.getLong(4)

                    when {
                        // 有些提供方把目录的 mime 报成 application/octet-stream，退一步看有没有扩展名
                        mime == DocumentsContract.Document.MIME_TYPE_DIR ->
                            walk(resolver, tree, id, depth + 1, join(prefix, name), out)

                        (PDF_ENABLED && (mime == "application/pdf" || name.endsWith(".pdf", ignoreCase = true))) ||
                            PdfItem.TEXT_SUFFIXES.any { name.endsWith(it, ignoreCase = true) } ->
                            out += PdfItem(
                                name = name,
                                uri = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(),
                                size = size,
                                modified = modified,
                                relPath = join(prefix, name),
                            )
                    }
                }
            }
        }
    }
}
