package com.voyarina.caliedu.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.voyarina.caliedu.UiState
import com.voyarina.caliedu.core.Category
import com.voyarina.caliedu.data.readingTagKey
import com.voyarina.caliedu.model.OutlineNode
import kotlinx.coroutines.launch

/**
 * 目录弹层的共用骨架：阅读器的分节目录和答题器的题号目录都走这一份。
 *
 * 不套 ModalBottomSheet，自己画一块全屏 Dialog：它的拖动判定铺满整张面板，
 * 和列表的滚动抢同一串手势，怎么调都会顾此失彼。这里只做两件事：
 * - 标题栏（把手 + 标题 + 副标题）是唯一可下划收起面板的区域；
 * - 目录列表是普通 LazyColumn，没有任何拦截，滑动全归它自己。
 * 返回键与点遮罩同样关闭。
 */
@Composable
internal fun DirectorySheet(
    title: String?,
    subtitle: String,
    initialScrollTo: Int = -1,
    onDismiss: () -> Unit,
    headerExtra: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val skin = LocalSkin.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val closeDistance = with(LocalDensity.current) { 96.dp.toPx() }

    // 1 = 整块面板在屏幕下方看不见，0 = 完全展开。
    val slide = remember { Animatable(1f) }
    var dragPx by remember { mutableFloatStateOf(0f) }
    var panelPx by remember { mutableFloatStateOf(1f) }
    var closing by remember { mutableStateOf(false) }

    LaunchedEffect(initialScrollTo) {
        if (initialScrollTo > 0) runCatching { listState.scrollToItem(initialScrollTo) }
    }
    LaunchedEffect(Unit) {
        slide.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
    }

    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            val from = (dragPx / panelPx).coerceIn(0f, 1f)
            dragPx = 0f
            slide.snapTo(maxOf(slide.value, from))
            val remain = 1f - slide.value
            slide.animateTo(1f, tween((220 * remain).toInt().coerceAtLeast(80), easing = FastOutLinearInEasing))
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Color.Black.copy(alpha = 0.32f * (1f - slide.value).coerceIn(0f, 1f))
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { close() }
            )
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.94f)
                    .onSizeChanged { panelPx = it.height.toFloat().coerceAtLeast(1f) }
                    .graphicsLayer { translationY = slide.value * panelPx + dragPx }
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(skin.bg)
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                // 固定区：只有按住这一块下划才带动面板，松手时过阈值或甩得够快就收起。
                Column(
                    Modifier
                        .fillMaxWidth()
                        .draggable(
                            state = rememberDraggableState { delta ->
                                if (!closing) dragPx = (dragPx + delta).coerceAtLeast(0f)
                            },
                            orientation = Orientation.Vertical,
                            onDragStopped = { velocity ->
                                if (velocity > 900f || dragPx > closeDistance) {
                                    close()
                                } else {
                                    scope.launch {
                                        animate(
                                            initialValue = dragPx,
                                            targetValue = 0f,
                                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                        ) { value, _ -> dragPx = value }
                                    }
                                }
                            },
                        )
                        .padding(horizontal = 20.dp),
                ) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        SheetDragHandle()
                    }
                    if (!title.isNullOrBlank()) {
                        Text(
                            title,
                            fontSize = skin.bodySize,
                            fontWeight = FontWeight.Medium,
                            color = skin.text,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "目录",
                            fontSize = skin.stepTitleSize * 0.9f,
                            fontWeight = FontWeight.Bold,
                            color = skin.text,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            subtitle,
                            fontSize = skin.fs(11.5f),
                            color = skin.sub,
                        )
                        Spacer(Modifier.weight(1f))
                        headerExtra()
                    }
                    Spacer(Modifier.height(8.dp))
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    content()
                }
            }
        }
    }
}

/**
 * 目录。长课听到一半想跳回去看某一节，比一路点「下一步」现实得多。
 *
 * 讲义按标题层级列成树：`第 1 章` 下面是 `1.1`、`1.2`，默认只展开当前读到的这一章，
 * 不然一本 146 节的书一打开就是一条滚不到头的长表。分组只负责折叠，点节号才跳。
 */
@Composable
fun StepDirectorySheet(
    state: UiState,
    currentIndex: Int = state.progress.idx,
    onPick: (Int) -> Unit,
    onRecategorize: (String) -> Unit,
    onSaveTags: (List<String>) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val skin = LocalSkin.current
    val plan = state.plan ?: return
    var pickCategory by remember { mutableStateOf(false) }
    val currentRecord = state.records.firstOrNull { it.id == state.recordId }
    val userTags = if (state.isDoc) {
        state.library.tags[readingTagKey(currentRecord, state.library.allItems, state.recordId)].orEmpty()
    } else {
        emptyList()
    }
    val pillLabel = if (state.isDoc) userTags.joinToString("、").ifBlank { "添加标签" } else Category.majorOf(plan)

    val nodes: List<OutlineNode> = remember(plan) {
        if (plan.outline.isNotEmpty()) plan.outline
        // 模型生成的课程没有层级，照旧一条线列下来
        else plan.steps.mapIndexed { index, brief -> OutlineNode(brief.title, 0, index) }
    }
    // 展开状态按 nodes 的下标记：树是扁平的，下标就是稳定身份。
    var expanded by remember(plan) { mutableStateOf(ancestorsOf(nodes, currentIndex)) }
    val visible = remember(nodes, expanded) { visibleOf(nodes, expanded).toSet() }

    // 章节的读完 / 在读 / 读了一半状态：读完变色，在读和没读完的用强调色方框圈出来
    val marks = remember(nodes, state.passed, currentIndex) {
        outlineMarks(nodes, state.passed, currentIndex)
    }

    // 打开时把当前这节滚到眼前，省得每次自己找。
    val cursor = nodes.indexOfFirst { it.step == currentIndex && !it.group }

    DirectorySheet(
        title = plan.title,
        subtitle = "${plan.steps.size} 节",
        initialScrollTo = if (cursor > 0) cursor else -1,
        onDismiss = onDismiss,
        headerExtra = {
            // 自动分类只看题面，猜错很常见；改的地方就放在这里，看目录时顺手能改。
            Row(
                Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(skin.codeBg)
                    .clickable { pickCategory = true }
                    .padding(start = 11.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    pillLabel,
                    fontSize = skin.fs(11.5f),
                    color = skin.accentDeep,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp),
                )
                Spacer(Modifier.width(3.dp))
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = "改分类",
                    tint = skin.accentDeep.copy(alpha = 0.6f),
                    modifier = Modifier.size(13.dp),
                )
            }
        },
    ) {
        itemsIndexed(nodes) { index, node ->
            // 所有行都在列表里，靠显隐动画把整棵子树摊开 / 收拢
            AnimatedVisibility(
                visible = index in visible,
                enter = expandVertically(tween(220), expandFrom = Alignment.Top) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180), shrinkTowards = Alignment.Top) + fadeOut(tween(120)),
            ) {
                OutlineRow(
                    node = node,
                    current = !node.group && node.step == currentIndex,
                    passed = if (node.group) index in marks.done else node.step in state.passed,
                    // 正在读（含当前节）1.5dp 并强调；读过没读完的章只描 0.5dp 极淡细框，不改字色底色
                    frameWidth = when {
                        node.group -> when {
                            index in marks.active -> 1.5.dp
                            index in marks.partial -> 0.5.dp
                            else -> 0.dp
                        }
                        node.step == currentIndex -> 1.5.dp
                        else -> 0.dp
                    },
                    highlight = if (node.group) index in marks.active else node.step == currentIndex,
                    open = expanded.contains(index),
                    onClick = {
                        if (node.group) {
                            expanded = if (expanded.contains(index)) expanded - index else expanded + index
                        } else {
                            onPick(node.step)
                        }
                    },
                )
            }
        }
    }

    if (pickCategory) {
        if (state.isDoc) {
            TagEditorDialog(
                title = "标签",
                subtitle = plan.title,
                initial = userTags,
                suggestions = state.library.tags.values.flatten(),
                onConfirm = {
                    pickCategory = false
                    onSaveTags(it)
                },
                onDismiss = { pickCategory = false },
            )
        } else {
            CategoryPickerDialog(
                current = Category.majorOf(plan),
                existing = state.records.map { Category.majorOf(it.plan) }.distinct(),
                onPick = { major ->
                    pickCategory = false
                    onRecategorize(major)
                },
                onDismiss = { pickCategory = false },
            )
        }
    }
}

@Composable
private fun OutlineRow(
    node: OutlineNode,
    current: Boolean,
    passed: Boolean,
    frameWidth: Dp,
    highlight: Boolean,
    open: Boolean,
    onClick: () -> Unit,
) {
    val skin = LocalSkin.current
    val framed = frameWidth > 0.dp
    // 每深一层缩进 13dp；比整块缩进更好认，也不会把长标题挤成两行。
    val indent = (node.depth * 13).dp
    // 序号框、字号都走 skin 的刻度：全局字号调大，目录跟着一起大。
    val box = skin.ui(28f)
    val titleSize = skin.bodySize * 0.94f
    val shape = RoundedCornerShape(skin.radiusChoice)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = indent)
            .padding(bottom = 1.dp)
            .background(
                when {
                    current -> skin.accentSoft
                    passed -> skin.accentSoft.copy(alpha = 0.45f)
                    highlight -> skin.accentSoft.copy(alpha = 0.35f)
                    else -> skin.bg
                },
                shape,
            )
            .let { base ->
                if (!framed) base else {
                    // 细框再淡一档：0.5dp 已是最细一档，颜色压低到仍能看见的程度
                    val tone = if (frameWidth >= 1.dp) skin.accent else skin.accent.copy(alpha = 0.5f)
                    base.border(frameWidth, tone, shape)
                }
            }
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = if (node.group) 10.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (node.group) {
            val angle by animateFloatAsState(if (open) 90f else 0f, label = "chevron")
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = if (open) "收起" else "展开",
                tint = if (passed || highlight) skin.accent else skin.sub,
                modifier = Modifier
                    .size(skin.ui(14f))
                    .rotate(angle),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                node.title,
                fontSize = titleSize,
                fontWeight = FontWeight.Medium,
                color = when {
                    current -> skin.accentDeep
                    passed || highlight -> skin.accent
                    else -> skin.text
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            // 徽标优先用标题自带的编号（0.1 / 17.2），没有编号的才退回第几节。
            val (badge, label) = remember(node.title, node.step) { stepBadge(node.title, node.step) }
            // 徽标宽度跟着编号长度走：单个数字仍是原来的方框，「0.1」这种往两边撑开。
            val long = badge.length > 2
            Box(
                Modifier
                    .height(box)
                    .widthIn(min = box)
                    .background(
                        when {
                            current -> skin.accent
                            passed -> skin.accentSoft
                            else -> skin.codeBg
                        },
                        RoundedCornerShape(box * 0.28f),
                    )
                    .padding(horizontal = if (long) 6.dp else 0.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    badge,
                    fontSize = skin.fs(if (long) 12f else 13f),
                    fontWeight = FontWeight.Bold,
                    color = when {
                        current -> skin.onAccent
                        passed -> skin.accent
                        else -> skin.sub
                    },
                )
            }
            Spacer(Modifier.width(11.dp))
            Text(
                label,
                fontSize = titleSize,
                color = if (current) skin.accentDeep else skin.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 当前这节所属的所有分组下标：打开目录时只展开这一条路径，其余收起来。 */
private fun ancestorsOf(nodes: List<OutlineNode>, step: Int): Set<Int> {
    val out = mutableSetOf<Int>()
    val path = mutableMapOf<Int, Int>()
    for (index in nodes.indices) {
        val node = nodes[index]
        if (node.group) {
            path.keys.filter { it > node.depth }.forEach { path.remove(it) }
            path[node.depth] = index
        } else if (node.step == step) {
            out += path.values
            break
        }
    }
    return out
}

/** 折起来的组底下那些行不进列表：146 节的树全摊开就没法用了。 */
private fun visibleOf(nodes: List<OutlineNode>, expanded: Set<Int>): List<Int> {
    val out = mutableListOf<Int>()
    var hiddenAt = -1
    nodes.forEachIndexed { index, node ->
        if (hiddenAt >= 0 && node.depth > hiddenAt) return@forEachIndexed
        if (hiddenAt >= 0) hiddenAt = -1
        out += index
        if (node.group && !expanded.contains(index)) hiddenAt = node.depth
    }
    return out
}

/** 目录里每一章的状态：读完的（变色）、正在读的、读过但没读完的。 */
internal data class OutlineMarks(
    val done: Set<Int>,
    val active: Set<Int>,
    val partial: Set<Int>,
)

/**
 * 一章算「读了一半」：底下有节读过（step in passed），也有节没读过。
 * 算「正在读」：当前这一节落在它的子树里——哪怕这章早就读完了，重读时照样圈出来。
 * 正在读用 1.5dp 的框，读了一半用 1dp，两者容易分辨。
 */
internal fun outlineMarks(nodes: List<OutlineNode>, passed: Set<Int>, currentIndex: Int): OutlineMarks {
    val done = mutableSetOf<Int>()
    val active = mutableSetOf<Int>()
    val partial = mutableSetOf<Int>()
    nodes.forEachIndexed { index, node ->
        if (!node.group) return@forEachIndexed
        var j = index + 1
        var total = 0
        var read = 0
        var hasCurrent = false
        while (j < nodes.size && nodes[j].depth > node.depth) {
            val child = nodes[j]
            if (!child.group) {
                total++
                if (child.step in passed) read++
                if (child.step == currentIndex) hasCurrent = true
            }
            j++
        }
        if (total > 0 && read == total) done += index
        if (hasCurrent) active += index
        if (total > 0 && read > 0 && read < total) partial += index
    }
    return OutlineMarks(done, active, partial)
}

/**
 * 标题自带编号就把它当徽标，目录里不再另编顺序号；没编号的才退回第几节。
 *
 * 返回 (徽标, 去掉编号后的标题)：`0.1 你写的字` -> `("0.1", "你写的字")`，
 * `8 个基本类型` 这种开头像数字、实际不是章节编号的（三位数、两位以上不跟点的）不动。
 */
internal fun stepBadge(title: String, step: Int): Pair<String, String> {
    val m = leadingBadge.find(title) ?: dottedBadge.find(title)
    if (m != null) {
        val rest = m.groupValues[2].trim()
        if (rest.isNotEmpty()) return m.groupValues[1] to rest
    }
    return "${step + 1}" to title
}

/** `0.1`、`17.2`、`1.2.3` 这种带点的层级编号。 */
private val leadingBadge = Regex("""^\s*(\d{1,2}(?:[.．]\d+)+)[.．、)）]?[\s\u3000]+(.+)$""")

/** `1. 标题`、`2、标题`：单个数字只有跟着标点才算编号，免得把「8 个定时器」当成第八节。 */
private val dottedBadge = Regex("""^\s*(\d{1,2})[.．、)）][\s\u3000]+(.+)$""")
