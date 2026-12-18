package com.voyarina.caliedu.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
        val file = ManagedFile(
            name = name,
            size = info.size,
            modified = info.modified,
            target = ManagedFileTarget.Vault(
                name = name,
                path = info.path,
                location = runCatching { Vault.prettyPath(File(info.path)) }.getOrDefault(info.path),
            ),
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
            builder.add(emptyList(), ManagedFile(item.name, item.size, item.modified, target))
        }
        roots += builder.build()
    }

    return roots
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VaultFileManagerSheet(
    roots: List<ManagedFolder>,
    rootPath: String,
    onCopy: () -> Unit,
    onRescan: () -> Unit,
    onDelete: (ManagedFileTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    val skin = LocalSkin.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var trail by remember { mutableStateOf(listOf<String>()) }
    val crumbs = remember(roots, trail) {
        val out = mutableListOf<ManagedFolder>()
        var pool = roots
        for (name in trail) {
            val hit = pool.firstOrNull { it.name == name } ?: break
            out += hit
            pool = hit.folders
        }
        out
    }
    val current = crumbs.lastOrNull()
    val folders = current?.folders ?: roots
    val files = current?.files.orEmpty()
    val listState = rememberLazyListState()
    val total by remember(roots) { androidx.compose.runtime.derivedStateOf { managedFileCount(roots) } }
    LaunchedEffect(crumbs.size, current?.name) { listState.scrollToItem(0) }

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
                .fillMaxHeight()
                .padding(horizontal = 22.dp)
                .padding(bottom = 18.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        "文件管理",
                        fontSize = skin.bodySize,
                        fontWeight = FontWeight.Medium,
                        color = skin.text,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "$total 个文件",
                        fontSize = skin.fs(11.5f),
                        color = skin.sub,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HeaderPill("重新扫描", background = skin.codeBg, foreground = skin.accentDeep, onClick = onRescan)
                    HeaderPill("复制路径", background = skin.accent, foreground = skin.onAccent, onClick = onCopy)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                rootPath,
                fontSize = skin.fs(10.5f),
                lineHeight = skin.fs(15f),
                color = skin.sub,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CrumbText("全部", selected = crumbs.isEmpty()) { trail = emptyList() }
                crumbs.forEachIndexed { index, folder ->
                    Text("  ›  ", fontSize = skin.fs(11.5f), color = skin.sub)
                    CrumbText(folder.name, selected = index == crumbs.lastIndex) {
                        trail = crumbs.take(index + 1).map { it.name }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (folders.isEmpty() && files.isEmpty()) {
                    item {
                        Text(
                            "这个文件夹里还没有文件",
                            fontSize = skin.fs(12f),
                            color = skin.sub,
                            modifier = Modifier.padding(vertical = 18.dp),
                        )
                    }
                }
                items(folders, key = { "d-${it.name}-${it.path}" }) { folder ->
                    ManagedFolderRow(folder) {
                        trail = crumbs.map { it.name } + folder.name
                    }
                }
                items(files, key = { "f-${it.target.location}-${it.name}" }) { file ->
                    ManagedFileRow(file) { onDelete(file.target) }
                }
                item {
                    Text(
                        "这里按路径列出 CaliEdu 自己目录和导入文件夹里的真实文件；删掉就找不回来了。导入的文件夹如果系统不给写权限，会提示去文件管理器里处理。",
                        fontSize = skin.fs(11f),
                        lineHeight = skin.fs(17f),
                        color = skin.sub,
                        modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderPill(label: String, background: Color, foreground: Color, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Text(
        label,
        fontSize = skin.fs(11f),
        color = foreground,
        modifier = Modifier
            .clip(RoundedCornerShape(100.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp),
    )
}

@Composable
private fun CrumbText(label: String, selected: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Text(
        label,
        fontSize = skin.fs(11.5f),
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color = if (selected) skin.text else skin.accentDeep,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(100.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
    )
}

@Composable
private fun ManagedFolderRow(folder: ManagedFolder, onClick: () -> Unit) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(skin.surface, shape)
            .border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, skin.line, shape)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(30.dp).background(skin.accentSoft, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = skin.accent,
                modifier = Modifier.size(skin.ui(16f)),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                folder.name,
                fontSize = skin.fs(12.5f),
                fontWeight = FontWeight.Medium,
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (folder.path.isNotBlank()) {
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
            fontSize = skin.fs(10.5f),
            color = skin.sub,
        )
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = skin.sub,
            modifier = Modifier.size(skin.ui(17f)),
        )
    }
}

@Composable
private fun ManagedFileRow(file: ManagedFile, onDelete: () -> Unit) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    val name = file.name
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(skin.surface, shape)
            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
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
            modifier = Modifier.size(skin.ui(17f)),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name,
                fontSize = skin.fs(12.5f),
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
                },
                fontSize = skin.fs(10.5f),
                color = skin.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "删除文件",
                tint = skin.wrong,
                modifier = Modifier.size(skin.ui(17f)),
            )
        }
    }
}
