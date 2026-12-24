package com.voyarina.caliedu.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voyarina.caliedu.UiState
import com.voyarina.caliedu.core.Category
import com.voyarina.caliedu.core.MdLesson
import com.voyarina.caliedu.core.Track
import com.voyarina.caliedu.core.Verdict
import com.voyarina.caliedu.data.ChannelMode
import com.voyarina.caliedu.data.TextScale
import com.voyarina.caliedu.model.Choice
import com.voyarina.caliedu.model.StepContent
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class ExportKind { MARKDOWN, PDF, COPY, PLAY }

@Composable
fun LessonScreen(
    state: UiState,
    draft: String,
    askInput: String,
    askPartial: String,
    onBack: () -> Unit,
    onSubmit: (String) -> Unit,
    onDraft: (String) -> Unit,
    onHint: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSimilar: () -> Unit,
    onToggleReading: () -> Unit,
    onReview: () -> Unit,
    onEndReview: () -> Unit,
    onGenerate: (Int) -> Unit,
    onFocusStep: (Int) -> Unit,
    onExport: (ExportKind) -> Unit,
    onRetry: () -> Unit,
    onJump: (Int) -> Unit,
    onAskOpen: () -> Unit,
    onAskClose: () -> Unit,
    onAskInput: (String) -> Unit,
    onAskSend: () -> Unit,
    onScale: (Float) -> Unit,
    onScaleCommit: () -> Unit,
    onReadingBar: (Boolean) -> Unit,
    onReadAt: (Int) -> Unit,
    onRecategorize: (String) -> Unit,
    onSectionMark: (String) -> Unit,
    onRefreshDoc: () -> Unit,
) {
    val skin = LocalSkin.current
    val plan = state.plan ?: return
    val brief = state.brief
    val track = Track.of(plan.kind)
    var dirOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }

    // 答题框的选区要和底栏的符号条共用：符号要插在光标处，String 拿不到光标。
    val question = state.content?.question
    val typing = question?.kind == "short" || question?.kind == "checklist"
    var field by remember(state.recordId, state.progress.idx) { mutableStateOf(TextFieldValue(draft)) }
    var focused by remember(state.recordId, state.progress.idx) { mutableStateOf(false) }
    // 旋转重建后把 VM 里留着的草稿灌回来。
    LaunchedEffect(draft) {
        if (field.text != draft) field = TextFieldValue(draft, TextRange(draft.length))
    }

    // 翻页：整块正文跟着手指横移，滑出去之后才换内容，再从另一侧滑回来。
    // 不用 AnimatedContent 是因为它会把「退场的那一步」按新 state 重组一遍，
    // 结果滑走的其实是下一步的内容。这里先离场、再换、再入场，顺序不会错。
    val dx = remember { Animatable(0f) }
    var turning by remember { mutableStateOf(false) }
    var bodyWidth by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    // 通读是一整条 LazyColumn：目录跳转要滚它，所以状态得放在这一层。
    val readingList = rememberLazyListState()
    // 首项是知识点那行，节号 = 首项 - 1。不读的时候这个值恒为 0，没人用。
    // derivedStateOf 把读取点收窄到「首项真的变了」：直接读的话滚动每一帧都会重组整个 LessonScreen。
    val readingIndex by remember(plan.steps.size) {
        derivedStateOf { (readingList.firstVisibleItemIndex - 1).coerceIn(0, maxOf(0, plan.steps.lastIndex)) }
    }

    // 退出重进要接着上次读的地方。
    LaunchedEffect(state.recordId, state.reading) {
        if (!state.reading || state.readingAt < 0) return@LaunchedEffect
        runCatching { readingList.scrollToItem((state.readingAt + 1).coerceIn(0, plan.steps.size)) }
    }

    // 滚到哪记到哪。500ms 没有新的滚动才写一次，翻十节只落一次盘。
    LaunchedEffect(state.reading, state.recordId) {
        if (!state.reading) return@LaunchedEffect
        var seeded = false
        snapshotFlow { readingList.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collectLatest { raw ->
                // 首帧是恢复滚动之前的 0，不能拿它把记录抹成第 1 节。
                if (!seeded) {
                    seeded = true
                    return@collectLatest
                }
                delay(500)
                onReadAt((raw - 1).coerceIn(0, maxOf(0, plan.steps.lastIndex)))
            }
    }

    fun slideTo(target: Float, spec: AnimationSpec<Float>) {
        // 拖动中途要能打断上一段动画，animateTo 天然会取消前一段。
        scope.launch { runCatching { dx.animateTo(target, spec) } }
    }

    fun turnTo(dir: Int, allowed: Boolean, width: Float, action: () -> Unit) {
        if (turning) return
        val w = if (width > 0f) width else 1080f
        if (!allowed) {
            // 到头了：顶一下再弹回来。什么都不发生的话，用户会以为手势没生效。
            scope.launch {
                runCatching {
                    dx.animateTo(dir * 26f, tween(90))
                    dx.animateTo(0f, tween(150))
                }
            }
            return
        }
        turning = true
        scope.launch {
            runCatching {
                dx.animateTo(-dir * w, tween(170, easing = FastOutLinearInEasing))
                action()
                // 走出去之后从另一侧回来。这里必须 snap：动画此刻在 -w，
                // 换成 +0.44w 会让同一个值同时被两段动画追，看起来是从半路弹回来的。
                dx.snapTo(dir * w * 0.44f)
                dx.animateTo(0f, tween(210, easing = LinearOutSlowInEasing))
            }
            turning = false
        }
    }

    val canPrev = state.progress.idx > 0
    val canNext = state.canAdvance

    // 切去通读时把翻页的位移收掉，免得回来时正文停在屏幕外。
    LaunchedEffect(state.reading) {
        if (state.reading) {
            turning = false
            runCatching { dx.snapTo(0f) }
        }
    }

    // 顶栏是实的一整条，占自己的位置，正文从它下面开始，不留空。
    // 底栏仍然浮在正文上：只有按键本身，空处透出文章——它的高度量出来交给正文当底部留白。
    var botH by remember { mutableIntStateOf(0) }
    // onSizeChanged 报的是像素，拿去当 dp 用会平白放大两倍多——底部那一大块空白就是这么来的。
    val botPad = with(LocalDensity.current) { botH.toDp() }

    Column(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
            .imePadding()
    ) {
        TopBar(
            state = state,
            track = track,
            readingIndex = readingIndex,
            onBack = onBack,
            onOpenDir = { dirOpen = true },
            onToggleReading = onToggleReading,
            onSettings = { settingsOpen = true },
        )
        if (state.reviewing) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(skin.accentSoft)
                    .padding(start = 20.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (state.isDoc) "回看中 · 只读" else "回看中 · 题目不再要求作答",
                    fontSize = skin.fs(11.5f),
                    color = skin.accentDeep,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "结束回看",
                    fontSize = skin.fs(11.5f),
                    color = skin.accentDeep,
                    modifier = Modifier
                        .clickable(onClick = onEndReview)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Segments(
            total = plan.steps.size,
            // 通读时这条线跟着滚动走：读到哪一节，线就填到哪一节。
            current = if (state.reading) readingIndex else state.progress.idx,
            skin = skin,
            onClick = { dirOpen = true },
        )

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (state.reading) {
                ReadingView(
                    state = state,
                    listState = readingList,
                    onGenerate = onGenerate,
                    onFocusStep = onFocusStep,
                    contentPadding = PaddingValues(top = 6.dp, bottom = botPad),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .onSizeChanged { bodyWidth = it.width }
                        .pointerInput(state.progress.idx, state.finished, state.reading, canNext) {
                            var total = 0f
                            // 走完那一屏没有「下一步」，横滑只会平白抖一下。
                            if (state.finished) return@pointerInput
                            detectHorizontalDragGestures(
                                onDragStart = { total = 0f },
                                onHorizontalDrag = { change, amount ->
                                    // 跟手，但留一点阻尼：手指走 100，页面走 100 会很滑。
                                    change.consume()
                                    total += amount
                                    val limit = size.width.toFloat() * 0.94f
                                    val next = (dx.value + amount * 0.92f).coerceIn(-limit, limit)
                                    scope.launch { runCatching { dx.snapTo(next) } }
                                },
                                onDragEnd = {
                                    val w = size.width.toFloat()
                                    when {
                                        total < -w * 0.2f -> turnTo(1, canNext, w, onNext)
                                        total > w * 0.2f -> turnTo(-1, canPrev, w, onPrev)
                                        else -> slideTo(0f, tween(180))
                                    }
                                },
                                onDragCancel = { slideTo(0f, tween(180)) },
                            )
                        }
                ) {
                    StepBody(
                        state = state,
                        draft = draft,
                        track = track,
                        field = field,
                        onField = { value ->
                            field = value
                            onDraft(value.text)
                        },
                        onFocus = { focused = it },
                        onSubmit = onSubmit,
                        onFinish = onBack,
                        onSimilar = onSimilar,
                        onReview = onReview,
                        onRetry = onRetry,
                        dx = dx.value,
                        contentPad = PaddingValues(bottom = botPad),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { botH = it.height }
            ) {
                if (state.reading) {
                    ReadToolbar(state, onGenerate)
                } else if (!state.finished) {
                    StepBottomBar(
                        state = state,
                        showSymbols = track == Track.MATH && typing && !state.canAdvance && !state.grading,
                        onInsertSymbol = { item ->
                            val next = field.insertSymbol(item, focused)
                            field = next
                            onDraft(next.text)
                        },
                        onHint = onHint,
                        // 点按钮和横滑走同一条动画：否则同一个动作两种观感。
                        onNext = { turnTo(1, canNext, bodyWidth.toFloat(), onNext) },
                        onPrev = { turnTo(-1, canPrev, bodyWidth.toFloat(), onPrev) },
                        onAsk = onAskOpen,
                    )
                }
            }
        }
    }

    if (state.askOpen) {
        AskSheet(
            stepTitle = brief?.title.orEmpty(),
            messages = state.askMessages,
            partial = askPartial,
            input = askInput,
            asking = state.asking,
            onInput = onAskInput,
            onSend = onAskSend,
            onDismiss = onAskClose,
            // 数学课里问「这一步为什么能约掉」时，符号同样是打不出来的。
            showSymbols = track == Track.MATH,
        )
    }

    if (settingsOpen) {
        LessonSettingsSheet(
            scale = state.textScale,
            reading = state.reading,
            readingBar = state.readingBar,
            mark = state.mark,
            pickMark = state.isDoc && state.records.any { it.id == state.recordId && it.source.isNotBlank() },
            canRefresh = state.isDoc && state.records.any { it.id == state.recordId && it.uri.isNotBlank() },
            refreshing = state.docRefreshing,
            onChangeScale = onScale,
            onCommitScale = onScaleCommit,
            onToggleReading = {
                settingsOpen = false
                onToggleReading()
            },
            onReadingBar = onReadingBar,
            onMark = onSectionMark,
            onRefresh = {
                settingsOpen = false
                onRefreshDoc()
            },
            onExport = { kind ->
                settingsOpen = false
                onExport(kind)
            },
            onDismiss = { settingsOpen = false },
        )
    }

    if (dirOpen) {
        StepDirectorySheet(
            state = state,
            // 通读时「当前」指屏幕顶端那一节，而不是游标停在哪一步。
            currentIndex = if (state.reading) readingIndex else state.progress.idx,
            onPick = { index ->
                dirOpen = false
                if (state.reading) {
                    // 通读时不动游标，滚到那一节就行。首项是知识点那行，所以要 +1。
                    scope.launch { runCatching { readingList.animateScrollToItem(index + 1) } }
                } else {
                    onJump(index)
                }
            },
            onRecategorize = onRecategorize,
            onDismiss = { dirOpen = false },
        )
    }
}

/**
 * 顶栏。实心一条，占自己的位置：标题那一整块就是目录入口，点它弹目录，右边只留一个齿轮。
 */
@Composable
private fun TopBar(
    state: UiState,
    track: Track,
    readingIndex: Int,
    onBack: () -> Unit,
    onOpenDir: () -> Unit,
    onToggleReading: () -> Unit,
    onSettings: () -> Unit,
) {
    val skin = LocalSkin.current
    val plan = state.plan ?: return
    val brief = state.brief

    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 6.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = skin.accent)
        }
        Column(
            Modifier
                .weight(1f)
                .clickable(onClick = onOpenDir)
                .padding(vertical = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    plan.title,
                    fontSize = skin.smallSize,
                    fontWeight = FontWeight.Medium,
                    color = skin.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = "目录",
                    tint = skin.sub.copy(alpha = 0.5f),
                    modifier = Modifier.size(skin.ui(13f)),
                )
            }
            val tag = Category.majorOf(plan)
            val unit = if (state.isDoc) "节" else "步"
            val meta = when {
                state.reading -> "通读 · 第 ${readingIndex + 1} / ${plan.steps.size} $unit"
                state.isDoc -> "第 ${state.progress.idx + 1} / ${plan.steps.size} $unit · $tag"
                state.offline -> "示例 · 第 ${state.progress.idx + 1} 步"
                else -> buildString {
                    append("第 ${state.progress.idx + 1} 步")
                    if (!brief?.stage.isNullOrBlank()) append(" · ").append(brief?.stage)
                    if (tag.isNotBlank()) append(" · ").append(tag)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    trackIcon(track),
                    contentDescription = track.label,
                    tint = skin.sub,
                    modifier = Modifier.size(skin.ui(11f)),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (skin.chromeUppercase) meta.uppercase() else meta,
                    fontSize = skin.fs(11.5f),
                    letterSpacing = if (skin.chromeUppercase) 0.6.sp else 0.sp,
                    color = skin.sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // 设置里能把它请到顶栏来：切通读本来是最常用的动作，不该每次进面板。
        if (state.readingBar) {
            IconButton(onClick = onToggleReading) {
                Icon(
                    if (state.reading) Icons.Rounded.ViewAgenda else Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = if (state.reading) "回到单步" else "通读",
                    tint = if (state.reading) skin.accent else skin.sub,
                )
            }
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Rounded.Settings, contentDescription = "阅读设置", tint = skin.sub)
        }
    }
}

/**
 * 字号、单步/通读、分节标记、导出。
 *
 * 字号和「设置 → 外观」是同一个数、同一套刻度，在哪儿拖都一样；
 * 分节标记是这一份讲义自己的事，所以只在这里。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LessonSettingsSheet(
    scale: Float,
    reading: Boolean,
    readingBar: Boolean,
    mark: String,
    pickMark: Boolean,
    canRefresh: Boolean,
    refreshing: Boolean,
    onChangeScale: (Float) -> Unit,
    onCommitScale: () -> Unit,
    onToggleReading: () -> Unit,
    onReadingBar: (Boolean) -> Unit,
    onMark: (String) -> Unit,
    onRefresh: () -> Unit,
    onExport: (ExportKind) -> Unit,
    onDismiss: () -> Unit,
) {
    val skin = LocalSkin.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var markOpen by remember { mutableStateOf(false) }
    var exportOpen by remember { mutableStateOf(false) }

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
            SectionLabel("字号")
            ScaleRow(scale = scale, onChangeScale = onChangeScale, onCommitScale = onCommitScale)

            Spacer(Modifier.height(16.dp))
            SectionLabel("阅读方式")
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModePill("单步", active = !reading) { onToggleReading() }
                Spacer(Modifier.width(8.dp))
                ModePill("通读", active = reading) { onToggleReading() }
                Spacer(Modifier.weight(1f))
                SkinSwitch(checked = readingBar, onCheckedChange = onReadingBar)
            }

            if (pickMark) {
                Spacer(Modifier.height(16.dp))
                SectionLabel("按什么分节")
                Box {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(skin.codeBg, RoundedCornerShape(100.dp))
                            .clickable { markOpen = true }
                            .padding(horizontal = 15.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            MdLesson.labelOf(mark),
                            fontSize = skin.fs(12.5f),
                            color = skin.text,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            Icons.Rounded.ExpandMore,
                            contentDescription = "选择分节标记",
                            tint = skin.sub,
                            modifier = Modifier.size(skin.ui(16f)),
                        )
                    }
                    DropdownMenu(expanded = markOpen, onDismissRequest = { markOpen = false }) {
                        MdLesson.MARKS.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        MdLesson.labelOf(option),
                                        fontSize = skin.fs(12.5f),
                                        color = if (option == mark) skin.accent else skin.text,
                                    )
                                },
                                onClick = {
                                    markOpen = false
                                    if (option != mark) onMark(option)
                                },
                            )
                        }
                    }
                }
            }

            if (canRefresh) {
                Spacer(Modifier.height(16.dp))
                SectionLabel("原文")
                RefreshDocRow(refreshing = refreshing, onClick = onRefresh)
            }

            Spacer(Modifier.height(18.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { exportOpen = !exportOpen }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "导出",
                    fontSize = skin.fs(11f),
                    letterSpacing = 0.6.sp,
                    color = skin.sub,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 2.dp),
                )
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = if (exportOpen) "收起导出" else "展开导出",
                    tint = skin.sub,
                    modifier = Modifier
                        .size(skin.ui(16f))
                        .rotate(if (exportOpen) 180f else 0f),
                )
            }
            AnimatedVisibility(visible = exportOpen) {
                Column {
                    SheetRow("Markdown 文件") { onExport(ExportKind.MARKDOWN) }
                    SheetRow("打印成 PDF") { onExport(ExportKind.PDF) }
                }
            }
            Spacer(Modifier.height(26.dp))
        }
    }
}

@Composable
internal fun ScaleRow(scale: Float, onChangeScale: (Float) -> Unit, onCommitScale: () -> Unit) {
    val skin = LocalSkin.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("A", fontSize = skin.fs(11.5f), color = skin.sub)
        Slider(
            value = TextScale.clamp(scale),
            onValueChange = onChangeScale,
            onValueChangeFinished = onCommitScale,
            valueRange = TextScale.MIN..TextScale.MAX,
            steps = TextScale.STEPS,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
        )
        Text("A", fontSize = skin.fs(22f), color = skin.sub)
        Spacer(Modifier.width(10.dp))
        Text(
            TextScale.label(scale),
            fontSize = skin.fs(12f),
            color = if (scale > 1.001f) skin.accentDeep else skin.sub,
            modifier = Modifier.width(38.dp),
        )
    }
}

@Composable
internal fun SectionLabel(text: String) {
    val skin = LocalSkin.current
    Text(
        text,
        fontSize = skin.fs(11f),
        letterSpacing = 0.6.sp,
        color = skin.sub,
        modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
    )
}

@Composable
internal fun ModePill(label: String, active: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Text(
        label,
        fontSize = skin.fs(12.5f),
        color = if (active) skin.onAccent else skin.sub,
        modifier = Modifier
            .background(if (active) skin.accent else skin.codeBg, RoundedCornerShape(100.dp))
            .clickable(enabled = !active) { onClick() }
            .padding(horizontal = 18.dp, vertical = 8.dp),
    )
}

@Composable
private fun RefreshDocRow(refreshing: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = !refreshing, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (refreshing) "正在重新读取…" else "重新读取原文件",
            fontSize = skin.smallSize,
            color = if (refreshing) skin.sub else skin.text,
            modifier = Modifier.weight(1f),
        )
        if (refreshing) {
            CircularProgressIndicator(
                modifier = Modifier.size(skin.ui(14f)),
                strokeWidth = 1.5.dp,
                color = skin.accent,
            )
        } else {
            Icon(
                Icons.Rounded.Refresh,
                contentDescription = null,
                tint = skin.line,
                modifier = Modifier.size(skin.ui(16f)),
            )
        }
    }
}

@Composable
internal fun SheetRow(label: String, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = skin.smallSize, color = skin.text, modifier = Modifier.weight(1f))
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = skin.line,
            modifier = Modifier.size(skin.ui(16f)),
        )
    }
}

@Composable
private fun ReadToolbar(state: UiState, onGenerate: (Int) -> Unit) {
    val skin = LocalSkin.current
    val nextMissing = state.plan?.steps?.indexOfFirst { !state.contents.containsKey(it.n) } ?: -1
    // 都写完了就别留一条只有「已写 25 / 25 步」的空栏占着底部。
    if (nextMissing < 0 || state.offline) return
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "已写 ${state.contents.size} / ${state.stepCount} 步",
            fontSize = skin.fs(12f),
            color = skin.sub,
            modifier = Modifier
                .clip(RoundedCornerShape(100.dp))
                .background(skin.bg.copy(alpha = 0.82f))
                .padding(horizontal = 11.dp, vertical = 5.dp),
        )
        Spacer(Modifier.weight(1f))
        val busy = state.waitingStep >= 0
        Row(
            Modifier
                .clip(RoundedCornerShape(100.dp))
                .background(skin.bg.copy(alpha = 0.82f))
                .clickable(enabled = !busy) { onGenerate(nextMissing) }
                .padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(skin.ui(12f)),
                    strokeWidth = 1.5.dp,
                    color = skin.accent,
                )
                Spacer(Modifier.width(7.dp))
            }
            Text(
                if (busy) "正在写…" else "补写第 ${nextMissing + 1} 步",
                fontSize = skin.fs(12.5f),
                color = if (busy) skin.sub else skin.accent,
            )
        }
    }
}

@Composable
private fun StepBody(
    state: UiState,
    draft: String,
    track: Track,
    field: TextFieldValue,
    onField: (TextFieldValue) -> Unit,
    onFocus: (Boolean) -> Unit,
    onSubmit: (String) -> Unit,
    onFinish: () -> Unit,
    onSimilar: () -> Unit,
    onReview: () -> Unit,
    onRetry: () -> Unit,
    dx: Float,
    contentPad: PaddingValues = PaddingValues(0.dp),
    modifier: Modifier = Modifier,
) {
    val skin = LocalSkin.current
    val brief = state.brief
    val content = state.content
    // 用 canAdvance 而不是 progress.canAdvance：回看时（以及从记录里翻回已过的步）
    // 这道题的 progress 是新的，但这一课里它早就过了，不该再让人答一遍。
    val answered = state.canAdvance
    // 这一节属于哪一章：排在节标题上面，章 > 节，而不是章名落到节正文里
    val chapter = remember(state.plan) {
        state.plan?.let { MdLesson.groupHeaders(it) }
    }?.get(state.progress.idx)

    val scroll = rememberScrollState()
    // 换一步就回到顶部。否则读到长讲义底部再点「下一步」，新一步一进来就停在底部。
    LaunchedEffect(state.progress.idx, state.finished) { scroll.scrollTo(0) }

    Box(modifier) {
        Column(
            Modifier
                .fillMaxSize()
                .offset { IntOffset(dx.roundToInt(), 0) }
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp)
                // 上下栏是浮着的，正文得从它们下面钻过去：留白加倍率滚动，
                // 顶栏那一块不占死，滑到底时上一节还能在最上面露一截。
                .padding(contentPad)
        ) {
        Spacer(Modifier.height(14.dp))
        if (state.finished && !state.isDoc) {
            FinishedView(state, skin, onBack = onFinish, onSimilar = onSimilar, onReview = onReview)
            Spacer(Modifier.height(40.dp))
            return@Column
        }
        if (brief != null) {
            if (!chapter.isNullOrBlank()) {
                ChapterCaption(chapter, skin)
                Spacer(Modifier.height(6.dp))
            }
            Text(
                text = brief.title,
                fontSize = skin.stepTitleSize,
                lineHeight = skin.stepTitleSize * 1.4f,
                fontWeight = skin.stepTitleWeight,
                color = if (skin.style == UiStyle.PRINT) skin.accentDeep else skin.text,
            )
            Spacer(Modifier.height(14.dp))

            if (content != null) {
                Markdown(dropDuplicateTitle(content.blocks.joinToString("\n\n") { it.md }, brief.title))
                if (content.question.prompt.isBlank()) {
                    Spacer(Modifier.height(12.dp))
                    return@Column
                }
                Spacer(Modifier.height(22.dp))
                QuestionCard(
                    content = content,
                    track = track,
                    answered = answered,
                    field = field,
                    grading = state.grading,
                    onPick = onSubmit,
                    onField = onField,
                    onFocus = onFocus,
                    onSubmit = { onSubmit(draft) },
                    skin = skin,
                )
                state.feedback?.let { feedback ->
                    Spacer(Modifier.height(12.dp))
                    FeedbackBlock(feedback.verdict, feedback.text, skin)
                }
                if (answered && content.summary.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        content.summary.forEach { line ->
                            Row {
                                Text("·", fontSize = skin.bodySize * 0.95f, color = skin.accent, modifier = Modifier.width(14.dp))
                                Text(line, fontSize = skin.bodySize * 0.95f, lineHeight = skin.bodyLine * 0.95f, color = skin.sub)
                            }
                        }
                    }
                }
            } else {
                Text(brief.goal, fontSize = skin.bodySize, lineHeight = skin.bodyLine, color = skin.sub)
                Spacer(Modifier.height(12.dp))
                if (state.error != null) {
                    Row(
                        Modifier
                            .background(skin.codeBg, RoundedCornerShape(100.dp))
                            .clickable(onClick = onRetry)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = skin.accent,
                            modifier = Modifier.size(skin.ui(14f)),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("这一步没写出来，重试", fontSize = skin.fs(12.5f), color = skin.accent)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(skin.ui(14f)),
                            strokeWidth = 1.6.dp,
                            color = skin.accent,
                        )
                        Spacer(Modifier.width(9.dp))
                        Text("正在写这一步的讲义…", fontSize = skin.smallSize, color = skin.sub)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StepBottomBar(
    state: UiState,
    showSymbols: Boolean,
    onInsertSymbol: (SymItem) -> Unit,
    onHint: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onAsk: () -> Unit,
) {
    val skin = LocalSkin.current
    // 这一步刚答完（或讲义型没有提问）：提示按钮该收起来
    val solvedNow = state.progress.canAdvance ||
        (state.content?.question?.prompt?.isBlank() == true)
    // 能不能往下走：本次答完，或者这一步之前就过过
    val canNext = state.canAdvance
    val canPrev = state.progress.idx > 0
    val canAsk = state.content != null && state.settings.mode == ChannelMode.DIRECT && state.settings.configured
    val isLast = state.progress.idx == (state.plan?.steps?.lastIndex ?: 0)
    // 底栏所有按键同一尺寸、同一形状。之前上一步 42dp 圆、下一步 50dp 方，
    // 两个键看着像来自两套设计。
    val keyShape = if (skin.pillChoices) CircleShape else RoundedCornerShape(skin.radiusCard)

    // 不再铺一条底色：栏只由按键本身构成，空处让正文透出来。
    Column(Modifier.fillMaxWidth()) {
        // 符号条贴着底栏：输入框就在上面，手不用在屏幕上下两头来回跑。
        if (showSymbols) {
            SymbolStrip(
                onInsert = onInsertSymbol,
                enabled = !state.grading,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 9.dp),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 往回翻：长课里想重看上一节，不该只能开目录。
            BarKey(
                icon = Icons.Rounded.ChevronLeft,
                label = "上一步",
                enabled = canPrev,
                tone = KeyTone.PRIMARY,
                shape = keyShape,
                onClick = onPrev,
            )
            if (!solvedNow) {
                Spacer(Modifier.width(8.dp))
                BarKey(
                    icon = Icons.Rounded.Lightbulb,
                    label = "提示",
                    enabled = state.progress.hintsShown < 3,
                    tone = KeyTone.QUIET,
                    shape = keyShape,
                    onClick = onHint,
                )
            }
            if (canAsk) {
                Spacer(Modifier.width(8.dp))
                BarKey(
                    icon = Icons.AutoMirrored.Rounded.Chat,
                    label = "追问",
                    enabled = true,
                    tone = KeyTone.QUIET,
                    shape = keyShape,
                    onClick = onAsk,
                )
            }
            Spacer(Modifier.weight(1f))
            BarKey(
                icon = if (isLast) Icons.Rounded.Check else Icons.Rounded.ChevronRight,
                label = if (isLast) "完成" else "下一步",
                enabled = canNext,
                tone = KeyTone.PRIMARY,
                shape = keyShape,
                onClick = onNext,
            )
        }
    }
}

/** 底栏按键的两种身份：主行动（两个方向键都是）、只做陪衬的辅助键。 */
private enum class KeyTone { PRIMARY, QUIET }

/**
 * 底栏按键。
 *
 * 前进后退是同一对箭头，填充也一样——都是满的强调色。提示 / 追问只是陪衬，用中性底片。
 */
@Composable
private fun BarKey(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    tone: KeyTone,
    shape: Shape,
    onClick: () -> Unit,
) {
    val skin = LocalSkin.current
    val background = when {
        !enabled -> skin.codeBg
        tone == KeyTone.PRIMARY -> skin.accent
        else -> skin.bg.copy(alpha = 0.78f)
    }
    val tint = when {
        !enabled -> skin.line
        tone == KeyTone.QUIET -> skin.sub
        else -> skin.onAccent
    }
    Box(
        Modifier
            .size(skin.ui(46f))
            .background(background, shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(skin.ui(20f)))
    }
}

@Composable
private fun Segments(total: Int, current: Int, skin: Skin, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (total <= 14) {
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(if (skin.style == UiStyle.PRINT) 4.dp else 5.dp),
            ) {
                repeat(total) { i ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(3.dp)
                            .background(if (i <= current) skin.accent else skin.line, RoundedCornerShape(2.dp))
                    )
                }
            }
        } else {
            // 二十几段细线并排就看不出进度了，退成一条连续进度。
            Box(
                Modifier
                    .weight(1f)
                    .height(3.dp)
                    .background(skin.line, RoundedCornerShape(2.dp))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth((current + 1f) / total.coerceAtLeast(1))
                        .height(3.dp)
                        .background(skin.accent, RoundedCornerShape(2.dp))
                )
            }
        }
    }
}

private fun trackIcon(track: Track) = when (track) {
    Track.CODE -> Icons.Rounded.Code
    Track.MATH -> Icons.Rounded.Functions
    Track.GENERAL -> Icons.AutoMirrored.Rounded.Notes
}

@Composable
private fun QuestionCard(
    content: StepContent,
    track: Track,
    answered: Boolean,
    field: TextFieldValue,
    grading: Boolean,
    onPick: (String) -> Unit,
    onField: (TextFieldValue) -> Unit,
    onFocus: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    skin: Skin,
) {
    val question = content.question
    val chosen = field.text
    val cardShape = RoundedCornerShape(skin.radiusCard)
    Column(
        Modifier
            .fillMaxWidth()
            .background(skin.surface, cardShape)
            .let { base ->
                if (skin.borderWidth > 0.dp) base.border(skin.borderWidth, skin.line, cardShape) else base
            }
            .padding(16.dp)
    ) {
        if (skin.style == UiStyle.PRINT) {
            Row {
                Box(
                    Modifier
                        .width(5.dp)
                        .height((skin.bodySize.value * 2.6f).dp)
                        .background(skin.accent)
                )
                Spacer(Modifier.width(11.dp))
                Text(
                    text = inlineMarkdown(question.prompt, skin),
                    fontSize = skin.bodySize,
                    lineHeight = skin.bodyLine,
                    color = skin.accentDeep,
                )
            }
        } else {
            Text(
                text = inlineMarkdown(question.prompt, skin),
                fontSize = skin.bodySize * 1.03f,
                lineHeight = skin.bodyLine,
                fontWeight = FontWeight.Medium,
                color = skin.text,
            )
        }
        Spacer(Modifier.height(15.dp))

        if (question.kind == "short" || question.kind == "checklist") {
            val multi = question.kind == "checklist"

            Box(
                Modifier
                    .fillMaxWidth()
                    .background(skin.codeBg, RoundedCornerShape(skin.radiusBlock))
                    .padding(horizontal = 13.dp, vertical = 12.dp)
            ) {
                if (chosen.isEmpty()) {
                    Text(
                        text = when {
                            multi -> "用自己的话写两句，按要点说"
                            track == Track.MATH -> "把式子或数值写在这"
                            track == Track.CODE -> "一句话回答，说清为什么"
                            else -> "一句话回答"
                        },
                        fontSize = skin.smallSize,
                        color = skin.sub,
                    )
                }
                BasicTextField(
                    value = field,
                    onValueChange = onField,
                    enabled = !answered && !grading,
                    textStyle = TextStyle(fontSize = skin.bodySize, lineHeight = skin.bodyLine, color = skin.text),
                    cursorBrush = SolidColor(skin.accent),
                    maxLines = if (multi) 6 else 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { onFocus(it.isFocused) },
                )
            }

            // 符号条在底栏：挨着输入框会被键盘顶来顶去，也会把「提交」挤到看不见。
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val canSubmit = !answered && !grading && chosen.isNotBlank()
                val miui = skin.style == UiStyle.MIUI
                val submitBg = when {
                    !canSubmit -> skin.line
                    miui -> skin.accent
                    else -> skin.text
                }
                val submitFg = when {
                    !canSubmit -> skin.sub
                    miui -> skin.onAccent
                    else -> skin.bg
                }
                Box(
                    Modifier
                        .background(
                            submitBg,
                            RoundedCornerShape(if (skin.pillChoices) 100.dp else if (miui) 16.dp else skin.radiusChoice),
                        )
                        .clickable(enabled = canSubmit, onClick = onSubmit)
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text(
                        "提交",
                        fontSize = skin.smallSize,
                        color = submitFg,
                    )
                }
                if (grading) {
                    Spacer(Modifier.width(12.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(skin.ui(13f)),
                        strokeWidth = 1.5.dp,
                        color = skin.accent,
                    )
                    Spacer(Modifier.width(7.dp))
                    Text("看一下", fontSize = skin.fs(11.5f), color = skin.sub)
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(if (skin.style == UiStyle.APPLE) 0.dp else 8.dp)) {
                question.choices.forEach { choice ->
                    ChoiceRow(
                        choice = choice,
                        answered = answered,
                        isAnswer = answered && choice.value == question.answer,
                        isChosen = chosen == choice.value,
                        onClick = { if (!answered) onPick(choice.value) },
                        skin = skin,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(
    choice: Choice,
    answered: Boolean,
    isAnswer: Boolean,
    isChosen: Boolean,
    onClick: () -> Unit,
    skin: Skin,
) {
    val shape = RoundedCornerShape(skin.radiusChoice)
    val background = when {
        isAnswer && skin.filledCorrect -> skin.accent
        isAnswer -> skin.accentSoft
        isChosen && answered -> skin.wrongSoft
        // MIUI 的选项是 Miuix 的次级按钮：浅灰填充、无描边。
        else -> when (skin.style) {
            UiStyle.APPLE -> skin.surface
            UiStyle.MIUI -> skin.codeBg
            else -> skin.bg
        }
    }
    val border = when {
        isAnswer && skin.filledCorrect -> skin.accent
        isAnswer -> skin.accent
        isChosen && answered -> skin.wrong
        else -> skin.line
    }
    val textColor = when {
        isAnswer && skin.filledCorrect -> skin.onAccent
        isAnswer -> skin.accentDeep
        isChosen && answered -> skin.wrong
        else -> skin.text
    }
    val showBorder = skin.borderWidth > 0.dp || skin.style == UiStyle.APPLE

    Box(
        Modifier
            .fillMaxWidth()
            .background(background, shape)
            .let { base -> if (showBorder) base.border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, border, shape) else base }
            .clickable(enabled = !answered, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = if (skin.style == UiStyle.MATERIAL) 13.dp else 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = inlineMarkdown(choice.label, skin),
                fontSize = skin.bodySize,
                lineHeight = skin.bodyLine,
                color = textColor,
                modifier = Modifier.weight(1f),
            )
            if (isAnswer) {
                Text("✓", fontSize = skin.bodySize, color = if (skin.filledCorrect) skin.onAccent else skin.accent)
            }
        }
    }
}

@Composable
private fun FeedbackBlock(verdict: Verdict, text: String, skin: Skin) {
    // 三档而不是两档：连错三次公布答案既不是「答对」也不该按「答错」的红字骂人。
    val tone = when (verdict) {
        Verdict.CORRECT -> if (skin.style == UiStyle.PRINT) skin.amber else skin.accent
        Verdict.PARTIAL -> skin.amber
        Verdict.WRONG -> skin.wrong
    }
    val soft = when (verdict) {
        Verdict.CORRECT -> if (skin.style == UiStyle.PRINT) skin.amberSoft else skin.okSoft
        Verdict.PARTIAL -> skin.amberSoft
        Verdict.WRONG -> skin.wrongSoft
    }
    val ink = when (verdict) {
        Verdict.CORRECT -> if (skin.style == UiStyle.PRINT) skin.text else skin.accentDeep
        Verdict.PARTIAL -> skin.text
        Verdict.WRONG -> skin.wrong
    }
    if (skin.style == UiStyle.PRINT) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(soft)
        ) {
            Box(
                Modifier
                    .width(5.dp)
                    .height((skin.bodySize.value * 4f).dp)
                    .background(tone)
            )
            Text(
                text = text,
                fontSize = skin.bodySize * 0.97f,
                lineHeight = skin.bodyLine,
                color = ink,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    } else {
        Text(
            text = text,
            fontSize = skin.bodySize * 0.97f,
            lineHeight = skin.bodyLine,
            color = ink,
            modifier = Modifier
                .fillMaxWidth()
                .background(soft, RoundedCornerShape(skin.radiusChoice))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun FinishedView(
    state: UiState,
    skin: Skin,
    onBack: () -> Unit,
    onSimilar: () -> Unit,
    onReview: () -> Unit,
) {
    val plan = state.plan
    Column {
        Text(
            "走完了。",
            fontSize = skin.heroSize,
            lineHeight = skin.heroSize * 1.35f,
            fontWeight = FontWeight.Bold,
            color = skin.text,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            if (state.isDoc) {
                "读完了 ${plan?.steps?.size ?: 0} 节。"
            } else {
                "这道题被拆成 ${plan?.steps?.size ?: 0} 步，答对 ${state.solved} 次、答错 ${state.wrongs} 次。"
            },
            fontSize = skin.bodySize,
            lineHeight = skin.bodyLine,
            color = skin.sub,
        )
        if (plan != null) {
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Category.tagsOf(plan).forEach { tag ->
                    Text(
                        tag,
                        fontSize = skin.fs(10.5f),
                        color = skin.accentDeep,
                        modifier = Modifier
                            .background(skin.accentSoft, RoundedCornerShape(100.dp))
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        if (!plan?.knowledge.isNullOrEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                plan?.knowledge?.forEach { k ->
                    Row {
                        Text("·", fontSize = skin.bodySize * 0.95f, color = skin.accent, modifier = Modifier.width(14.dp))
                        Text(k, fontSize = skin.bodySize * 0.95f, color = skin.sub)
                    }
                }
            }
        }
        Spacer(Modifier.height(26.dp))
        // 走完了不等于看不了了。讲义都在记录里，给一个回看的入口——
        // 之前这一屏只有「再来一道」和「换一道」，想翻回去看看第 3 步怎么推的，没有路。
        Box(
            Modifier
                .fillMaxWidth()
                .background(skin.codeBg, RoundedCornerShape(if (skin.pillChoices) 100.dp else skin.radiusCard))
                .clickable(onClick = onReview)
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "回看这 ${plan?.steps?.size ?: 0} ${if (state.isDoc) "节" else "步"}",
                fontSize = skin.bodySize * 0.95f,
                color = skin.text,
            )
        }
        Spacer(Modifier.height(10.dp))
        // 走完不是终点：要么换一道新的，要么照着这道再来一道同类型的。
        val canSimilar = !state.isDoc &&
            state.settings.mode == ChannelMode.DIRECT &&
            state.settings.configured
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (canSimilar) {
                Box(
                    Modifier
                        .weight(1f)
                        .background(skin.accentSoft, RoundedCornerShape(if (skin.pillChoices) 100.dp else skin.radiusCard))
                        .clickable(onClick = onSimilar)
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "练一道同类的",
                        fontSize = skin.bodySize * 0.95f,
                        color = skin.accentDeep,
                    )
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .background(skin.accent, RoundedCornerShape(if (skin.pillChoices) 100.dp else skin.radiusCard))
                    .clickable(onClick = onBack)
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (state.isDoc) "回首页" else "换一道题",
                    fontSize = skin.bodySize * 0.95f,
                    color = skin.onAccent,
                )
            }
        }
    }
}
