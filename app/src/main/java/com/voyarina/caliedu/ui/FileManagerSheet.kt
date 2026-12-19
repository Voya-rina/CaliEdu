package com.voyarina.caliedu.ui

import android.content.Context
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.voyarina.caliedu.data.PdfLibrary
import com.voyarina.caliedu.data.QuizLibrary
import com.voyarina.caliedu.data.Vault
import java.io.File

/** 文件管理里的一次删除目标：本机 CaliEdu 目录里的真实文件，或导入文件夹里的 SAF 文档。 */
sealed interface ManagedFileTarget {
    val name: String
    val location: String

    data class Vault(override val name: String, val path: String, override val location: String) : ManagedFileTarget
    data class Imported(override val name: String, val uri: String, override val location: String) : ManagedFileTarget
}

data class ManagedFile(
    val name: String,
    val size: Long,
    val modified: Long,
    val target: ManagedFileTarget,
    /** 被「移出列表」藏起来了，文件还在磁盘上；可以点导入放回资料/题库列表。 */
    val hidden: Boolean = false,
)

data class ManagedFolder(
    val name: String,
    val path: String,
    val folders: List<ManagedFolder>,
    val files: List<ManagedFile>,
)

private class FolderBuilder(val name: String, val path: String) {
    private val dirs = linkedMapOf<String, FolderBuilder>()
    private val files = mutableListOf<ManagedFile>()

    fun add(segments: List<String>, file: ManagedFile) {
        if (segments.isEmpty()) {
            files += file
            return
        }
        val dir = segments.first()
        val child = dirs.getOrPut(dir) { FolderBuilder(dir, joinPath(path, dir)) }
        child.add(segments.drop(1), file)
    }

    fun build(): ManagedFolder = ManagedFolder(
        name = name,
        path = path,
        folders = dirs.values.map { it.build() }.sortedBy { it.name.lowercase() },
        files = files.sortedBy { it.name.lowercase() },
    )
}

private fun joinPath(base: String, name: String): String = when {
    base.isBlank() -> name
    base.endsWith("\\") || base.endsWith("/") -> base + name
    else -> "$base\\$name"
}

internal fun managedFileCount(folders: List<ManagedFolder>): Int =
    folders.sumOf { it.files.size + managedFileCount(it.folders) }

/**
 * 按真实路径把文件归类成多级目录：
 * 本机 CaliEdu/阅读、CaliEdu/答题（含子目录），再加上用户用 SAF 导入的资料/题库文件夹。
 */
internal fun buildManagedFileTree(context: Context, library: PdfLibrary, quizLibrary: QuizLibrary): List<ManagedFolder> {
    val roots = mutableListOf<ManagedFolder>()
    val vaultRootPath = runCatching { Vault.root(context).canonicalPath }.getOrNull().orEmpty()

    fun targetFor(name: String, uri: String, location: String): ManagedFileTarget {
        if (uri.startsWith("file://")) {
            val path = runCatching { File(Uri.parse(uri).path.orEmpty()).canonicalPath }.getOrNull().orEmpty()
            if (path.isNotBlank() && (vaultRootPath.isBlank() || path.startsWith(vaultRootPath))) {
                return ManagedFileTarget.Vault(name, path, location)
            }
        }
        return ManagedFileTarget.Imported(name, uri, location)
    }

    // 本机两个目录：目录本身即使空着也留着，方便知道东西该放哪
    val readingDir = runCatching { Vault.readingDir(context) }.getOrNull()
    val quizDir = runCatching { Vault.quizDir(context) }.getOrNull()
    val readingBuilder = FolderBuilder(
        Vault.READING_DIR,
        readingDir?.let { runCatching { Vault.prettyPath(it) }.getOrDefault(it.absolutePath) } ?: Vault.READING_DIR,
    )
    val quizBuilder = FolderBuilder(
        Vault.QUIZ_DIR,
        quizDir?.let { runCatching { Vault.prettyPath(it) }.getOrDefault(it.absolutePath) } ?: Vault.QUIZ_DIR,
    )
    runCatching { Vault.listFiles(context) }.getOrDefault(emptyList()).forEach { info ->
        val parts = info.relPath.split('/')
        if (parts.size < 2) return@forEach
        val name = parts.last()
        val uri = runCatching { Uri.fromFile(File(info.path)).toString() }.getOrDefault("")
        val hidden = when (parts.first()) {
            Vault.READING_DIR -> uri.isNotBlank() && uri in library.hidden
            Vault.QUIZ_DIR -> uri.isNotBlank() && uri in quizLibrary.hidden
            else -> false
        }
        val file = ManagedFile(
            name = name,
            size = info.size,
            modified = info.modified,
            target = ManagedFileTarget.Vault(
                name = name,
                path = info.path,
                location = runCatching { Vault.prettyPath(File(info.path)) }.getOrDefault(info.path),
            ),
            hidden = hidden,
        )
        when (parts.first()) {
            Vault.READING_DIR -> readingBuilder.add(parts.drop(1).dropLast(1), file)
            Vault.QUIZ_DIR -> quizBuilder.add(parts.drop(1).dropLast(1), file)
        }
    }
    roots += readingBuilder.build()
    roots += quizBuilder.build()

    // 导入的资料文件夹
    library.allFolders.filterNot { it.vault }.forEach { folder ->
        val baseName = folder.folderName.ifBlank { "导入的资料文件夹" }
        val basePath = folder.folderPath.ifBlank { folder.folderName }.trimEnd('\\', '/')
        val builder = FolderBuilder(baseName, basePath)
        folder.items.forEach { item ->
            val segs = item.relPath.ifBlank { item.name }.split('/')
            val name = item.name.ifBlank { segs.last() }
            val location = joinPath(builder.path, segs.joinToString("\\"))
            val file = ManagedFile(
                name = name,
                size = item.size,
                modified = item.modified,
                target = targetFor(name, item.uri, location),
                hidden = item.uri in library.hidden,
            )
            builder.add(segs.dropLast(1), file)
        }
        roots += builder.build()
    }

    // 导入的题库文件夹
    quizLibrary.folders.filterNot { it.vault }.forEach { folder ->
        val baseName = folder.folderName.ifBlank { "导入的题库文件夹" }
        val basePath = folder.folderPath.ifBlank { folder.folderName }.trimEnd('\\', '/')
        val builder = FolderBuilder(baseName, basePath)
        folder.files.forEach { qf ->
            val segs = qf.relPath.ifBlank { qf.name }.split('/')
            val name = qf.name.ifBlank { segs.last() }
            val location = joinPath(builder.path, segs.joinToString("\\"))
            val file = ManagedFile(
                name = name,
                size = qf.size,
                modified = qf.modified,
                target = targetFor(name, qf.uri, location),
                hidden = qf.uri in quizLibrary.hidden,
            )
            builder.add(segs.dropLast(1), file)
        }
        roots += builder.build()
    }

    // 单独挑进来的文件没有目录归属，归成一类
    if (library.extraItems.isNotEmpty()) {
        val builder = FolderBuilder("单独选择的文件", "未归入文件夹")
        library.extraItems.forEach { item ->
            val target = if (item.uri.startsWith("file://")) {
                val abs = runCatching { File(Uri.parse(item.uri).path.orEmpty()).absolutePath }.getOrDefault(item.uri)
                ManagedFileTarget.Vault(item.name, abs, runCatching { Vault.prettyPath(File(abs)) }.getOrDefault(abs))
            } else {
                ManagedFileTarget.Imported(item.name, item.uri, "单独选择的文件（${item.name}）")
            }
            builder.add(emptyList(), ManagedFile(item.name, item.size, item.modified, target, hidden = item.uri in library.hidden))
        }
        roots += builder.build()
    }

    return roots
}

private enum class FileSortField(val label: String) {
    NAME("名称"),
    DATE("日期"),
    SIZE("大小"),
}

private fun folderModified(folder: ManagedFolder): Long = maxOf(
    folder.files.maxOfOrNull { it.modified } ?: 0L,
    folder.folders.maxOfOrNull { folderModified(it) } ?: 0L,
)

private fun folderSize(folder: ManagedFolder): Long =
    folder.files.sumOf { it.size } + folder.folders.sumOf { folderSize(it) }

private fun sortManagedTree(folders: List<ManagedFolder>, field: FileSortField, ascending: Boolean): List<ManagedFolder> {
    val folderCmp: Comparator<ManagedFolder> = when (field) {
        FileSortField.NAME -> compareBy<ManagedFolder> { it.name.lowercase() }
        FileSortField.DATE -> compareBy<ManagedFolder> { folderModified(it) }
        FileSortField.SIZE -> compareBy<ManagedFolder> { folderSize(it) }
    }
    val fileCmp: Comparator<ManagedFile> = when (field) {
        FileSortField.NAME -> compareBy<ManagedFile> { it.name.lowercase() }
        FileSortField.DATE -> compareBy<ManagedFile> { it.modified }
        FileSortField.SIZE -> compareBy<ManagedFile> { it.size }
    }
    val fc = if (ascending) folderCmp else folderCmp.reversed()
    val flc = if (ascending) fileCmp else fileCmp.reversed()
    return folders.sortedWith(fc).map { folder ->
        folder.copy(
            folders = sortManagedTree(folder.folders, field, ascending),
            files = folder.files.sortedWith(flc),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VaultFileManagerSheet(
    roots: List<ManagedFolder>,
    rootPath: String,
    onCopy: () -> Unit,
    onRescan: () -> Unit,
    onDelete: (ManagedFileTarget) -> Unit,
    onImport: (ManagedFileTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    val skin = LocalSkin.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var trail by remember { mutableStateOf(listOf<String>()) }
    var treeMode by remember { mutableStateOf(false) }
    var sortField by remember { mutableStateOf(FileSortField.NAME) }
    var sortAscending by remember { mutableStateOf(true) }
    var sortOpen by remember { mutableStateOf(false) }
    var collapsed by remember { mutableStateOf(setOf<String>()) }

    // 只展开到状态栏下沿，别把系统状态栏/任务栏盖住
    val density = LocalDensity.current
    val topInset = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val sheetHeight = (LocalConfiguration.current.screenHeightDp.dp - topInset - 36.dp).coerceAtLeast(300.dp)

    val sortedRoots = remember(roots, sortField, sortAscending) { sortManagedTree(roots, sortField, sortAscending) }
    fun resolveTrail(names: List<String>): List<ManagedFolder> {
        val out = mutableListOf<ManagedFolder>()
        var pool = sortedRoots
        for (name in names) {
            val hit = pool.firstOrNull { it.name == name } ?: break
            out += hit
            pool = hit.folders
        }
        return out
    }
    val crumbs = remember(sortedRoots, trail) { resolveTrail(trail) }
    val total = remember(roots) { managedFileCount(roots) }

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
        Column(
            Modifier
                .fillMaxWidth()
                .height(sheetHeight)
                .padding(horizontal = 22.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "文件管理",
                    fontSize = skin.bodySize,
                    fontWeight = FontWeight.Medium,
                    color = skin.text,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "$total 个文件",
                    fontSize = skin.fs(12f),
                    color = skin.sub,
                )
                Spacer(Modifier.weight(1f))
                HeaderPill("复制路径", background = skin.codeBg, foreground = skin.accentDeep, onClick = onCopy)
                Spacer(Modifier.width(8.dp))
                HeaderPill("刷新", background = skin.accent, foreground = skin.onAccent, onClick = onRescan)
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (treeMode) {
                    Text(
                        "全部目录",
                        fontSize = skin.fs(12.5f),
                        fontWeight = FontWeight.Medium,
                        color = skin.text,
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                } else {
                    Row(
                        Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CrumbText("全部", selected = crumbs.isEmpty()) { trail = emptyList() }
                        crumbs.forEachIndexed { index, folder ->
                            Text("  ›  ", fontSize = skin.fs(12f), color = skin.sub)
                            CrumbText(folder.name, selected = index == crumbs.lastIndex) {
                                trail = crumbs.take(index + 1).map { it.name }
                            }
                        }
                    }
                }
                Box {
                    FileToolButton(Icons.Rounded.Sort, "排序方式") { sortOpen = true }
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }, containerColor = skin.surface) {
                        Text(
                            "排序方式",
                            fontSize = skin.fs(11f),
                            color = skin.sub,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                        FileSortField.entries.forEach { field ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        field.label,
                                        fontSize = skin.fs(13f),
                                        color = if (field == sortField) skin.accentDeep else skin.text,
                                    )
                                },
                                trailingIcon = {
                                    if (field == sortField) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = skin.accent, modifier = Modifier.size(skin.ui(16f)))
                                    }
                                },
                                onClick = { sortField = field },
                            )
                        }
                        HorizontalDivider(color = skin.line, modifier = Modifier.padding(vertical = 4.dp))
                        listOf(true to "正向", false to "逆向").forEach { (asc, label) ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        label,
                                        fontSize = skin.fs(13f),
                                        color = if (asc == sortAscending) skin.accentDeep else skin.text,
                                    )
                                },
                                trailingIcon = {
                                    if (asc == sortAscending) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = skin.accent, modifier = Modifier.size(skin.ui(16f)))
                                    }
                                },
                                onClick = { sortAscending = asc },
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                FileToolButton(
                    icon = if (treeMode) Icons.Rounded.FolderOpen else Icons.Rounded.AccountTree,
                    description = if (treeMode) "切换为文件夹视图" else "切换为目录视图",
                ) { treeMode = !treeMode }
            }
            Spacer(Modifier.height(10.dp))
            AnimatedContent(
                targetState = treeMode,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    val enter = slideInHorizontally(tween(260)) { if (targetState) it / 8 else -it / 8 } + fadeIn(tween(200))
                    val exit = slideOutHorizontally(tween(220)) { if (targetState) -it / 10 else it / 10 } + fadeOut(tween(140))
                    enter.togetherWith(exit)
                },
                label = "fileManagerMode",
            ) { isTree ->
                if (isTree) {
                    val treeListState = rememberLazyListState()
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = treeListState,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (sortedRoots.isEmpty()) {
                            item {
                                Text(
                                    "还没有文件",
                                    fontSize = skin.fs(12f),
                                    color = skin.sub,
                                    modifier = Modifier.padding(vertical = 18.dp),
                                )
                            }
                        }
                        itemsIndexed(
                            sortedRoots,
                            key = { index, folder -> "root:$index:${folder.name}|${folder.path}" },
                        ) { index, folder ->
                            val rootKey = "root:$index:${folder.name}|${folder.path}"
                            TreeFolderBlock(
                                folder = folder,
                                nodeKey = rootKey,
                                depth = 0,
                                collapsed = collapsed,
                                onToggle = { keyValue ->
                                    collapsed = if (keyValue in collapsed) collapsed - keyValue else collapsed + keyValue
                                },
                                onDelete = onDelete,
                                onImport = onImport,
                            )
                        }
                        item(key = "footer") { FileManagerFooter(rootPath) }
                    }
                } else {
                    AnimatedContent(
                        targetState = trail,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            val deeper = targetState.size > initialState.size
                            if (deeper) {
                                (slideInHorizontally(tween(280)) { it / 3 } + fadeIn(tween(200)))
                                    .togetherWith(slideOutHorizontally(tween(240)) { -it / 4 } + fadeOut(tween(140)))
                            } else {
                                (slideInHorizontally(tween(280)) { -it / 3 } + fadeIn(tween(200)))
                                    .togetherWith(slideOutHorizontally(tween(240)) { it / 4 } + fadeOut(tween(140)))
                            }
                        },
                        label = "fileExplorer",
                    ) { trailState ->
                        val path = resolveTrail(trailState)
                        val current = path.lastOrNull()
                        val subFolders = current?.folders ?: sortedRoots
                        val subFiles = current?.files.orEmpty()
                        val pageListState = rememberLazyListState()
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            state = pageListState,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (subFolders.isEmpty() && subFiles.isEmpty()) {
                                item {
                                    Text(
                                        "这个文件夹里还没有文件",
                                        fontSize = skin.fs(12f),
                                        color = skin.sub,
                                        modifier = Modifier.padding(vertical = 18.dp),
                                    )
                                }
                            }
                            items(subFolders, key = { "d-${it.path}|${it.name}" }) { folder ->
                                ManagedFolderRow(folder, depth = 0, expanded = null) {
                                    trail = path.map { it.name } + folder.name
                                }
                            }
                            items(subFiles, key = { "f-${it.target.location}|${it.name}" }) { file ->
                                ManagedFileRow(file, depth = 0, onDelete = { onDelete(file.target) }, onImport = { onImport(file.target) })
                            }
                            item(key = "footer") { FileManagerFooter(rootPath) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TreeFolderBlock(
    folder: ManagedFolder,
    nodeKey: String,
    depth: Int,
    collapsed: Set<String>,
    onToggle: (String) -> Unit,
    onDelete: (ManagedFileTarget) -> Unit,
    onImport: (ManagedFileTarget) -> Unit,
) {
    val expanded = nodeKey !in collapsed
    val hasChildren = folder.folders.isNotEmpty() || folder.files.isNotEmpty()
    Column(Modifier.fillMaxWidth()) {
        ManagedFolderRow(
            folder = folder,
            depth = depth,
            expanded = if (hasChildren) expanded else null,
            onClick = { if (hasChildren) onToggle(nodeKey) },
        )
        AnimatedVisibility(
            visible = expanded && hasChildren,
            enter = expandVertically(animationSpec = tween(240)) + fadeIn(tween(180)),
            exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(tween(120)),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(top = 5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                folder.folders.forEachIndexed { index, child ->
                    val childKey = "$nodeKey/$index:${child.name}"
                    key(childKey) {
                        TreeFolderBlock(
                            folder = child,
                            nodeKey = childKey,
                            depth = depth + 1,
                            collapsed = collapsed,
                            onToggle = onToggle,
                            onDelete = onDelete,
                            onImport = onImport,
                        )
                    }
                }
                folder.files.forEachIndexed { index, file ->
                    key("$nodeKey|f$index:${file.name}") {
                        ManagedFileRow(file, depth = depth + 1, onDelete = { onDelete(file.target) }, onImport = { onImport(file.target) })
                    }
                }
            }
        }
    }
}

@Composable
private fun FileManagerFooter(rootPath: String) {
    val skin = LocalSkin.current
    Column(Modifier.padding(top = 10.dp, bottom = 12.dp)) {
        Text(
            "路径：$rootPath",
            fontSize = skin.fs(10.5f),
            lineHeight = skin.fs(15f),
            color = skin.sub,
            fontFamily = FontFamily.Monospace,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "这里按路径列出 CaliEdu 自己目录和导入文件夹里的真实文件；删掉就找不回来了。导入的文件夹如果系统不给写权限，会提示去文件管理器里处理。",
            fontSize = skin.fs(11f),
            lineHeight = skin.fs(17f),
            color = skin.sub,
        )
    }
}

@Composable
private fun HeaderPill(label: String, background: Color, foreground: Color, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Box(
        Modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(100.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = skin.fs(12.5f),
            fontWeight = FontWeight.Medium,
            color = foreground,
            maxLines = 1,
        )
    }
}

@Composable
private fun FileToolButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Box(
        Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(skin.codeBg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = skin.accentDeep,
            modifier = Modifier.size(skin.ui(21f)),
        )
    }
}

@Composable
private fun CrumbText(label: String, selected: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Text(
        label,
        fontSize = skin.fs(12.5f),
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color = if (selected) skin.text else skin.accentDeep,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(100.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun ManagedFolderRow(
    folder: ManagedFolder,
    depth: Int,
    expanded: Boolean?,
    onClick: () -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    val angle by animateFloatAsState(
        targetValue = if (expanded == true) 90f else 0f,
        animationSpec = tween(220),
        label = "fileFolderAngle",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = (depth * 18).dp)
            .clip(shape)
            .background(skin.surface, shape)
            .border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, skin.line, shape)
            .clickable(onClick = onClick)
            .padding(start = 11.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(32.dp).background(skin.accentSoft, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = skin.accent,
                modifier = Modifier.size(skin.ui(17f)),
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                folder.name,
                fontSize = skin.fs(13f),
                fontWeight = FontWeight.Medium,
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (depth == 0 && folder.path.isNotBlank()) {
                Text(
                    folder.path,
                    fontSize = skin.fs(10.5f),
                    color = skin.sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            "${folder.files.size + managedFileCount(folder.folders)} 个文件",
            fontSize = skin.fs(11f),
            color = skin.sub,
        )
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = skin.sub,
            modifier = Modifier
                .size(skin.ui(19f))
                .then(
                    if (expanded != null) Modifier.rotate(angle) else Modifier
                ),
        )
    }
}

@Composable
private fun ManagedFileRow(
    file: ManagedFile,
    depth: Int,
    onDelete: () -> Unit,
    onImport: () -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    val name = file.name
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = (depth * 18).dp)
            .clip(shape)
            .background(if (file.hidden) skin.accentSoft.copy(alpha = 0.55f) else skin.surface, shape)
            .padding(start = 11.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when {
                name.endsWith(".csv", ignoreCase = true) -> Icons.Rounded.CheckCircle
                name.endsWith(".md", ignoreCase = true) || name.endsWith(".markdown", ignoreCase = true) -> Icons.Rounded.AutoStories
                else -> Icons.AutoMirrored.Rounded.Article
            },
            contentDescription = null,
            tint = skin.accent,
            modifier = Modifier.size(skin.ui(18f)),
        )
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name,
                fontSize = skin.fs(13f),
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    append(formatSize(file.size))
                    append(" · ")
                    append(formatTime(file.modified))
                    if (file.target is ManagedFileTarget.Imported) append(" · 导入文件夹")
                    if (file.hidden) append(" · 已移出列表")
                },
                fontSize = skin.fs(11f),
                color = if (file.hidden) skin.accentDeep else skin.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (file.hidden) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(skin.accent)
                    .clickable(onClick = onImport)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "导入",
                    fontSize = skin.fs(11.5f),
                    fontWeight = FontWeight.Medium,
                    color = skin.onAccent,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(4.dp))
        }
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "删除文件",
                tint = skin.wrong,
                modifier = Modifier.size(skin.ui(20f)),
            )
        }
    }
}
