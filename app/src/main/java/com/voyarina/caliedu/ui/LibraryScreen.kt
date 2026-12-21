package com.voyarina.caliedu.ui

import android.content.Intent
import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.voyarina.caliedu.QuizGroup
import com.voyarina.caliedu.QuizMode
import com.voyarina.caliedu.QuizSession
import com.voyarina.caliedu.core.Category
import com.voyarina.caliedu.data.LessonRecord
import com.voyarina.caliedu.data.LibraryFolder
import com.voyarina.caliedu.data.PdfItem
import com.voyarina.caliedu.data.PdfLibrary
import com.voyarina.caliedu.data.QuizFile
import com.voyarina.caliedu.data.QuizFolder
import com.voyarina.caliedu.data.QuizLibrary
import com.voyarina.caliedu.data.Vault
import com.voyarina.caliedu.data.WrongBook
import com.voyarina.caliedu.data.WrongEntry
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 一份资料。同一个文件既能当「文件」列出来，也能当「讲义」列出来——
 * 分成两块就会同一个东西出现两次，还各自带着不同的时间。
 * 这里合成一条：文件是本体，读到哪儿是它身上的进度。
 */
private data class Entry(val item: PdfItem?, val doc: LessonRecord?) {
    /** 列表上显示文件名；文件夹位置放在所属文件夹那一栏，不重复挂在每条文件上。 */
    val title: String
        get() = item?.name?.takeIf { it.isNotBlank() }
            ?: doc?.headline?.takeIf { it.isNotBlank() }
            ?: "未命名"

    /** 能不能出题：md 有问答，txt/tex 也能整篇拿去出题。 */
    val canQuiz: Boolean get() = item?.isText == true

    /** 能不能「读」：md 才有分节，txt 读成一节没意义。 */
    val canRead: Boolean get() = item?.isMarkdown == true

    val key: String get() = doc?.id ?: item?.uri.orEmpty()
}

private data class FolderSection(val folder: LibraryFolder, val entries: List<Entry>, val total: Int)

private data class LibrarySections(val sections: List<FolderSection>, val pinned: List<Entry>, val loose: List<Entry>)

/** 标签存在 PdfLibrary.tags / QuizLibrary.tags 里：文件用 uri，没文件的讲义用记录 id。 */
private fun Entry.tagKey(): String = item?.uri?.takeIf { it.isNotBlank() } ?: doc?.id.orEmpty()

private fun Entry.userTags(tags: Map<String, List<String>>): List<String> = tags[tagKey()].orEmpty()

private data class TagEditTarget(val title: String, val key: String, val initial: List<String>, val quiz: Boolean)

private data class RenameTarget(val uri: String, val currentName: String)

data class BlockedFileDelete(val name: String, val location: String, val reason: String)

@Stable
class LibraryHeaderState {
    var guideOpen by mutableStateOf(false)
    /** 文件管理页删完文件后 +1，让它重新读一遍目录。 */
    var vaultTick by mutableIntStateOf(0)
    var pendingDelete by mutableStateOf<ManagedFileTarget?>(null)
    var blockedDelete by mutableStateOf<BlockedFileDelete?>(null)
}

/** 固定在顶部的「资料」栏：左右滑内容时它不动，只按当前分支换右侧图标。 */
@Composable
fun LibraryHeader(
    state: LibraryHeaderState,
    library: PdfLibrary,
    quizLibrary: QuizLibrary,
    libraryTab: Int,
    busy: Boolean,
    quizBusy: Boolean,
    onImport: (Uri) -> Unit,
    onAddFiles: (List<Uri>) -> Unit,
    onQuizAddFolder: (Uri) -> Unit,
    onRescan: () -> Unit,
    onQuizRescan: () -> Unit,
    onDeleteVaultFile: (String) -> Unit,
    onDeleteImportedFile: (String, (String) -> Unit) -> Unit,
    onRestoreHiddenFile: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    val skin = LocalSkin.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onImport(uri)
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) onAddFiles(uris)
    }
    val quizFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onQuizAddFolder(uri)
    }
    val quizRootPath = remember { runCatching { Vault.root(context).absolutePath }.getOrDefault("") }
    RootBar(if (libraryTab == 0) "阅读" else "答题") {
        if (libraryTab == 0) {
            TopIconAction(Icons.Rounded.FileOpen, "选择文件", enabled = !busy) {
                filePicker.launch(arrayOf("*/*"))
            }
            TopIconAction(Icons.Rounded.CreateNewFolder, "添加文件夹", enabled = !busy) {
                folderPicker.launch(null)
            }
            if (busy) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(skin.ui(16f)),
                        strokeWidth = 1.6.dp,
                        color = skin.accent,
                    )
                }
            } else {
                TopIconAction(Icons.Rounded.Refresh, "重新扫描", enabled = true, onClick = onRescan)
            }
        } else {
            TopIconAction(Icons.Rounded.CreateNewFolder, "选择题库文件夹", enabled = !quizBusy) {
                quizFolderPicker.launch(null)
            }
            if (quizBusy) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(skin.ui(16f)),
                        strokeWidth = 1.6.dp,
                        color = skin.accent,
                    )
                }
            } else {
                TopIconAction(Icons.Rounded.Refresh, "重新扫描", enabled = true, onClick = onQuizRescan)
            }
        }
        TopIconAction(Icons.Rounded.FolderOpen, "文件放哪里", enabled = true) { state.guideOpen = true }
    }

    if (state.guideOpen) {
        val appContext = context.applicationContext
        val roots by produceState(
            initialValue = emptyList<ManagedFolder>(),
            state.vaultTick,
            state.guideOpen,
            library,
            quizLibrary,
        ) {
            value = withContext(Dispatchers.IO) {
                runCatching { buildManagedFileTree(appContext, library, quizLibrary) }.getOrDefault(emptyList())
            }
        }
        VaultFileManagerSheet(
            roots = roots,
            rootPath = quizRootPath,
            onCopy = {
                clipboard.setText(AnnotatedString(quizRootPath))
                onToast("路径已复制")
            },
            onRescan = {
                state.guideOpen = false
                onRescan()
                onQuizRescan()
            },
            onDelete = { target -> state.pendingDelete = target },
            onImport = { target ->
                val uri = when (target) {
                    is ManagedFileTarget.Imported -> target.uri
                    is ManagedFileTarget.Vault -> runCatching { Uri.fromFile(File(target.path)).toString() }.getOrDefault("")
                }
                if (uri.isNotBlank()) onRestoreHiddenFile(uri)
                state.vaultTick++
            },
            onDismiss = { state.guideOpen = false },
        )
    }

    state.pendingDelete?.let { target ->
        val imported = target is ManagedFileTarget.Imported
        ConfirmDialog(
            title = "删除文件",
            message = if (imported) {
                "会从导入的文件夹里删掉《${target.name}》，删完找不回来。如果系统不允许，需要去文件管理器手动处理。"
            } else {
                "会从手机存储里彻底删掉《${target.name}》，删完找不回来。"
            },
            confirmText = "删除",
            onConfirm = {
                state.pendingDelete = null
                when (target) {
                    is ManagedFileTarget.Vault -> {
                        onDeleteVaultFile(target.path)
                        state.vaultTick++
                    }
                    is ManagedFileTarget.Imported -> {
                        onDeleteImportedFile(target.uri) { reason ->
                            state.blockedDelete = BlockedFileDelete(target.name, target.location, reason)
                        }
                        state.vaultTick++
                    }
                }
            },
            onDismiss = { state.pendingDelete = null },
        )
    }

    state.blockedDelete?.let { blocked ->
        AlertDialog(
            onDismissRequest = { state.blockedDelete = null },
            containerColor = skin.surface,
            titleContentColor = skin.text,
            textContentColor = skin.sub,
            shape = RoundedCornerShape(skin.radiusCard),
            title = {
                Text("去文件管理器里删除", fontSize = skin.fs(15.5f), fontWeight = FontWeight.Medium, color = skin.text)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${blocked.reason} 请打开系统「文件管理」，按下面的位置找到《${blocked.name}》手动删除：",
                        fontSize = skin.fs(12.5f),
                        lineHeight = skin.fs(19f),
                        color = skin.sub,
                    )
                    Text(
                        blocked.location,
                        fontSize = skin.fs(11f),
                        lineHeight = skin.fs(17f),
                        color = skin.sub,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        "删好后回到这里点「重新扫描」即可。",
                        fontSize = skin.fs(11.5f),
                        lineHeight = skin.fs(18f),
                        color = skin.sub,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { state.blockedDelete = null }) {
                    Text("知道了", fontSize = skin.fs(12.5f), fontWeight = FontWeight.Medium, color = skin.accent)
                }
            },
        )
    }
}

@Composable
fun LibraryScreen(
    library: PdfLibrary,
    docs: List<LessonRecord>,
    busy: Boolean,
    libraryTab: Int,
    readingListState: LazyListState,
    quizListState: LazyListState,
    header: LibraryHeaderState,
    sectionsOpen: Map<String, Boolean>,
    libraryTags: Map<String, List<String>>,
    quizTags: Map<String, List<String>>,
    readingTagFilter: String,
    quizTagFilter: String,
    onReadingTagFilter: (String) -> Unit,
    onQuizTagFilter: (String) -> Unit,
    onEntryTags: (String, List<String>) -> Unit,
    onQuizFileTags: (String, List<String>) -> Unit,
    onQuizClearRecords: (String) -> Unit,
    onRenameFile: (String, String) -> Unit,
    onReorderReadingFolder: (String, Int) -> Unit,
    onReorderQuizFolder: (String, Int) -> Unit,
    onToggleSection: (String, Boolean) -> Unit,
    onRemoveFolder: (String) -> Unit,
    onUse: (PdfItem, Int, Int) -> Unit,
    onDoc: (PdfItem) -> Unit,
    onQuiz: (PdfItem, QuizMode) -> Unit,
    onOpenDoc: (LessonRecord) -> Unit,
    onDeleteDoc: (LessonRecord) -> Unit,
    onRemove: (PdfItem) -> Unit,
    onToast: (String) -> Unit,
    quizLibrary: QuizLibrary,
    quizBusy: Boolean,
    quizSessions: List<QuizSession>,
    wrongBook: WrongBook,
    onQuizRemoveFolder: (String) -> Unit,
    onQuizStartFile: (QuizFile) -> Unit,
    onQuizStartGroup: (List<QuizFile>, String) -> Unit,
    onStartWrongFor: (List<String>, String) -> Unit,
) {
    val skin = LocalSkin.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var sheetFor by remember { mutableStateOf<Entry?>(null) }
    var quizFor by remember { mutableStateOf<PdfItem?>(null) }
    var removeAsk by remember { mutableStateOf<PdfItem?>(null) }
    var deleteAsk by remember { mutableStateOf<LessonRecord?>(null) }
    var folderRemoveAsk by remember { mutableStateOf<LibraryFolder?>(null) }
    var quizFolderRemoveAsk by remember { mutableStateOf<QuizFolder?>(null) }
    var tagEditTarget by remember { mutableStateOf<TagEditTarget?>(null) }
    var renameTarget by remember { mutableStateOf<RenameTarget?>(null) }
    var quizManageFor by remember { mutableStateOf<QuizFile?>(null) }
    var clearQuizRecordsAsk by remember { mutableStateOf<QuizFile?>(null) }
    val (sections, pinned, loose) = remember(library, docs) {
        val built = buildSections(library, docs)
        Triple(built.sections, built.pinned, built.loose)
    }
    // 做完的轮次也留着：列表上要保留那条满进度条，只是不再高亮。
    val sortedSessions = remember(quizSessions) { quizSessions.sortedByDescending { it.updatedAt } }
    Column(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = 22.dp, end = 22.dp, top = 4.dp)
        ) {
            if (libraryTab == 0) {
                ReadingTab(
                    modifier = Modifier.fillMaxSize(),
                    listState = readingListState,
                    sections = sections,
                    pinned = pinned,
                    loose = loose,
                    busy = busy,
                    sectionsOpen = sectionsOpen,
                    tags = libraryTags,
                    activeTag = readingTagFilter,
                    onTagFilter = onReadingTagFilter,
                    onReorderFolder = onReorderReadingFolder,
                    onToggleSection = onToggleSection,
                    onGuide = { header.guideOpen = true },
                    onRemoveFolder = { folderRemoveAsk = it },
                    onClick = { entry ->
                        when {
                            entry.doc != null -> onOpenDoc(entry.doc)
                            entry.canRead -> entry.item?.let(onDoc)
                            entry.item != null -> onUse(entry.item, 1, 10)
                        }
                    },
                    onMore = { sheetFor = it },
                )
            } else {
                QuizTab(
                    modifier = Modifier.fillMaxSize(),
                    listState = quizListState,
                    library = quizLibrary,
                    busy = quizBusy,
                    sessions = sortedSessions,
                    wrongBook = wrongBook,
                    sectionsOpen = sectionsOpen,
                    tags = quizTags,
                    activeTag = quizTagFilter,
                    onTagFilter = onQuizTagFilter,
                    onReorderFolder = onReorderQuizFolder,
                    onToggleSection = onToggleSection,
                    onGuide = { header.guideOpen = true },
                    onStartWrongFor = onStartWrongFor,
                    onRemoveFolder = { quizFolderRemoveAsk = it },
                    onStartFile = onQuizStartFile,
                    onStartGroup = onQuizStartGroup,
                    onFileMore = { quizManageFor = it },
                )
            }
        }
    }

    sheetFor?.let { entry ->
        val fileUri = entry.item?.uri.orEmpty()
        EntrySheet(
            entry = entry,
            removable = fileUri.isNotBlank(),
            canExternal = fileUri.startsWith("content://"),
            onRead = {
                sheetFor = null
                entry.item?.let(onDoc)
            },
            onQuiz = {
                sheetFor = null
                quizFor = entry.item
            },
            onOpen = {
                sheetFor = null
                entry.doc?.let(onOpenDoc)
            },
            onExternal = {
                sheetFor = null
                entry.item?.let { item ->
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(Uri.parse(item.uri), "text/plain")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                        )
                    }.onFailure { onToast("没有能打开它的应用") }
                }
            },
            onRemove = {
                sheetFor = null
                entry.item?.let { removeAsk = it }
            },
            onDeleteDoc = {
                sheetFor = null
                entry.doc?.let { deleteAsk = it }
            },
            onEditTags = {
                sheetFor = null
                tagEditTarget = TagEditTarget(entry.title, entry.tagKey(), entry.userTags(libraryTags), quiz = false)
            },
            onRename = entry.item?.let { item ->
                {
                    sheetFor = null
                    renameTarget = RenameTarget(item.uri, item.name)
                }
            },
            onDismiss = { sheetFor = null },
        )
    }

    quizManageFor?.let { file ->
        QuizFileManageSheet(
            file = file,
            tags = quizTags[file.uri].orEmpty(),
            onEditTags = {
                tagEditTarget = TagEditTarget(file.title, file.uri, quizTags[file.uri].orEmpty(), quiz = true)
                quizManageFor = null
            },
            onRename = {
                renameTarget = RenameTarget(file.uri, file.name)
                quizManageFor = null
            },
            onClearRecords = {
                quizManageFor = null
                clearQuizRecordsAsk = file
            },
            onDismiss = { quizManageFor = null },
        )
    }

    tagEditTarget?.let { target ->
        TagEditDialog(
            title = target.title,
            initial = target.initial,
            onConfirm = { tags ->
                if (target.quiz) onQuizFileTags(target.key, tags) else onEntryTags(target.key, tags)
                tagEditTarget = null
            },
            onDismiss = { tagEditTarget = null },
        )
    }

    renameTarget?.let { target ->
        RenameDialog(
            currentName = target.currentName,
            onConfirm = { newName ->
                onRenameFile(target.uri, newName)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }

    quizFor?.let { item ->
        QuizModeSheet(
            name = item.name,
            onPick = { mode ->
                quizFor = null
                onQuiz(item, mode)
            },
            onDismiss = { quizFor = null },
        )
    }

    removeAsk?.let { item ->
        ConfirmDialog(
            title = "不再列在资料里",
            message = "《${item.name}》只是从列表里移走，磁盘上的文件不动。重新扫描或重新选一次就能找回来。",
            confirmText = "移走",
            onConfirm = {
                removeAsk = null
                onRemove(item)
            },
            onDismiss = { removeAsk = null },
        )
    }
    deleteAsk?.let { record ->
        ConfirmDialog(
            title = "删除这份讲义的进度",
            message = "《${record.headline}》读到第几节会一起删掉，文件本身还在，可以重新导入。",
            confirmText = "删除",
            onConfirm = {
                deleteAsk = null
                onDeleteDoc(record)
            },
            onDismiss = { deleteAsk = null },
        )
    }
    folderRemoveAsk?.let { folder ->
        ConfirmDialog(
            title = "移出这个文件夹",
            message = "《${folder.folderName.ifBlank { folder.label }}》里的 ${folder.items.size} 个文件不再列出来，磁盘上的文件不动。之后可以重新添加。",
            confirmText = "移出",
            onConfirm = {
                folderRemoveAsk = null
                onRemoveFolder(folder.treeUri)
            },
            onDismiss = { folderRemoveAsk = null },
        )
    }
    clearQuizRecordsAsk?.let { file ->
        ConfirmDialog(
            title = "删除答题记录",
            message = "《${file.title}》的刷题进度、结算记录以及错题本里这份题库的错题会一起清掉；CSV 文件、标签和列表位置不动。",
            confirmText = "删除",
            onConfirm = {
                clearQuizRecordsAsk = null
                onQuizClearRecords(file.uri)
            },
            onDismiss = { clearQuizRecordsAsk = null },
        )
    }

    quizFolderRemoveAsk?.let { folder ->
        ConfirmDialog(
            title = "移出这个题库文件夹",
            message = "《${folder.folderName.ifBlank { folder.label }}》里的 ${folder.files.size} 个 CSV 不再列出来，磁盘上的文件不动。",
            confirmText = "移出",
            onConfirm = {
                quizFolderRemoveAsk = null
                onQuizRemoveFolder(folder.treeUri)
            },
            onDismiss = { quizFolderRemoveAsk = null },
        )
    }

}

/**
 * 文件和讲义按「同一个文件」合并，按所属文件夹分组。
 *
 * 新记录带 uri，直接对上；老记录没存 uri，退一步按文件名猜——
 * 猜不中也只是多出一条，不会把两份不同的东西并成一条。
 */
private fun buildSections(library: PdfLibrary, docs: List<LessonRecord>): LibrarySections {
    val used = mutableSetOf<String>()

    fun entryFor(item: PdfItem): Entry {
        val doc = docs.firstOrNull { it.id !in used && it.uri == item.uri && it.uri.isNotBlank() }
            ?: docs.firstOrNull {
                it.id !in used && it.uri.isBlank() &&
                    it.headline.equals(item.name.substringBeforeLast('.'), ignoreCase = true)
            }
        doc?.let { used += it.id }
        return Entry(item, doc)
    }

    fun sort(list: List<Entry>) = list.sortedWith(
        // 读过的排前面：资料页的常用动作是「接着读」，不是「浏览文件夹」。
        compareBy<Entry> { if (it.doc == null) 1 else 0 }
            .thenByDescending { it.doc?.updatedAt ?: 0L }
            .thenBy { it.title.lowercase() }
    )

    val perFolder = library.allFolders.map { folder ->
        val visible = folder.items.filter { it.supported && it.uri !in library.hidden }
        folder to visible.map { entryFor(it) }
    }
    val extras = library.extraItems.filter { it.supported && it.uri !in library.hidden }.map { entryFor(it) }
    val orphans = docs.filterNot { it.id in used }.map { Entry(null, it) }
    val everything = perFolder.flatMap { it.second } + extras + orphans
    // 有阅读记录的（不管在哪个文件夹里）统一提到最上面，不再埋在目录下。
    val pinned = sort(everything.filter { it.doc != null })
    val sections = perFolder.map { (folder, entries) ->
        FolderSection(
            folder = folder,
            entries = sort(entries.filter { it.doc == null }),
            total = entries.size,
        )
    }
    val loose = sort((extras + orphans).filter { it.doc == null })
    return LibrarySections(sections, pinned, loose)
}

@Composable
private fun TopIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val skin = LocalSkin.current
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) skin.sub else skin.line,
            modifier = Modifier.size(skin.ui(20f)),
        )
    }
}

private val ReadingListGap = 10.dp

@Composable
private fun ReadingTab(
    modifier: Modifier,
    listState: LazyListState,
    sections: List<FolderSection>,
    pinned: List<Entry>,
    loose: List<Entry>,
    busy: Boolean,
    sectionsOpen: Map<String, Boolean>,
    tags: Map<String, List<String>>,
    activeTag: String,
    onTagFilter: (String) -> Unit,
    onReorderFolder: (String, Int) -> Unit,
    onToggleSection: (String, Boolean) -> Unit,
    onGuide: () -> Unit,
    onRemoveFolder: (LibraryFolder) -> Unit,
    onClick: (Entry) -> Unit,
    onMore: (Entry) -> Unit,
) {
    val skin = LocalSkin.current
    val gap = ReadingListGap
    val gapPx = with(LocalDensity.current) { gap.toPx() }
    val allTags = remember(sections, pinned, loose, tags) {
        (pinned + sections.flatMap { it.entries } + loose)
            .flatMap { it.userTags(tags) }
            .distinct()
            .sorted()
    }
    val active = if (activeTag.isNotBlank() && activeTag in allTags) activeTag else ""
    val shownPinned = if (active.isBlank()) pinned else pinned.filter { active in it.userTags(tags) }
    val shownSections = if (active.isBlank()) sections else sections.mapNotNull { section ->
        val es = section.entries.filter { active in it.userTags(tags) }
        if (es.isEmpty()) null else section.copy(entries = es, total = es.size)
    }
    val shownLoose = if (active.isBlank()) loose else loose.filter { active in it.userTags(tags) }
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current

    var dragFolder by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var dragIndex by remember { mutableIntStateOf(-1) }
    var headerH by remember { mutableFloatStateOf(0f) }

    fun startFolderDrag(treeUri: String, index: Int) {
        if (active.isNotBlank()) return
        dragFolder = treeUri
        dragIndex = index
        dragOffset = 0f
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun dragFolderBy(treeUri: String, dy: Float) {
        if (dragFolder != treeUri) return
        val step = headerH + gapPx
        if (step <= 0f) return
        dragOffset += dy
        val last = sections.lastIndex
        if (last <= 0) { dragOffset = 0f; return }
        while (dragOffset >= step * 0.5f && dragIndex < last) {
            onReorderFolder(treeUri, dragIndex + 1)
            dragIndex += 1
            dragOffset -= step
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        while (dragOffset <= -step * 0.5f && dragIndex > 0) {
            onReorderFolder(treeUri, dragIndex - 1)
            dragIndex -= 1
            dragOffset += step
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        if (dragIndex == 0) dragOffset = dragOffset.coerceAtLeast(0f)
        if (dragIndex == last) dragOffset = dragOffset.coerceAtMost(0f)
    }

    fun endFolderDrag(treeUri: String) {
        if (dragFolder == treeUri) {
            dragFolder = null
            dragOffset = 0f
            dragIndex = -1
        }
    }

    val dragging = dragFolder != null
    Column(modifier) {
        if (allTags.isNotEmpty() || active.isNotBlank()) {
            TagFilterBar(allTags, active, onTagFilter)
        }
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
            if (shownPinned.isNotEmpty()) {
                items(shownPinned, key = { "pin-${it.key}" }) { entry ->
                    EntryCard(
                        entry = entry,
                        tags = entry.userTags(tags),
                        busy = busy,
                        onClick = { onClick(entry) },
                        onMore = { onMore(entry) },
                    )
                }
                if (shownSections.isNotEmpty()) item(key = "pin-gap") { Spacer(Modifier.height(0.dp)) }
            }
            shownSections.forEachIndexed { index, section ->
                val folderKey = section.folder.treeUri.ifBlank { section.folder.folderName }
                // 有内容的默认展开；手动折叠过的按记下来的状态来。拖文件夹时全部临时收起。
                val open = if (dragging) false else (sectionsOpen["read:$folderKey"] ?: section.entries.isNotEmpty())
                val thisDragged = dragFolder == section.folder.treeUri
                item(key = "folder-$folderKey") {
                    FolderHeader(
                        folder = section.folder,
                        count = section.total,
                        busy = busy && section.folder.vault,
                        open = open,
                        dragging = thisDragged,
                        dragOffset = if (thisDragged) dragOffset else 0f,
                        onToggle = { onToggleSection("read:$folderKey", !open) },
                        onOpenGuide = onGuide,
                        onRemove = if (section.folder.vault) null else ({ onRemoveFolder(section.folder) }),
                        onDragStart = { startFolderDrag(section.folder.treeUri, index) },
                        onDrag = { dy -> dragFolderBy(section.folder.treeUri, dy) },
                        onDragEnd = { endFolderDrag(section.folder.treeUri) },
                        onHeaderHeight = { headerH = it },
                    )
                }
                if (open) {
                    if (section.total == 0 && !busy) {
                        item(key = "empty-$folderKey") {
                            if (section.folder.vault) {
                                EmptyVaultHint(
                                    title = "阅读/ 里还没有讲义",
                                    subtitle = "放 .md / .txt / .tex 进来",
                                    onGuide = onGuide,
                                )
                            } else {
                                Text(
                                    "这个文件夹里没有 md / txt / tex",
                                    fontSize = skin.fs(11.5f),
                                    color = skin.sub,
                                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                                )
                            }
                        }
                    }
                    items(section.entries, key = { "f-$folderKey|${it.key}" }) { entry ->
                        EntryCard(
                            entry = entry,
                            tags = entry.userTags(tags),
                            busy = busy,
                            onClick = { onClick(entry) },
                            onMore = { onMore(entry) },
                        )
                    }
                }
            }
            if (active.isNotBlank() && shownPinned.isEmpty() && shownSections.isEmpty() && shownLoose.isEmpty()) {
                item(key = "tag-no-result") {
                    Text(
                        "没有带「$active」标签的资料",
                        fontSize = skin.fs(12f),
                        color = skin.sub,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                }
            }
            if (shownLoose.isNotEmpty()) {
                item(key = "loose-header") {
                    Text(
                        "单独添加",
                        fontSize = skin.fs(12f),
                        fontWeight = FontWeight.Medium,
                        color = skin.sub,
                        modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                    )
                }
                items(shownLoose, key = { "l-${it.key}" }) { entry ->
                    EntryCard(
                        entry = entry,
                        tags = entry.userTags(tags),
                        busy = busy,
                        onClick = { onClick(entry) },
                        onMore = { onMore(entry) },
                    )
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun FolderHeader(
    folder: LibraryFolder,
    count: Int,
    busy: Boolean,
    open: Boolean,
    dragging: Boolean,
    dragOffset: Float,
    onToggle: () -> Unit,
    onOpenGuide: (() -> Unit)?,
    onRemove: (() -> Unit)?,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onHeaderHeight: (Float) -> Unit,
) {
    val skin = LocalSkin.current
    val angle by animateFloatAsState(if (open) 90f else 0f, label = "folderChevron")
    val lift by animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "folderLift",
    )
    val latestStart by rememberUpdatedState(onDragStart)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestEnd by rememberUpdatedState(onDragEnd)
    val shape = RoundedCornerShape(skin.radiusChoice)
    val folderKey = folder.treeUri.ifBlank { folder.folderName }
    Row(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { onHeaderHeight(it.height.toFloat()) }
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                translationY = if (dragging) dragOffset else 0f
                val s = 1f + 0.02f * lift
                scaleX = s
                scaleY = s
                shadowElevation = 6.dp.toPx() * lift
                this.shape = shape
                clip = false
            }
            .clip(shape)
            .background(if (dragging) skin.accentSoft else skin.surface, shape)
            .border(
                if (dragging) 1.5.dp else if (skin.borderWidth > 0.dp) skin.borderWidth else 1.dp,
                if (dragging) skin.accent else skin.accent.copy(alpha = 0.55f),
                shape,
            )
            .clickable(onClick = onToggle)
            .pointerInput(folderKey) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { latestStart() },
                    onDrag = { change, amount ->
                        change.consume()
                        latestDrag(amount.y)
                    },
                    onDragEnd = { latestEnd() },
                    onDragCancel = { latestEnd() },
                )
            }
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = if (open) "收起" else "展开",
            tint = skin.sub,
            modifier = Modifier
                .size(skin.ui(16f))
                .rotate(angle),
        )
        Spacer(Modifier.width(2.dp))
        Icon(
            Icons.Rounded.FolderOpen,
            contentDescription = null,
            tint = skin.accent,
            modifier = Modifier.size(skin.ui(15f)),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            folder.folderName.ifBlank { "文件夹" },
            fontSize = skin.fs(12.5f),
            fontWeight = FontWeight.Medium,
            color = skin.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(skin.ui(14f)),
                strokeWidth = 1.5.dp,
                color = skin.accent,
            )
            Spacer(Modifier.width(6.dp))
        }
        Text("$count", fontSize = skin.fs(11f), color = skin.sub)
        if (folder.vault && onOpenGuide != null) {
            Box(
                Modifier
                    .size(skin.ui(30f))
                    .clip(CircleShape)
                    .clickable(onClick = onOpenGuide),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Info,
                    contentDescription = "说明",
                    tint = skin.sub,
                    modifier = Modifier.size(skin.ui(15f)),
                )
            }
        } else if (onRemove != null) {
            Box(
                Modifier
                    .size(skin.ui(30f))
                    .clip(CircleShape)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.MoreHoriz,
                    contentDescription = "移出文件夹",
                    tint = skin.sub,
                    modifier = Modifier.size(skin.ui(17f)),
                )
            }
        }
    }
}

@Composable
private fun EmptyVaultHint(title: String, subtitle: String, onGuide: () -> Unit) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    Row(
        Modifier
            .fillMaxWidth()
            .background(skin.surface, shape)
            .skinBorder(skin, skin.line, shape)
            .clickable(onClick = onGuide)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.FolderOpen,
            contentDescription = null,
            tint = skin.sub,
            modifier = Modifier.size(skin.ui(18f)),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = skin.smallSize, color = skin.text)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = skin.fs(11.5f), color = skin.sub)
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = skin.sub,
            modifier = Modifier.size(skin.ui(18f)),
        )
    }
}

// ---------------------------------------------------------------- 答题分支

@Composable
private fun QuizTab(
    modifier: Modifier,
    listState: LazyListState,
    library: QuizLibrary,
    busy: Boolean,
    sessions: List<QuizSession>,
    wrongBook: WrongBook,
    sectionsOpen: Map<String, Boolean>,
    tags: Map<String, List<String>>,
    activeTag: String,
    onTagFilter: (String) -> Unit,
    onReorderFolder: (String, Int) -> Unit,
    onToggleSection: (String, Boolean) -> Unit,
    onGuide: () -> Unit,
    onStartWrongFor: (List<String>, String) -> Unit,
    onRemoveFolder: (QuizFolder) -> Unit,
    onStartFile: (QuizFile) -> Unit,
    onStartGroup: (List<QuizFile>, String) -> Unit,
    onFileMore: (QuizFile) -> Unit,
) {
    val skin = LocalSkin.current
    val gap = 6.dp
    val gapPx = with(LocalDensity.current) { gap.toPx() }
    val rawFolders = library.useable
    val allTags = remember(library, tags) {
        rawFolders.flatMap { it.files }.flatMap { tags[it.uri].orEmpty() }.distinct().sorted()
    }
    val active = if (activeTag.isNotBlank() && activeTag in allTags) activeTag else ""
    val folders = if (active.isBlank()) rawFolders else rawFolders.mapNotNull { folder ->
        val fs = folder.files.filter { active in tags[it.uri].orEmpty() }
        if (fs.isEmpty()) null else folder.copy(files = fs)
    }
    val grouped = remember(folders) {
        folders.associate { folder ->
            folder.treeUri to folder.files
                .groupBy { it.groupKey }
                .toSortedMap()
                .map { (dir, files) -> QuizGroup(folder, dir, files.sortedBy { it.name.lowercase() }) }
        }
    }
    val activeSessions = remember(sessions) { sessions.filter { !it.finished } }
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current

    var dragFolder by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var dragIndex by remember { mutableIntStateOf(-1) }
    var headerH by remember { mutableFloatStateOf(0f) }

    fun startFolderDrag(treeUri: String, index: Int) {
        if (active.isNotBlank()) return
        dragFolder = treeUri
        dragIndex = index
        dragOffset = 0f
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun dragFolderBy(treeUri: String, dy: Float) {
        if (dragFolder != treeUri) return
        val step = headerH + gapPx
        if (step <= 0f) return
        dragOffset += dy
        val last = rawFolders.lastIndex
        if (last <= 0) { dragOffset = 0f; return }
        while (dragOffset >= step * 0.5f && dragIndex < last) {
            onReorderFolder(treeUri, dragIndex + 1)
            dragIndex += 1
            dragOffset -= step
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        while (dragOffset <= -step * 0.5f && dragIndex > 0) {
            onReorderFolder(treeUri, dragIndex - 1)
            dragIndex -= 1
            dragOffset += step
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        if (dragIndex == 0) dragOffset = dragOffset.coerceAtLeast(0f)
        if (dragIndex == last) dragOffset = dragOffset.coerceAtMost(0f)
    }

    fun endFolderDrag(treeUri: String) {
        if (dragFolder == treeUri) {
            dragFolder = null
            dragOffset = 0f
            dragIndex = -1
        }
    }

    val dragging = dragFolder != null
    Column(modifier) {
        if (allTags.isNotEmpty() || active.isNotBlank()) {
            TagFilterBar(allTags, active, onTagFilter)
        }
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
            if (folders.isEmpty() && !busy) {
                item {
                    if (active.isNotBlank()) {
                        Text(
                            "没有带「$active」标签的题库",
                            fontSize = skin.fs(12f),
                            color = skin.sub,
                            modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                        )
                    } else {
                        EmptyVaultHint("答题/ 里还没有 CSV 题库", "点这里看文件放哪里", onGuide)
                    }
                }
            }
            folders.forEachIndexed { index, folder ->
                val folderKey = folder.treeUri.ifBlank { folder.folderName }
                // 有内容的默认展开；手动折叠过的按记下来的状态来。拖文件夹时全部临时收起。
                val open = if (dragging) false else (sectionsOpen["quiz:$folderKey"] ?: folder.files.isNotEmpty())
                val thisDragged = dragFolder == folder.treeUri
                item(key = "qf-$folderKey") {
                    QuizFolderHeader(
                        folder = folder,
                        busy = busy && folder.vault,
                        open = open,
                        dragging = thisDragged,
                        dragOffset = if (thisDragged) dragOffset else 0f,
                        onToggle = { onToggleSection("quiz:$folderKey", !open) },
                        onGuide = onGuide,
                        onRemove = if (folder.vault) null else ({ onRemoveFolder(folder) }),
                        onDragStart = { startFolderDrag(folder.treeUri, index) },
                        onDrag = { dy -> dragFolderBy(folder.treeUri, dy) },
                        onDragEnd = { endFolderDrag(folder.treeUri) },
                        onHeaderHeight = { headerH = it },
                    )
                }
                if (open) {
                    val groups = grouped[folder.treeUri].orEmpty()
                    if (folder.files.isEmpty()) {
                        if (!busy) {
                            item(key = "q-empty-$folderKey") {
                                if (folder.vault) {
                                    EmptyVaultHint(
                                        title = "答题/ 里还没有 CSV 题库",
                                        subtitle = "把题库 .csv 放进来，可以按科目建子文件夹",
                                        onGuide = onGuide,
                                    )
                                } else {
                                    Text(
                                        "这个文件夹里没有 csv",
                                        fontSize = skin.fs(11.5f),
                                        color = skin.sub,
                                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                                    )
                                }
                            }
                        }
                    } else {
                        groups.forEach { group ->
                            val title = groupTitle(folder, group)
                            val uris = group.files.map { it.uri }
                            val groupSession = sessions.firstOrNull { it.key == "$title::${uris.joinToString("|")}" }
                            val groupWrong = wrongCountFor(wrongBook, uris)
                            val groupKey = "$folderKey|${group.dir}"
                            val childrenOpen = sectionsOpen["group:$groupKey"] ?: group.files.isNotEmpty()
                            item(key = "qg-$groupKey") {
                                QuizGroupHeader(
                                    group = group,
                                    session = groupSession,
                                    wrong = groupWrong,
                                    open = childrenOpen,
                                    onToggle = { onToggleSection("group:$groupKey", !childrenOpen) },
                                    onStart = {
                                        val files = group.files.filter { it.error.isBlank() && it.total > 0 }
                                        onStartGroup(files, title)
                                    },
                                    onWrong = { onStartWrongFor(uris, title) },
                                )
                            }
                            if (childrenOpen) {
                                items(group.files, key = { "qfile-$groupKey|${it.relPath}" }) { file ->
                                    val fileSession = sessions.firstOrNull { it.key == "${file.title}::${file.uri}" }
                                    val fileWrong = wrongCountFor(wrongBook, listOf(file.uri))
                                    val progress = wrongProgressFor(file, fileWrong, activeSessions)
                                    QuizFileCard(
                                        file = file,
                                        session = fileSession,
                                        wrong = fileWrong,
                                        wrongDone = progress.done,
                                        wrongTotal = progress.total,
                                        tags = tags[file.uri].orEmpty(),
                                        onClick = { onStartFile(file) },
                                        onMore = { onFileMore(file) },
                                        onWrong = { onStartWrongFor(listOf(file.uri), file.title) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

private fun wrongCountFor(book: WrongBook, uris: Collection<String>): Int {
    val wanted = uris.toSet()
    return book.entries.count { it.origin in wanted }
}

private data class WrongProgress(val done: Int, val total: Int)

/** 错题练习轮次：从错题本 / 某题库错题 / 做完一轮后的「只刷错题」进来的都算。 */
private fun QuizSession.isWrongPractice(): Boolean =
    source.startsWith("wrongbook") ||
        source.startsWith("wrongset") ||
        title.endsWith(" · 错题") ||
        key.contains("::wrong::")

/**
 * 某份题库的错题进度：已经刷的错题 / 所有错题。
 * 有这轮的错题练习就按该轮里属于这份题库的作答数算；还没开刷就是 0 / 错题本里这几道。
 */
private fun wrongProgressFor(file: QuizFile, wrong: Int, sessions: List<QuizSession>): WrongProgress {
    val session = sessions.firstOrNull { s ->
        !s.finished && s.isWrongPractice() && s.origins.any { it == file.uri }
    }
    if (session != null) {
        val indices = session.questions.indices.filter { session.origins.getOrNull(it) == file.uri }
        if (indices.isNotEmpty()) {
            return WrongProgress(
                done = indices.count { session.answerAt(it) != null },
                total = indices.size,
            )
        }
    }
    return WrongProgress(done = 0, total = wrong)
}

private fun groupTitle(folder: QuizFolder, group: QuizGroup): String =
    if (group.dir.isBlank()) folder.folderName.substringBefore(" ·").ifBlank { "题库" }
    else group.dir.substringAfterLast('/')

@Composable
private fun QuizFolderHeader(
    folder: QuizFolder,
    busy: Boolean,
    open: Boolean,
    dragging: Boolean,
    dragOffset: Float,
    onToggle: () -> Unit,
    onGuide: () -> Unit,
    onRemove: (() -> Unit)?,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onHeaderHeight: (Float) -> Unit,
) {
    val skin = LocalSkin.current
    val angle by animateFloatAsState(if (open) 90f else 0f, label = "quizFolderChevron")
    val lift by animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "quizFolderLift",
    )
    val latestStart by rememberUpdatedState(onDragStart)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestEnd by rememberUpdatedState(onDragEnd)
    val shape = RoundedCornerShape(skin.radiusChoice)
    val folderKey = folder.treeUri.ifBlank { folder.folderName }
    Row(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { onHeaderHeight(it.height.toFloat()) }
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                translationY = if (dragging) dragOffset else 0f
                val s = 1f + 0.02f * lift
                scaleX = s
                scaleY = s
                shadowElevation = 6.dp.toPx() * lift
                this.shape = shape
                clip = false
            }
            .clip(shape)
            .background(if (dragging) skin.accentSoft else skin.surface, shape)
            .border(
                if (dragging) 1.5.dp else if (skin.borderWidth > 0.dp) skin.borderWidth else 1.dp,
                if (dragging) skin.accent else skin.accent.copy(alpha = 0.55f),
                shape,
            )
            .clickable(onClick = onToggle)
            .pointerInput(folderKey) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { latestStart() },
                    onDrag = { change, amount ->
                        change.consume()
                        latestDrag(amount.y)
                    },
                    onDragEnd = { latestEnd() },
                    onDragCancel = { latestEnd() },
                )
            }
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = if (open) "收起" else "展开",
            tint = skin.sub,
            modifier = Modifier
                .size(skin.ui(16f))
                .rotate(angle),
        )
        Spacer(Modifier.width(2.dp))
        Icon(
            Icons.Rounded.FolderOpen,
            contentDescription = null,
            tint = skin.accent,
            modifier = Modifier.size(skin.ui(15f)),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            folder.folderName.ifBlank { "题库文件夹" },
            fontSize = skin.fs(12.5f),
            fontWeight = FontWeight.Medium,
            color = skin.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(skin.ui(14f)),
                strokeWidth = 1.5.dp,
                color = skin.accent,
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            "${folder.files.size} 个文件 · ${folder.total} 题",
            fontSize = skin.fs(11f),
            color = skin.sub,
        )
        if (folder.vault) {
            Box(
                Modifier
                    .size(skin.ui(30f))
                    .clip(CircleShape)
                    .clickable(onClick = onGuide),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Info,
                    contentDescription = "说明",
                    tint = skin.sub,
                    modifier = Modifier.size(skin.ui(15f)),
                )
            }
        } else if (onRemove != null) {
            Box(
                Modifier
                    .size(skin.ui(30f))
                    .clip(CircleShape)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.MoreHoriz,
                    contentDescription = "移出文件夹",
                    tint = skin.sub,
                    modifier = Modifier.size(skin.ui(17f)),
                )
            }
        }
    }
}

@Composable
private fun ContinueCard(session: QuizSession, onContinue: () -> Unit, onDiscard: () -> Unit) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    val ratio = if (session.total > 0) session.answered.toFloat() / session.total else 0f
    Column(
        Modifier
            .fillMaxWidth()
            .background(skin.accentSoft, shape)
            .border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, skin.accent.copy(alpha = 0.25f), shape)
            .clip(shape)
            .clickable(onClick = onContinue)
            .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(skin.ui(28f)).background(skin.accent, RoundedCornerShape(7.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = skin.onAccent,
                    modifier = Modifier.size(skin.ui(18f)),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "继续 · ${session.title}",
                    fontSize = skin.bodySize,
                    fontWeight = FontWeight.Medium,
                    color = skin.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "已答 ${session.answered} / ${session.total}",
                    fontSize = skin.fs(11.5f),
                    color = skin.sub,
                )
            }
            Box(
                Modifier
                    .size(skin.ui(32f))
                    .clip(CircleShape)
                    .clickable(onClick = onDiscard),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "放弃这一轮",
                    tint = skin.sub,
                    modifier = Modifier.size(skin.ui(17f)),
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .padding(end = 8.dp)
                .height(3.dp)
                .background(skin.line, CircleShape)
        ) {
            if (ratio > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth(ratio.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(skin.accent, CircleShape)
                )
            }
        }
    }
}

@Composable
private fun QuizGroupHeader(
    group: QuizGroup,
    session: QuizSession?,
    wrong: Int,
    open: Boolean,
    onToggle: () -> Unit,
    onStart: () -> Unit,
    onWrong: () -> Unit,
) {
    val skin = LocalSkin.current
    val canStart = group.files.any { it.error.isBlank() && it.total > 0 }
    val done = session != null && (session.finished || (session.total > 0 && session.answered >= session.total))
    val acting = session != null && !done
    val shape = RoundedCornerShape(skin.radiusChoice)
    val ratio = if (session != null && session.total > 0) session.answered.toFloat() / session.total else 0f
    val angle by animateFloatAsState(if (open) 90f else 0f, label = "quizGroupChevron")
    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (acting) {
                    Modifier
                        .background(skin.accentSoft.copy(alpha = 0.6f), shape)
                        .border(1.dp, skin.accent.copy(alpha = 0.45f), shape)
                } else Modifier
            )
            .clip(shape)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = if (open) "收起" else "展开",
                tint = skin.sub,
                modifier = Modifier
                    .size(skin.ui(14f))
                    .rotate(angle),
            )
            Spacer(Modifier.width(2.dp))
            Text(
                group.label.ifBlank { "全部" },
                fontSize = skin.fs(12f),
                fontWeight = FontWeight.Medium,
                color = if (acting) skin.accentDeep else skin.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (session != null) "${session.answered}/${session.total} 题" else "${group.total} 题",
                fontSize = skin.fs(11f),
                color = skin.sub,
            )
            if (canStart) {
                Spacer(Modifier.width(8.dp))
                if (wrong > 0) {
                    AutoSizePill(
                        label = "错题 $wrong",
                        filled = true,
                        onClick = onWrong,
                    )
                    Spacer(Modifier.width(6.dp))
                    AutoSizePill(
                        label = "刷整组",
                        filled = false,
                        onClick = onStart,
                    )
                } else {
                    AutoSizePill(
                        label = "刷整组",
                        filled = false,
                        onClick = onStart,
                    )
                }
            }
        }
        if (session != null) {
            val barShape = RoundedCornerShape(100.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, bottom = 7.dp)
                    .height(4.dp)
                    .background(skin.accent.copy(alpha = 0.18f), barShape)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(maxOf(ratio.coerceIn(0f, 1f), if (session.answered > 0) 0.03f else 0f))
                        .fillMaxHeight()
                        .background(skin.accent, barShape)
                )
            }
        }
    }
}

@Composable
private fun AutoSizePill(
    label: String,
    filled: Boolean,
    onClick: () -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(100.dp)
    Box(
        Modifier
            .clip(shape)
            .background(if (filled) skin.accent else skin.accentSoft, shape)
            .then(
                if (filled) Modifier else Modifier.border(0.5.dp, skin.accent.copy(alpha = 0.35f), shape)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = skin.fs(11.5f),
            fontWeight = FontWeight.Medium,
            color = if (filled) skin.onAccent else skin.accentDeep,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuizFileCard(
    file: QuizFile,
    session: QuizSession?,
    wrong: Int,
    wrongDone: Int,
    wrongTotal: Int,
    tags: List<String>,
    onClick: () -> Unit,
    onMore: () -> Unit,
    onWrong: () -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    val broken = file.error.isNotBlank() || file.total == 0
    val live = session?.takeIf { !broken }
    val done = live != null && (live.finished || (live.total > 0 && live.answered >= live.total))
    val active = live != null && !done
    val showBar = live != null
    val ratio = if (live != null && live.total > 0) live.answered.toFloat() / live.total else 0f

    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(if (active) skin.accentSoft else skin.surface, shape)
                .border(
                    when {
                        active -> 1.5.dp
                        skin.borderWidth > 0.dp -> skin.borderWidth
                        else -> 0.75.dp
                    },
                    if (active) skin.accent.copy(alpha = 0.65f) else skin.line,
                    shape,
                )
                .clip(shape)
                .combinedClickable(onClick = { if (!broken) onClick() }, onLongClick = onMore)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 11.dp, end = 12.dp, top = 9.dp, bottom = if (showBar) 5.dp else 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(skin.ui(26f))
                        .background(
                            if (broken) skin.wrongSoft else if (active) skin.accent else skin.accentSoft,
                            RoundedCornerShape(7.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (broken) Icons.Rounded.VisibilityOff else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = when {
                            broken -> skin.wrong
                            active -> skin.onAccent
                            else -> skin.accent
                        },
                        modifier = Modifier.size(skin.ui(15f)),
                    )
                }
                Spacer(Modifier.width(9.dp))
                Text(
                    file.title,
                    fontSize = skin.bodySize * 0.95f,
                    fontWeight = FontWeight.Medium,
                    color = if (broken) skin.sub else skin.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        broken -> "读不出题"
                        live != null -> "${live.answered}/${live.total} 题"
                        else -> "${file.total} 题"
                    },
                    fontSize = skin.fs(11.5f),
                    color = if (broken) skin.wrong else if (active) skin.accentDeep else skin.sub,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                )
            }
            if (tags.isNotEmpty()) {
                TagChips(
                    tags = tags,
                    modifier = Modifier.padding(start = 11.dp, end = 12.dp, bottom = if (showBar) 4.dp else 8.dp),
                )
            }
            if (showBar && live != null) {
                val barShape = RoundedCornerShape(100.dp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 9.dp)
                        .height(5.dp)
                        .background(skin.accent.copy(alpha = 0.2f), barShape)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(maxOf(ratio.coerceIn(0f, 1f), if (live.answered > 0) 0.03f else 0f))
                            .fillMaxHeight()
                            .background(skin.accent, barShape)
                    )
                }
            }
        }

        if (!broken && wrong > 0 && wrongTotal > 0) {
            Spacer(Modifier.width(8.dp))
            val wrongShape = RoundedCornerShape(skin.radiusCard)
            val wrongRatio = wrongDone.toFloat() / wrongTotal
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(skin.accentSoft, wrongShape)
                    .border(
                        when {
                            active -> 1.5.dp
                            skin.borderWidth > 0.dp -> skin.borderWidth
                            else -> 0.75.dp
                        },
                        skin.accent.copy(alpha = if (active) 0.65f else 0.4f),
                        wrongShape,
                    )
                    .clip(wrongShape)
                    .clickable(onClick = onWrong),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 11.dp, end = 12.dp, top = 9.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(skin.ui(26f))
                            .background(skin.accent, RoundedCornerShape(7.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = skin.onAccent,
                            modifier = Modifier.size(skin.ui(15f)),
                        )
                    }
                    Spacer(Modifier.width(9.dp))
                    Text(
                        "错题",
                        fontSize = skin.bodySize * 0.95f,
                        fontWeight = FontWeight.Medium,
                        color = skin.accentDeep,
                        maxLines = 1,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "$wrongDone/$wrongTotal 题",
                        fontSize = skin.fs(11.5f),
                        fontWeight = FontWeight.Medium,
                        color = skin.accentDeep,
                        maxLines = 1,
                    )
                }
                val barShape = RoundedCornerShape(100.dp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 9.dp)
                        .height(5.dp)
                        .background(skin.accent.copy(alpha = 0.2f), barShape)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(wrongRatio.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(skin.accent, barShape)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 通用卡片与弹层

/**
 * 一条资料。读过和没读过的区别只在副标题和那条进度线上——
 * 两种卡片、两套骨架，看着像两份东西。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryCard(
    entry: Entry,
    tags: List<String>,
    busy: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    val doc = entry.doc
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(skin.surface, shape)
            .skinBorder(skin, skin.line, shape, fallback = 1.dp)
            .combinedClickable(
                onClickLabel = null,
                role = Role.Button,
                onClick = { if (!busy) onClick() },
                onLongClick = { if (!busy) onMore() },
            )
            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .background(skin.accentSoft, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (doc != null) Icons.Rounded.AutoStories else Icons.AutoMirrored.Rounded.Article,
                contentDescription = null,
                tint = skin.accent,
                modifier = Modifier.size(skin.ui(15f)),
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.title,
                    fontSize = skin.bodySize,
                    fontWeight = FontWeight.Medium,
                    color = skin.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(skin.ui(14f)).padding(horizontal = 4.dp),
                        strokeWidth = 1.5.dp,
                        color = skin.accent,
                    )
                } else {
                    Box(
                        Modifier
                            .size(skin.ui(28f))
                            .clip(CircleShape)
                            .clickable(onClick = onMore),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.MoreHoriz,
                            contentDescription = "更多",
                            tint = skin.sub,
                            modifier = Modifier.size(skin.ui(17f)),
                        )
                    }
                }
            }

            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitleOf(entry),
                fontSize = skin.fs(11.5f),
                color = skin.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.dp),
            )

            if (tags.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                TagChips(tags, Modifier.padding(end = 8.dp))
            }

            if (doc != null) {
                Spacer(Modifier.height(7.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp)
                        .height(3.dp)
                        .background(skin.line, CircleShape)
                ) {
                    val ratio = doc.ratio
                    if (ratio > 0f) {
                        Box(
                            Modifier
                                .fillMaxWidth(ratio)
                                .fillMaxHeight()
                                .background(skin.accent, CircleShape)
                        )
                    }
                }
            }
        }
    }
}

private fun subtitleOf(entry: Entry): String {
    val doc = entry.doc
    val item = entry.item
    return if (doc != null) {
        buildString {
            append(if (doc.finished) "已读完" else "第 ${doc.cursor + 1} / ${doc.total} 节")
            append(" · ").append(agoText(doc.updatedAt))
            append(" · ").append(Category.majorOf(doc.plan))
        }
    } else {
        buildString {
            append(if (item != null) formatSize(item.size) else "—")
            item?.let { append(" · ").append(formatTime(it.modified)) }
            if (item?.isMarkdown == true) append(" · 点开读")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntrySheet(
    entry: Entry,
    removable: Boolean,
    canExternal: Boolean,
    onRead: () -> Unit,
    onQuiz: () -> Unit,
    onOpen: () -> Unit,
    onExternal: () -> Unit,
    onRemove: () -> Unit,
    onDeleteDoc: () -> Unit,
    onEditTags: () -> Unit,
    onRename: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val skin = LocalSkin.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = skin.bg,
        dragHandle = {
            Box(Modifier.padding(vertical = 10.dp)) {
                Box(
                    Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .background(skin.line, CircleShape)
                )
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(
                entry.title,
                fontSize = skin.bodySize,
                fontWeight = FontWeight.Medium,
                color = skin.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            if (entry.doc != null) {
                SheetAction("继续读", Icons.Rounded.AutoStories, onOpen)
            } else if (entry.canRead) {
                SheetAction("打开读", Icons.Rounded.AutoStories, onRead)
            }
            if (entry.canQuiz) {
                SheetAction("出题自测", Icons.Rounded.AutoAwesome, onQuiz)
            }
            if (entry.item != null && canExternal) {
                SheetAction("用别的应用打开", Icons.AutoMirrored.Rounded.Article, onExternal)
            }
            SheetAction("编辑标签", Icons.Rounded.Label, onEditTags)
            if (onRename != null) {
                SheetAction("重命名", Icons.Rounded.Edit, onRename)
            }
            if (removable) {
                SheetAction("移出资料列表", Icons.Rounded.DeleteOutline, onRemove)
            }
            if (entry.doc != null) {
                SheetAction("删除阅读进度", Icons.Rounded.DeleteOutline, onDeleteDoc, danger = true)
            }
            Spacer(Modifier.height(26.dp))
        }
    }
}

/** 题库文件的长按管理：编辑标签 / 重命名。删除真实文件在右上角文件管理里。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuizFileManageSheet(
    file: QuizFile,
    tags: List<String>,
    onEditTags: () -> Unit,
    onRename: () -> Unit,
    onClearRecords: () -> Unit,
    onDismiss: () -> Unit,
) {
    val skin = LocalSkin.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = skin.bg,
        dragHandle = {
            Box(Modifier.padding(vertical = 10.dp)) {
                Box(Modifier.width(36.dp).height(4.dp).background(skin.line, CircleShape))
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(
                file.title,
                fontSize = skin.bodySize,
                fontWeight = FontWeight.Medium,
                color = skin.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            if (tags.isNotEmpty()) {
                TagChips(tags, Modifier.padding(bottom = 6.dp))
            }
            SheetAction("编辑标签", Icons.Rounded.Label, onEditTags)
            if (file.uri.isNotBlank()) {
                SheetAction("重命名", Icons.Rounded.Edit, onRename)
                SheetAction("删除答题记录", Icons.Rounded.DeleteOutline, onClearRecords, danger = true)
            }
            Spacer(Modifier.height(26.dp))
        }
    }
}

/** 出题方式让用户自己挑：遮罩不用模型，剩下三种都交给模型。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuizModeSheet(
    name: String,
    onPick: (QuizMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val skin = LocalSkin.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = skin.bg,
        dragHandle = {
            Box(Modifier.padding(vertical = 10.dp)) {
                Box(
                    Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .background(skin.line, CircleShape)
                )
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(
                name,
                fontSize = skin.bodySize,
                fontWeight = FontWeight.Medium,
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            SheetAction("遮罩自测 · 不用模型", Icons.Rounded.VisibilityOff, { onPick(QuizMode.MASK) })
            SheetAction("AI · 选择题", Icons.Rounded.CheckCircle, { onPick(QuizMode.CHOICE) })
            SheetAction("AI · 填空题", Icons.Rounded.Edit, { onPick(QuizMode.FILL) })
            SheetAction("AI · 变式题", Icons.Rounded.AutoAwesome, { onPick(QuizMode.VARIANT) })
            Spacer(Modifier.height(26.dp))
        }
    }
}

@Composable
private fun SheetAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    danger: Boolean = false,
) {
    val skin = LocalSkin.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (danger) skin.wrong else skin.accent,
            modifier = Modifier.size(skin.ui(17f)),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            fontSize = skin.smallSize,
            color = if (danger) skin.wrong else skin.text,
        )
    }
}

@Composable
private fun ActionLabel(label: String, primary: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Text(
        label,
        fontSize = skin.smallSize,
        color = when {
            primary && enabled -> skin.onAccent
            !enabled -> skin.sub
            primary -> skin.sub
            else -> skin.accentDeep
        },
        modifier = Modifier
            .background(
                if (primary && enabled) skin.accent else skin.codeBg,
                RoundedCornerShape(100.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    )
}

internal fun formatSize(bytes: Long): String = when {
    bytes <= 0L -> "—"
    bytes >= 1L * 1024 * 1024 -> "%.1f MB".format(bytes / 1024f / 1024f)
    else -> "%.0f KB".format(bytes / 1024f)
}

internal fun formatTime(millis: Long): String {
    if (millis <= 0L) return "—"
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
}

private fun agoText(at: Long): String {
    if (at <= 0L) return "未知"
    val diff = System.currentTimeMillis() - at
    val minute = 60_000L
    val hour = 60 * minute
    val day = 24 * hour
    return when {
        diff < minute -> "刚刚"
        diff < hour -> "${diff / minute} 分钟前"
        diff < day -> "${diff / hour} 小时前"
        diff < 30 * day -> "${diff / day} 天前"
        else -> formatTime(at)
    }
}

// ---------------------------------------------------------------- 标签与筛选

@Composable
private fun TagFilterBar(tags: List<String>, active: String, onPick: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TagFilterPill("全部", active.isBlank()) { onPick("") }
        tags.forEach { tag ->
            TagFilterPill(tag, active == tag) { onPick(if (active == tag) "" else tag) }
        }
    }
}

@Composable
private fun TagFilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(100.dp)
    Text(
        label,
        fontSize = skin.fs(11.5f),
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color = if (selected) skin.onAccent else skin.sub,
        maxLines = 1,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) skin.accent else skin.surface, shape)
            .then(if (selected) Modifier else Modifier.border(0.5.dp, skin.line, shape))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp),
    )
}

@Composable
private fun TagChips(tags: List<String>, modifier: Modifier = Modifier) {
    if (tags.isEmpty()) return
    val skin = LocalSkin.current
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tags.take(2).forEach { tag ->
            Text(
                if (tag.length > 8) tag.take(8) + "…" else tag,
                fontSize = skin.fs(10f),
                color = skin.accentDeep,
                maxLines = 1,
                modifier = Modifier
                    .background(skin.accentSoft, RoundedCornerShape(100.dp))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
        if (tags.size > 2) {
            Text("+${tags.size - 2}", fontSize = skin.fs(10f), color = skin.sub)
        }
    }
}

private fun parseTagInput(raw: String): List<String> =
    raw.split(',', '，', '、', ';', '；', ' ', '\t', '\n')
        .map { it.trim().trimStart('#').take(16) }
        .filter { it.isNotBlank() }
        .distinct()
        .take(8)

@Composable
private fun TagEditDialog(
    title: String,
    initial: List<String>,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val skin = LocalSkin.current
    var text by remember { mutableStateOf(initial.joinToString(" ")) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = skin.surface,
        shape = RoundedCornerShape(skin.radiusCard),
        title = {
            Text("标签", fontSize = skin.fs(15.5f), fontWeight = FontWeight.Medium, color = skin.text)
        },
        text = {
            Column {
                Text(
                    title,
                    fontSize = skin.fs(11.5f),
                    color = skin.sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(skin.codeBg, RoundedCornerShape(skin.radiusChoice))
                        .border(0.5.dp, skin.line, RoundedCornerShape(skin.radiusChoice))
                        .padding(horizontal = 10.dp, vertical = 9.dp)
                ) {
                    if (text.isEmpty()) {
                        Text("用空格或逗号隔开多个标签", fontSize = skin.smallSize, color = skin.sub)
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = skin.smallSize, color = skin.text),
                        cursorBrush = SolidColor(skin.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("留空保存就是清掉标签", fontSize = skin.fs(11f), color = skin.sub)
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionLabel("算了", primary = false, enabled = true, onClick = onDismiss)
                ActionLabel("保存", primary = true, enabled = true, onClick = { onConfirm(parseTagInput(text)) })
            }
        },
    )
}

@Composable
private fun RenameDialog(
    currentName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val skin = LocalSkin.current
    var text by remember(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = skin.surface,
        shape = RoundedCornerShape(skin.radiusCard),
        title = {
            Text("重命名", fontSize = skin.fs(15.5f), fontWeight = FontWeight.Medium, color = skin.text)
        },
        text = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(skin.codeBg, RoundedCornerShape(skin.radiusChoice))
                    .border(0.5.dp, skin.line, RoundedCornerShape(skin.radiusChoice))
                    .padding(horizontal = 10.dp, vertical = 9.dp)
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = skin.smallSize, color = skin.text),
                    cursorBrush = SolidColor(skin.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionLabel("算了", primary = false, enabled = true, onClick = onDismiss)
                ActionLabel("保存", primary = true, enabled = true, onClick = { onConfirm(text.trim()) })
            }
        },
    )
}
