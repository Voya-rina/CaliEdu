package com.voyarina.caliedu.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.voyarina.caliedu.UiState
import com.voyarina.caliedu.core.Category
import com.voyarina.caliedu.model.OutlineNode

/**
 * 目录。长课听到一半想跳回去看某一节，比一路点「下一步」现实得多。
 *
 * 讲义按标题层级列成树：`第 1 章` 下面是 `1.1`、`1.2`，默认只展开当前读到的这一章，
 * 不然一本 146 节的书一打开就是一条滚不到头的长表。分组只负责折叠，点节号才跳。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun StepDirectorySheet(
    state: UiState,
    currentIndex: Int = state.progress.idx,
    onPick: (Int) -> Unit,
    onRecategorize: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val skin = LocalSkin.current
    val plan = state.plan ?: return
    // 不跳过中间态：先露出半屏，往上拉能拉满——146 节的目录一次看不完，得能摊开。
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    var pickCategory by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val nodes: List<OutlineNode> = remember(plan) {
        if (plan.outline.isNotEmpty()) plan.outline
        // 模型生成的课程没有层级，照旧一条线列下来
        else plan.steps.mapIndexed { index, brief -> OutlineNode(brief.title, 0, index) }
    }
    // 展开状态按 nodes 的下标记：树是扁平的，下标就是稳定身份。
    var expanded by remember(plan) { mutableStateOf(ancestorsOf(nodes, currentIndex)) }
    val visible = remember(nodes, expanded) { visibleOf(nodes, expanded) }

    // 打开时把当前这节滚到眼前，省得每次自己找。
    val cursor = visible.indexOfFirst { nodes[it].step == currentIndex && !nodes[it].group }
    LaunchedEffect(Unit) {
        if (cursor > 0) listState.scrollToItem(cursor)
    }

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
                // 长目录能给到接近满屏（往上拉就拉满），十几节的短课不必占掉整块屏。
                .fillMaxHeight(if (plan.steps.size > 12) 0.94f else 0.55f)
                .padding(horizontal = 20.dp)
        ) {
            // 顶栏一行放不下长标题，完整名字放这里，想看全名时打开目录就能看到。
            if (plan.title.isNotBlank()) {
                Text(
                    plan.title,
                    fontSize = skin.bodySize,
                    fontWeight = FontWeight.Medium,
                    color = skin.text,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("目录", fontSize = skin.stepTitleSize * 0.9f, fontWeight = FontWeight.Bold, color = skin.text)
                Spacer(Modifier.width(8.dp))
                Text(
                    "${plan.steps.size} 节",
                    fontSize = skin.fs(11.5f),
                    color = skin.sub,
                )
                Spacer(Modifier.weight(1f))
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
                        Category.majorOf(plan),
                        fontSize = skin.fs(11.5f),
                        color = skin.accentDeep,
                    )
                    Spacer(Modifier.width(3.dp))
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = "改分类",
                        tint = skin.accentDeep.copy(alpha = 0.6f),
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                items(visible, key = { it }) { index ->
                    val node = nodes[index]
                    OutlineRow(
                        node = node,
                        current = !node.group && node.step == currentIndex,
                        passed = !node.group && node.step in state.passed,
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
    }

    if (pickCategory) {
        CategoryPickerDialog(
            current = Category.majorOf(plan),
            onPick = { major ->
                pickCategory = false
                onRecategorize(major)
            },
            onDismiss = { pickCategory = false },
        )
    }
}

@Composable
private fun OutlineRow(
    node: OutlineNode,
    current: Boolean,
    passed: Boolean,
    open: Boolean,
    onClick: () -> Unit,
) {
    val skin = LocalSkin.current
    // 每深一层缩进 13dp；比整块缩进更好认，也不会把长标题挤成两行。
    val indent = (node.depth * 13).dp
    // 标题自己带号（`0.1 …`、`第 3 章`）时不再叠一个「第几节」的序号：
    // 「5  0.1 你写的字」读着像排错了版。
    val selfNumbered = !node.group && numberPrefix.containsMatchIn(node.title)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = indent)
            .background(
                when {
                    current -> skin.accentSoft
                    passed -> skin.accentSoft.copy(alpha = 0.45f)
                    else -> skin.bg
                },
                RoundedCornerShape(skin.radiusChoice),
            )
            .clip(RoundedCornerShape(skin.radiusChoice))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = if (node.group) 10.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (node.group) {
            val angle by animateFloatAsState(if (open) 90f else 0f, label = "chevron")
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = if (open) "收起" else "展开",
                tint = skin.sub,
                modifier = Modifier
                    .size(skin.ui(14f))
                    .rotate(angle),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                node.title,
                fontSize = skin.smallSize,
                fontWeight = FontWeight.Medium,
                color = if (current) skin.accentDeep else skin.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            if (selfNumbered) {
                // 占住序号的位置，缩进才对得齐
                Spacer(Modifier.width(20.dp))
            } else {
                Box(
                    Modifier
                        .size(20.dp)
                        .background(
                            when {
                                current -> skin.accent
                                passed -> skin.accentSoft
                                else -> skin.codeBg
                            },
                            RoundedCornerShape(6.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${node.step + 1}",
                        fontSize = skin.fs(10f),
                        color = when {
                            current -> skin.onAccent
                            passed -> skin.accent
                            else -> skin.sub
                        },
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                node.title,
                fontSize = skin.smallSize,
                color = if (current) skin.accentDeep else skin.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 标题自带编号的写法：`0.1`、`14.2`、`第 3 章`、`附录 A`。 */
private val numberPrefix =
    Regex("""^\s*(?:\d|第\s*[0-9一二三四五六七八九十百千零〇两]+\s*[章节編编部讲课課]|附录)""")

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
