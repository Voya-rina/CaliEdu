package com.voyarina.caliedu.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.voyarina.caliedu.data.DockItem
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 设置 › Dock 栏：调栏目顺序与显隐，改动即时生效并保存。 */
@Composable
fun DockScreen(
    order: List<String>,
    hidden: Set<String>,
    onMove: (String, Int) -> Unit,
    onVisible: (String, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val skin = LocalSkin.current
    val items = DockItem.normalize(order).mapNotNull { DockItem.of(it) }
    val gapPx = with(LocalDensity.current) { 8.dp.toPx() }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var draggingKey by remember { mutableStateOf<String?>(null) }
    // 相对当前槽位的偏移：跟着手指走，换位时按一行步长换算，视觉上连续
    var dragY by remember { mutableFloatStateOf(0f) }
    var dragIndex by remember { mutableIntStateOf(0) }
    var rowH by remember { mutableFloatStateOf(0f) }
    // 松手时还差的那点偏移，用一小段动画收回槽位
    var settleKey by remember { mutableStateOf<String?>(null) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val settleY = remember { Animatable(0f) }

    fun endDrag(key: String) {
        if (draggingKey != key) return
        val residual = dragY
        draggingKey = null
        dragY = 0f
        settleJob?.cancel()
        settleJob = null
        settleKey = null
        if (residual == 0f) return
        settleKey = key
        settleJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            settleY.snapTo(residual)
            settleY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 1f))
            if (settleKey == key) settleKey = null
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
            .padding(horizontal = 22.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        PageHeader("Dock 栏", onBack)
        Text(
            "长按拖动调整顺序，箭头也可以；开关控制显不显示；底栏至少留一项",
            fontSize = skin.fs(11.5f),
            color = skin.sub,
            modifier = Modifier.padding(start = 2.dp, top = 2.dp),
        )
        Spacer(Modifier.height(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEachIndexed { index, item ->
                // 用 key 固定每一行的身份：换位时是同一行在挪位置，手势不会被打断
                key(item.key) {
                    DockConfigRow(
                        item = item,
                        visible = item.key !in hidden,
                        canUp = index > 0,
                        canDown = index < items.lastIndex,
                        dragging = draggingKey == item.key,
                        offsetY = when {
                            draggingKey == item.key -> dragY
                            settleKey == item.key -> settleY.value
                            else -> 0f
                        },
                        onMove = { delta -> onMove(item.key, delta) },
                        onDragStart = {
                            settleJob?.cancel()
                            settleJob = null
                            settleKey = null
                            draggingKey = item.key
                            dragIndex = index
                            dragY = 0f
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDrag = { dy ->
                            val step = rowH + gapPx
                            if (step > 0f) {
                                // 越过半行就和相邻的一格换位；偏移按步长扣掉，行始终贴着手指
                                val threshold = step * 0.5f
                                dragY += dy
                                while (dragY >= threshold && dragIndex < items.lastIndex) {
                                    onMove(item.key, 1)
                                    dragIndex += 1
                                    dragY -= step
                                }
                                while (dragY <= -threshold && dragIndex > 0) {
                                    onMove(item.key, -1)
                                    dragIndex -= 1
                                    dragY += step
                                }
                                // 到头了就停在边界，不让行飘出列表
                                if (dragIndex == 0) dragY = dragY.coerceAtLeast(0f)
                                if (dragIndex == items.lastIndex) dragY = dragY.coerceAtMost(0f)
                            }
                        },
                        onDragEnd = { endDrag(item.key) },
                        onRowHeight = { rowH = it },
                        onVisible = { onVisible(item.key, it) },
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "阅读、答题是资料页的两个独立栏目，都可以单独摆位置或隐藏。",
            fontSize = skin.fs(11.5f),
            lineHeight = skin.fs(18f),
            color = skin.sub,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun DockConfigRow(
    item: DockItem,
    visible: Boolean,
    canUp: Boolean,
    canDown: Boolean,
    dragging: Boolean,
    offsetY: Float,
    onMove: (Int) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onRowHeight: (Float) -> Unit,
    onVisible: (Boolean) -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    val icon: ImageVector = when (item) {
        DockItem.RECORDS -> Icons.Rounded.AutoStories
        DockItem.READING -> Icons.AutoMirrored.Rounded.MenuBook
        DockItem.QUIZ -> Icons.Rounded.CheckCircle
        DockItem.SETTINGS -> Icons.Rounded.Settings
    }
    val lift by animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dockLift",
    )
    // 拖动中列表会重排，回调要取最新的一份，pointerInput 不跟着重启
    val latestStart by rememberUpdatedState(onDragStart)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestEnd by rememberUpdatedState(onDragEnd)
    // 修饰符链保持固定结构：拖动中增删节点会连带重建手势节点，手势会被当场取消
    val borderWidth = if (dragging) 1.dp else if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp
    val borderColor = when {
        dragging -> skin.accent
        skin.style == UiStyle.MIUI -> Color.Transparent
        else -> skin.line
    }
    Row(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { onRowHeight(it.height.toFloat()) }
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer {
                translationY = offsetY
                val s = 1f + 0.02f * lift
                scaleX = s
                scaleY = s
                shadowElevation = 6.dp.toPx() * lift
                this.shape = shape
                clip = false
            }
            .background(if (dragging) skin.accentSoft else skin.surface, shape)
            .border(borderWidth, borderColor, shape)
            .pointerInput(item.key) {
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
            .padding(start = 15.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (visible) skin.accent else skin.sub, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(13.dp))
        Text(item.label, fontSize = skin.bodySize, color = if (visible) skin.text else skin.sub, modifier = Modifier.weight(1f))
        DockArrow(Icons.Rounded.KeyboardArrowUp, "上移", canUp) { onMove(-1) }
        DockArrow(Icons.Rounded.KeyboardArrowDown, "下移", canDown) { onMove(1) }
        Spacer(Modifier.width(4.dp))
        SkinSwitch(checked = visible, onCheckedChange = onVisible)
    }
}

@Composable
private fun DockArrow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) skin.sub else skin.line,
            modifier = Modifier.size(19.dp),
        )
    }
}
