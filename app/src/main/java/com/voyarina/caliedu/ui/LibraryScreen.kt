package com.voyarina.caliedu.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

@Composable
fun LibraryScreen(
    library: PdfLibrary,
    docs: List<LessonRecord>,
    busy: Boolean,
    libraryTab: Int,
    onTab: (Int) -> Unit,
    onImport: (Uri) -> Unit,
    onAddFiles: (List<Uri>) -> Unit,
    onRescan: () -> Unit,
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
    onStartWrong: () -> Unit,
    onRemoveWrong: (String) -> Unit,
    onClearWrong: () -> Unit,
    onQuizAddFolder: (Uri) -> Unit,
    onQuizRescan: () -> Unit,
    onQuizRemoveFolder: (String) -> Unit,
    onQuizStartFile: (QuizFile) -> Unit,
    onQuizStartGroup: (List<QuizFile>, String) -> Unit,
    onQuizContinue: (String) -> Unit,
    onQuizDiscard: (String) -> Unit,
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
    var guideOpen by remember { mutableStateOf(false) }
    var wrongOpen by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onImport(uri)
    }
    // 系统对 md 的 mime 报得很乱（text/markdown、text/plain、octet-stream 都有），
    // 按类型过滤会把该有的文件挡在外面，所以放开选，选完按扩展名分。
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) onAddFiles(uris)
    }
    val quizFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onQuizAddFolder(uri)
    }

    val (sections, pinned, loose) = remember(library, docs) {
        val built = buildSections(library, docs)
        Triple(built.sections, built.pinned, built.loose)
    }
    val openSessions = remember(quizSessions) { quizSessions.filter { !it.finished }.sortedByDescending { it.updatedAt } }
    val pagerState = rememberPagerState(initialPage = libraryTab, pageCount = { 2 })
    // 点分段控件 → 翻到对应页；手指滑完 → 把选中的分支写回状态。
    LaunchedEffect(pagerState, libraryTab) {
        if (pagerState.currentPage != libraryTab) {
            runCatching { pagerState.animateScrollToPage(libraryTab) }
        }
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page != libraryTab) onTab(page)
        }
    }
    val quizRootPath = remember { runCatching { Vault.root(context).absolutePath }.getOrDefault("") }

    Column(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
        ) {
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("资料", fontSize = skin.fs(20f), fontWeight = FontWeight.Bold, color = skin.text)
            Spacer(Modifier.weight(1f))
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
            TopIconAction(Icons.Rounded.FolderOpen, "文件放哪里", enabled = true) { guideOpen = true }
        }
        Spacer(Modifier.height(10.dp))
        val pagerFraction = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
            .coerceIn(0f, 1f)
        SegmentedRow(
            options = listOf("阅读", "答题"),
            selected = libraryTab,
            fraction = pagerFraction,
            onSelect = onTab,
        )
        Spacer(Modifier.height(8.dp))
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            beyondViewportPageCount = 1,
            pageSpacing = 0.dp,
        ) { page ->
            if (page == 0) {
                ReadingTab(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp),
                    sections = sections,
                    pinned = pinned,
                    loose = loose,
                    busy = busy,
                    onGuide = { guideOpen = true },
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
                    modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp),
                    library = quizLibrary,
                    busy = quizBusy,
                    sessions = openSessions,
                    wrongBook = wrongBook,
                    onGuide = { guideOpen = true },
                    onStartWrong = onStartWrong,
                    onStartWrongFor = onStartWrongFor,
                    onOpenWrong = { wrongOpen = true },
                    onRemoveFolder = { quizFolderRemoveAsk = it },
                    onContinue = onQuizContinue,
                    onDiscard = onQuizDiscard,
                    onStartFile = onQuizStartFile,
                    onStartGroup = onQuizStartGroup,
                )
            }
        }
    }

    if (wrongOpen) {
        WrongBookSheet(
            book = wrongBook,
            onStart = onStartWrong,
            onRemove = onRemoveWrong,
            onClear = onClearWrong,
            onDismiss = { wrongOpen = false },
        )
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
            onDismiss = { sheetFor = null },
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

    if (guideOpen) {
        VaultGuideSheet(
            quizRootPath = quizRootPath,
            onCopy = {
                clipboard.setText(AnnotatedString(quizRootPath))
                onToast("路径已复制")
            },
            onRescan = {
                guideOpen = false
                onRescan()
                onQuizRescan()
            },
            onDismiss = { guideOpen = false },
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

@Composable
private fun ReadingTab(
    modifier: Modifier,
    sections: List<FolderSection>,
    pinned: List<Entry>,
    loose: List<Entry>,
    busy: Boolean,
    onGuide: () -> Unit,
    onRemoveFolder: (LibraryFolder) -> Unit,
    onClick: (Entry) -> Unit,
    onMore: (Entry) -> Unit,
) {
    val skin = LocalSkin.current
    // 文件夹默认收起：目录栏点开才展开，省得一进来就被整本讲义刷屏。
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    Column(modifier) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (pinned.isNotEmpty()) {
                items(pinned, key = { "pin-${it.key}" }) { entry ->
                    EntryCard(
                        entry = entry,
                        busy = busy,
                        onClick = { onClick(entry) },
                        onMore = { onMore(entry) },
                    )
                }
                item(key = "pin-gap") { Spacer(Modifier.height(2.dp)) }
            }
            sections.forEach { section ->
                val folderKey = section.folder.treeUri.ifBlank { section.folder.folderName }
                val open = expanded[folderKey] == true
                item(key = "folder-$folderKey") {
                    FolderHeader(
                        folder = section.folder,
                        count = section.total,
                        busy = busy && section.folder.vault,
                        open = open,
                        onToggle = { expanded[folderKey] = !open },
                        onOpenGuide = onGuide,
                        onRemove = if (section.folder.vault) null else ({ onRemoveFolder(section.folder) }),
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
                            busy = busy,
                            onClick = { onClick(entry) },
                            onMore = { onMore(entry) },
                        )
                    }
                }
            }
            if (loose.isNotEmpty()) {
                item(key = "loose-header") {
                    Text(
                        "单独添加",
                        fontSize = skin.fs(12f),
                        fontWeight = FontWeight.Medium,
                        color = skin.sub,
                        modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                    )
                }
                items(loose, key = { "l-${it.key}" }) { entry ->
                    EntryCard(
                        entry = entry,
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
    onToggle: () -> Unit,
    onOpenGuide: (() -> Unit)?,
    onRemove: (() -> Unit)?,
) {
    val skin = LocalSkin.current
    val angle by animateFloatAsState(if (open) 90f else 0f, label = "folderChevron")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(skin.radiusChoice))
            .clickable(onClick = onToggle)
            .padding(horizontal = 2.dp, vertical = 6.dp),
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
            .border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, skin.line, shape)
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
    library: QuizLibrary,
    busy: Boolean,
    sessions: List<QuizSession>,
    wrongBook: WrongBook,
    onGuide: () -> Unit,
    onStartWrong: () -> Unit,
    onStartWrongFor: (List<String>, String) -> Unit,
    onOpenWrong: () -> Unit,
    onRemoveFolder: (QuizFolder) -> Unit,
    onContinue: (String) -> Unit,
    onDiscard: (String) -> Unit,
    onStartFile: (QuizFile) -> Unit,
    onStartGroup: (List<QuizFile>, String) -> Unit,
) {
    val skin = LocalSkin.current
    val folders = library.useable
    val grouped = remember(library) {
        folders.associate { folder ->
            folder.treeUri to folder.files
                .groupBy { it.groupKey }
                .toSortedMap()
                .map { (dir, files) -> QuizGroup(folder, dir, files.sortedBy { it.name.lowercase() }) }
        }
    }
    val active = remember(sessions) { sessions.filter { !it.finished } }
    // 和阅读一致：文件夹默认收起，点目录栏展开；展开后子分组可再单独折叠。
    val folderOpen = remember { mutableStateMapOf<String, Boolean>() }
    val groupOpen = remember { mutableStateMapOf<String, Boolean>() }
    Column(modifier) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (wrongBook.total > 0) {
                item(key = "quiz-wrongbook") {
                    WrongBookCard(
                        book = wrongBook,
                        active = active.firstOrNull { it.source == "wrongbook" },
                        onStart = onStartWrong,
                        onManage = onOpenWrong,
                    )
                }
            }
            if (folders.isEmpty() && !busy) {
                item { EmptyVaultHint("答题/ 里还没有 CSV 题库", "点这里看文件放哪里", onGuide) }
            }
            folders.forEach { folder ->
                val folderKey = folder.treeUri.ifBlank { folder.folderName }
                val open = folderOpen[folderKey] == true
                item(key = "qf-$folderKey") {
                    QuizFolderHeader(
                        folder = folder,
                        busy = busy && folder.vault,
                        open = open,
                        onToggle = { folderOpen[folderKey] = !open },
                        onGuide = onGuide,
                        onRemove = if (folder.vault) null else ({ onRemoveFolder(folder) }),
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
                            val groupActive = active.firstOrNull { it.key == "$title::${uris.joinToString("|")}" }
                            val groupWrong = wrongCountFor(wrongBook, uris)
                            val groupKey = "$folderKey|${group.dir}"
                            val childrenOpen = groupOpen[groupKey] ?: true
                            item(key = "qg-$groupKey") {
                                QuizGroupHeader(
                                    group = group,
                                    active = groupActive,
                                    wrong = groupWrong,
                                    open = childrenOpen,
                                    onToggle = { groupOpen[groupKey] = !childrenOpen },
                                    onStart = {
                                        val files = group.files.filter { it.error.isBlank() && it.total > 0 }
                                        onStartGroup(files, title)
                                    },
                                    onWrong = { onStartWrongFor(uris, title) },
                                )
                            }
                            if (childrenOpen) {
                                items(group.files, key = { "qfile-$groupKey|${it.relPath}" }) { file ->
                                    val fileActive = active.firstOrNull { it.key == "${file.title}::${file.uri}" }
                                    QuizFileCard(
                                        file = file,
                                        session = fileActive,
                                        wrong = wrongCountFor(wrongBook, listOf(file.uri)),
                                        onClick = { onStartFile(file) },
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

private fun groupTitle(folder: QuizFolder, group: QuizGroup): String =
    if (group.dir.isBlank()) folder.folderName.substringBefore(" ·").ifBlank { "题库" }
    else group.dir.substringAfterLast('/')

@Composable
private fun WrongBookCard(
    book: WrongBook,
    active: QuizSession?,
    onStart: () -> Unit,
    onManage: () -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    val ratio = if (active != null && active.total > 0) active.answered.toFloat() / active.total else 0f
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (active != null) skin.accentSoft else skin.surface, shape)
            .border(
                when {
                    active != null -> 1.2.dp
                    skin.borderWidth > 0.dp -> skin.borderWidth
                    else -> 0.5.dp
                },
                if (active != null) skin.accent.copy(alpha = 0.55f) else skin.line,
                shape,
            )
            .clip(shape)
            .clickable(onClick = onManage)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 10.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(skin.ui(28f))
                    .background(skin.wrongSoft, RoundedCornerShape(7.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "${book.total}",
                    fontSize = skin.fs(12f),
                    fontWeight = FontWeight.Bold,
                    color = skin.wrong,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "错题本",
                    fontSize = skin.bodySize,
                    fontWeight = FontWeight.Medium,
                    color = skin.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        append("${book.total} 题")
                        if (book.sources > 0) append(" · 来自 ${book.sources} 份题库")
                        if (active != null) append(" · 已答 ${active.answered} / ${active.total}")
                        else append(" · 点开整理")
                    },
                    fontSize = skin.fs(11.5f),
                    color = skin.sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(skin.accent)
                    .clickable(onClick = onStart)
                    .padding(horizontal = 13.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (active != null) "继续" else "刷错题",
                    fontSize = skin.fs(12.5f),
                    fontWeight = FontWeight.Medium,
                    color = skin.onAccent,
                    maxLines = 1,
                )
            }
        }
        if (active != null) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(skin.line.copy(alpha = 0.6f))) {
                Box(
                    Modifier
                        .fillMaxWidth(ratio.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(skin.accent)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WrongBookSheet(
    book: WrongBook,
    onStart: () -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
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
        Column(
            Modifier
                .fillMaxHeight(0.86f)
                .padding(horizontal = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("错题本", fontSize = skin.stepTitleSize * 0.9f, fontWeight = FontWeight.Bold, color = skin.text)
                Spacer(Modifier.width(8.dp))
                Text("${book.total} 题", fontSize = skin.fs(11.5f), color = skin.sub)
                Spacer(Modifier.weight(1f))
                if (book.total > 0) {
                    Text(
                        "清空",
                        fontSize = skin.fs(12.5f),
                        color = skin.sub,
                        modifier = Modifier
                            .clip(RoundedCornerShape(100.dp))
                            .clickable(onClick = onClear)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(100.dp))
                            .background(skin.accent)
                            .clickable {
                                onStart()
                                onDismiss()
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "刷错题",
                            fontSize = skin.fs(12.5f),
                            fontWeight = FontWeight.Medium,
                            color = skin.onAccent,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (book.total == 0) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("没有错题", fontSize = skin.smallSize, color = skin.sub)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(book.ordered, key = { it.key }) { entry ->
                        WrongBookRow(entry = entry, onRemove = { onRemove(entry.key) })
                    }
                }
            }
        }
    }
}

@Composable
private fun WrongBookRow(entry: WrongEntry, onRemove: () -> Unit) {
    val skin = LocalSkin.current
    val q = entry.question
    val shape = RoundedCornerShape(skin.radiusBlock)
    Row(
        Modifier
            .fillMaxWidth()
            .background(skin.surface, shape)
            .border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, skin.line, shape)
            .padding(start = 12.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = inlineMarkdown(q.stem, skin),
                fontSize = skin.smallSize,
                lineHeight = skin.fs(20f),
                color = skin.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = buildString {
                    append(q.type.label)
                    if (q.type != com.voyarina.caliedu.core.QuizType.ESSAY) {
                        append(" · 答案 ").append(answerText(q))
                    }
                    if (entry.from.isNotBlank()) append(" · ").append(entry.from)
                    if (entry.wrongCount > 1) append(" · 错 ").append(entry.wrongCount).append(" 次")
                },
                fontSize = skin.fs(10.5f),
                color = skin.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier
                .size(skin.ui(32f))
                .clip(CircleShape)
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "移出错题本",
                tint = skin.sub,
                modifier = Modifier.size(skin.ui(17f)),
            )
        }
    }
}

@Composable
private fun QuizFolderHeader(
    folder: QuizFolder,
    busy: Boolean,
    open: Boolean,
    onToggle: () -> Unit,
    onGuide: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val skin = LocalSkin.current
    val angle by animateFloatAsState(if (open) 90f else 0f, label = "quizFolderChevron")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(skin.radiusChoice))
            .clickable(onClick = onToggle)
            .padding(horizontal = 2.dp, vertical = 6.dp),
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
    active: QuizSession?,
    wrong: Int,
    open: Boolean,
    onToggle: () -> Unit,
    onStart: () -> Unit,
    onWrong: () -> Unit,
) {
    val skin = LocalSkin.current
    val canStart = group.files.any { it.error.isBlank() && it.total > 0 }
    val acting = active != null
    val shape = RoundedCornerShape(skin.radiusChoice)
    val ratio = if (active != null && active.total > 0) active.answered.toFloat() / active.total else 0f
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
                if (active != null) "${active.answered}/${active.total} 题" else "${group.total} 题",
                fontSize = skin.fs(11f),
                color = skin.sub,
            )
            if (canStart) {
                Spacer(Modifier.width(8.dp))
                if (wrong > 0) {
                    SplitActionPill(
                        wrongLabel = "错题 $wrong",
                        primaryLabel = "刷整组",
                        height = 26f,
                        onWrong = onWrong,
                        onPrimary = onStart,
                    )
                } else {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(100.dp))
                            .background(skin.accentSoft)
                            .clickable(onClick = onStart)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "刷整组",
                            fontSize = skin.fs(11.5f),
                            fontWeight = FontWeight.Medium,
                            color = skin.accentDeep,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        if (acting) {
            Box(Modifier.fillMaxWidth().height(2.5.dp).background(skin.line.copy(alpha = 0.6f))) {
                Box(
                    Modifier
                        .fillMaxWidth(ratio.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(skin.accent)
                )
            }
        }
    }
}

@Composable
private fun SplitActionPill(
    wrongLabel: String,
    primaryLabel: String?,
    height: Float,
    onWrong: () -> Unit,
    onPrimary: () -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(100.dp)
    Row(
        Modifier
            .height(skin.ui(height))
            .clip(shape)
            .background(skin.accentSoft)
            .border(0.5.dp, skin.accent.copy(alpha = 0.35f), shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .clickable(onClick = onWrong)
                .padding(horizontal = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                wrongLabel,
                fontSize = skin.fs(11f),
                fontWeight = FontWeight.Medium,
                color = skin.accentDeep,
                maxLines = 1,
            )
        }
        Box(Modifier.width(1.dp).height(skin.ui(height * 0.55f)).background(skin.accent.copy(alpha = 0.3f)))
        if (primaryLabel != null) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .background(skin.accent)
                    .clickable(onClick = onPrimary)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    primaryLabel,
                    fontSize = skin.fs(11f),
                    fontWeight = FontWeight.Medium,
                    color = skin.onAccent,
                    maxLines = 1,
                )
            }
        } else {
            Box(
                Modifier
                    .fillMaxHeight()
                    .background(skin.accent)
                    .clickable(onClick = onPrimary)
                    .padding(horizontal = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = "开始刷题",
                    tint = skin.onAccent,
                    modifier = Modifier.size(skin.ui(16f)),
                )
            }
        }
    }
}

@Composable
private fun QuizFileCard(
    file: QuizFile,
    session: QuizSession?,
    wrong: Int,
    onClick: () -> Unit,
    onWrong: () -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    val broken = file.error.isNotBlank() || file.total == 0
    val active = session != null && !broken
    val ratio = if (session != null && session.total > 0) session.answered.toFloat() / session.total else 0f
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (active) skin.accentSoft else skin.surface, shape)
            .border(
                when {
                    active -> 1.2.dp
                    skin.borderWidth > 0.dp -> skin.borderWidth
                    else -> 0.75.dp
                },
                if (active) skin.accent.copy(alpha = 0.55f) else skin.line,
                shape,
            )
            .clip(shape)
            .clickable(enabled = !broken, onClick = onClick)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 11.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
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
                    session != null -> "${session.answered}/${session.total} 题"
                    else -> "${file.total} 题"
                },
                fontSize = skin.fs(11.5f),
                color = if (broken) skin.wrong else skin.sub,
                maxLines = 1,
            )
            if (!broken) {
                Spacer(Modifier.width(8.dp))
                if (wrong > 0) {
                    SplitActionPill(
                        wrongLabel = "错题 $wrong",
                        primaryLabel = null,
                        height = 30f,
                        onWrong = onWrong,
                        onPrimary = onClick,
                    )
                } else {
                    Box(
                        Modifier
                            .size(skin.ui(30f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = "开始刷题",
                            tint = skin.accent,
                            modifier = Modifier.size(skin.ui(20f)),
                        )
                    }
                }
            }
        }
        if (active && session != null) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(skin.line.copy(alpha = 0.6f))) {
                Box(
                    Modifier
                        .fillMaxWidth(ratio.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(skin.accent)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultGuideSheet(
    quizRootPath: String,
    onCopy: () -> Unit,
    onRescan: () -> Unit,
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
        Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 28.dp)) {
            Text("文件放这里", fontSize = skin.bodySize, fontWeight = FontWeight.Medium, color = skin.text)
            Spacer(Modifier.height(12.dp))
            val box = RoundedCornerShape(skin.radiusBlock)
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(skin.codeBg, box)
                    .border(0.5.dp, skin.line, box)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text("CaliEdu/", fontSize = skin.smallSize, fontWeight = FontWeight.Medium, color = skin.text, fontFamily = FontFamily.Monospace)
                GuideRow("├─ 阅读/", "md · txt · tex")
                GuideRow("└─ 答题/", "csv 题库，可按科目建子文件夹")
            }
            Spacer(Modifier.height(10.dp))
            Text(
                quizRootPath,
                fontSize = skin.fs(11f),
                lineHeight = skin.fs(17f),
                color = skin.sub,
                fontFamily = FontFamily.Monospace,
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .background(skin.accent, RoundedCornerShape(100.dp))
                        .clickable(onClick = onCopy)
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                ) {
                    Text("复制路径", fontSize = skin.smallSize, color = skin.onAccent)
                }
                Box(
                    Modifier
                        .background(skin.codeBg, RoundedCornerShape(100.dp))
                        .clickable(onClick = onRescan)
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                ) {
                    Text("重新扫描", fontSize = skin.smallSize, color = skin.accentDeep)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "用数据线连电脑，打开上面的目录直接放文件；或者在文件管理器里进入 Android/data/com.voyarina.caliedu/files/CaliEdu/。详细表头写法见目录里的 使用说明.txt。",
                fontSize = skin.fs(11.5f),
                lineHeight = skin.fs(19f),
                color = skin.sub,
            )
        }
    }
}

@Composable
private fun GuideRow(path: String, hint: String) {
    val skin = LocalSkin.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(path, fontSize = skin.smallSize, color = skin.accentDeep, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.width(10.dp))
        Text(hint, fontSize = skin.fs(11.5f), color = skin.sub)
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
    busy: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    val doc = entry.doc
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(skin.surface, shape)
            .border(if (skin.borderWidth > 0.dp) skin.borderWidth else 1.dp, skin.line, shape)
            .combinedClickable(
                onClickLabel = null,
                role = Role.Button,
                onClick = { if (!busy) onClick() },
                onLongClick = { if (!busy) onMore() },
            )
            .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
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
                        .size(skin.ui(34f))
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

        Spacer(Modifier.height(5.dp))
        Text(
            text = subtitleOf(entry),
            fontSize = skin.fs(11.5f),
            color = skin.sub,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 39.dp, end = 8.dp),
        )

        if (doc != null) {
            Spacer(Modifier.height(9.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 39.dp, end = 8.dp)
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

private fun formatSize(bytes: Long): String = when {
    bytes <= 0L -> "—"
    bytes >= 1L * 1024 * 1024 -> "%.1f MB".format(bytes / 1024f / 1024f)
    else -> "%.0f KB".format(bytes / 1024f)
}

private fun formatTime(millis: Long): String {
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
