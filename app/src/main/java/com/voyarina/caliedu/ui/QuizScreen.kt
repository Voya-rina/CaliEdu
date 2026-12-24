package com.voyarina.caliedu.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voyarina.caliedu.QuizRecord
import com.voyarina.caliedu.QuizSession
import com.voyarina.caliedu.core.QuizOption
import com.voyarina.caliedu.core.QuizQuestion
import com.voyarina.caliedu.core.QuizType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 答题分支的刷题页：和 md 阅读器同一套骨架——
 * 顶栏点标题开目录、下面是分段进度线、正文跟手左右滑动翻题、底部只留上一题/下一题。
 * 选择/判断题按下选项即判定，多选勾好后按确认提交，填空可回车或按底部确认；
 * 拿不准的题点「不确定」直接按答错收进错题本。
 */
@Composable
fun QuizScreen(
    session: QuizSession?,
    onSelect: (String) -> Unit,
    onUnsure: () -> Unit,
    onClearQuestion: () -> Unit,
    onSubmit: (String?) -> Unit,
    onReveal: () -> Unit,
    onSelfGrade: (Boolean) -> Unit,
    onRedo: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onJump: (Int) -> Unit,
    onToggleQuickRead: () -> Unit,
    textScale: Float,
    autoNextMs: Long,
    quizBar: Boolean,
    onScale: (Float) -> Unit,
    onScaleCommit: () -> Unit,
    onQuizBar: (Boolean) -> Unit,
    onAutoNext: (Long) -> Unit,
    onExportRecord: () -> Unit,
    onCopyRecord: () -> Unit,
    onBack: () -> Unit,
    onRestart: () -> Unit,
    onRetryWrong: () -> Unit,
    onClose: () -> Unit,
) {
    val skin = LocalSkin.current
    var dirOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmRestart by remember { mutableStateOf(false) }
    if (session == null) {
        Box(Modifier.fillMaxSize().background(skin.bg), contentAlignment = Alignment.Center) {
            Text("没有正在做的题。", fontSize = skin.smallSize, color = skin.sub)
        }
        return
    }

    val dx = remember { Animatable(0f) }
    var turning by remember { mutableStateOf(false) }
    var bodyWidth by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    val question = session.current

    fun slideTo(target: Float, spec: androidx.compose.animation.core.AnimationSpec<Float>) {
        scope.launch { runCatching { dx.animateTo(target, spec) } }
    }

    fun turnTo(dir: Int, allowed: Boolean, width: Float, action: () -> Unit) {
        if (turning) return
        val w = if (width > 0f) width else 1080f
        if (!allowed) {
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
                dx.snapTo(dir * w * 0.44f)
                dx.animateTo(0f, tween(210, easing = LinearOutSlowInEasing))
            }
            turning = false
        }
    }

    val canPrev = session.index > 0 && !session.finished
    // 没做的题也能直接往后翻。
    val canNext = !session.finished && session.index < session.total - 1

    // 答对了停一会儿自动翻到下一题；中途手动翻走或切速读会取消。时长可在答题器设置里调。
    LaunchedEffect(session.key, session.index, session.autoNext, session.currentAnswer?.correct, session.finished, session.quickRead, autoNextMs, settingsOpen, confirmClear) {
        if (!settingsOpen && !confirmClear && autoNextMs > 0 && session.autoNext && session.currentAnswer?.correct == true && !session.finished && !session.quickRead) {
            delay(autoNextMs)
            if (!turning) turnTo(1, true, bodyWidth.toFloat(), onNext)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
            .imePadding()
    ) {
        QuizTopBar(
            session = session,
            quizBar = quizBar,
            onBack = onBack,
            onOpenDir = { dirOpen = true },
            onToggleQuickRead = onToggleQuickRead,
            onSettings = { settingsOpen = true },
        )

        if (!session.finished && !session.quickRead) {
            QuizSegments(total = session.total, current = session.index) { dirOpen = true }
        }

        if (session.finished) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                QuizFinished(
                    modifier = Modifier.fillMaxSize(),
                    session = session,
                    onRestart = { confirmRestart = true },
                    onRetryWrong = onRetryWrong,
                    onClose = onClose,
                )
            }
        } else if (session.quickRead) {
            QuickReadList(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                session = session,
                onOpen = onJump,
            )
        } else if (question != null) {
            var botH by remember { mutableIntStateOf(0) }
            val botPad = with(LocalDensity.current) { botH.toDp() }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .onSizeChanged { bodyWidth = it.width }
                        .pointerInput(session.key, session.index, session.currentAnswer, session.finished) {
                            var total = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { total = 0f },
                                onHorizontalDrag = { change, amount ->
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
                    QuestionBody(
                        session = session,
                        question = question,
                        dx = dx.value,
                        contentPad = PaddingValues(bottom = botPad),
                        onSelect = onSelect,
                        onUnsure = onUnsure,
                        onSubmit = onSubmit,
                        onReveal = onReveal,
                        onRedo = onRedo,
                    )
                }

                // 侧边点按翻页：未作答时只留屏幕下方空白那一截，免得点选项时误触；
                // 作答后整条左右边缘都能上下页。
                val sideHeight = if (session.currentAnswer != null) Modifier.fillMaxHeight() else Modifier.fillMaxHeight(0.4f)
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .width(32.dp)
                        .then(sideHeight)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { turnTo(-1, canPrev, bodyWidth.toFloat(), onPrev) }
                )
                val confirmPending = question.type == QuizType.MULTIPLE &&
                    session.currentAnswer == null && session.selected.isNotBlank()
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .width(32.dp)
                        .then(sideHeight)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (confirmPending) onSubmit(null)
                            else turnTo(1, true, bodyWidth.toFloat(), onNext)
                        }
                )

                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .onSizeChanged { botH = it.height }
                ) {
                    QuizBottomBar(
                        session = session,
                        question = question,
                        onPrev = { turnTo(-1, canPrev, bodyWidth.toFloat(), onPrev) },
                        onNext = { turnTo(1, canNext, bodyWidth.toFloat(), onNext) },
                        onSubmit = onSubmit,
                        onReveal = onReveal,
                        onSelfGrade = onSelfGrade,
                    )
                }
            }
        }
    }

    if (dirOpen) {
        QuizDirectorySheet(
            session = session,
            onPick = { index ->
                dirOpen = false
                onJump(index)
            },
            onDismiss = { dirOpen = false },
        )
    }

    if (settingsOpen) {
        QuizSettingsSheet(
            scale = textScale,
            quickRead = session.quickRead,
            quizBar = quizBar,
            autoNextMs = autoNextMs,
            finished = session.finished,
            hasRecord = session.currentAnswer != null || session.revealedNow,
            onChangeScale = onScale,
            onCommitScale = onScaleCommit,
            onToggleQuickRead = {
                settingsOpen = false
                onToggleQuickRead()
            },
            onQuizBar = onQuizBar,
            onAutoNext = onAutoNext,
            onAskClearQuestion = {
                settingsOpen = false
                confirmClear = true
            },
            onExportRecord = {
                settingsOpen = false
                onExportRecord()
            },
            onCopyRecord = {
                settingsOpen = false
                onCopyRecord()
            },
            onDismiss = { settingsOpen = false },
        )
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "清空本题记录",
            message = "这道题的作答会清掉、回到未作答状态；答错记进错题本的那条也会一并撤掉。",
            confirmText = "清空",
            onConfirm = {
                confirmClear = false
                onClearQuestion()
            },
            onDismiss = { confirmClear = false },
        )
    }

    if (confirmRestart) {
        ConfirmDialog(
            title = "重新开始这一轮",
            message = "本轮的所有作答和进度会清空，从第 1 题重新开始；错题本不受影响。",
            confirmText = "重新开始",
            onConfirm = {
                confirmRestart = false
                onRestart()
            },
            onDismiss = { confirmRestart = false },
        )
    }
}

@Composable
private fun QuizTopBar(
    session: QuizSession,
    quizBar: Boolean,
    onBack: () -> Unit,
    onOpenDir: () -> Unit,
    onToggleQuickRead: () -> Unit,
    onSettings: () -> Unit,
) {
    val skin = LocalSkin.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 6.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                tint = skin.accent,
                modifier = Modifier.size(skin.ui(20f)),
            )
        }
        Column(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(skin.radiusChoice))
                .clickable(enabled = !session.finished, onClick = onOpenDir)
                .padding(vertical = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    session.title,
                    fontSize = skin.smallSize,
                    fontWeight = FontWeight.Medium,
                    color = skin.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(4.dp))
                if (!session.finished) {
                    Icon(
                        Icons.Rounded.ExpandMore,
                        contentDescription = "目录",
                        tint = skin.sub.copy(alpha = 0.5f),
                        modifier = Modifier.size(skin.ui(13f)),
                    )
                }
            }
            val typeLabel = session.current?.type?.label.orEmpty()
            val meta = if (session.finished) {
                "本轮结束 · 答对 ${session.correctCount} / ${session.total}"
            } else if (session.quickRead) {
                "速读 · ${session.total} 题 · 点题回到单步"
            } else buildString {
                append("第 ${session.index + 1} / ${session.total} 题")
                if (typeLabel.isNotBlank()) append(" · ").append(typeLabel)
                if (session.answered > 0) append(" · 已答 ${session.answered}")
            }
            Text(
                text = meta,
                fontSize = skin.fs(11.5f),
                color = skin.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!session.finished && quizBar) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleQuickRead),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (session.quickRead) Icons.Rounded.ViewAgenda else Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = if (session.quickRead) "回到单步" else "速读",
                    tint = if (session.quickRead) skin.accent else skin.sub,
                    modifier = Modifier.size(skin.ui(20f)),
                )
            }
        }
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onSettings),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Settings,
                contentDescription = "答题设置",
                tint = skin.sub,
                modifier = Modifier.size(skin.ui(20f)),
            )
        }
        Spacer(Modifier.width(6.dp))
    }
}

/**
 * 答题器设置：字号、单步/速读、顶栏速读开关、答对自动跳转时长、导出学习记录。
 * 和 md 阅读器的齿轮面板同一套骨架。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuizSettingsSheet(
    scale: Float,
    quickRead: Boolean,
    quizBar: Boolean,
    autoNextMs: Long,
    finished: Boolean,
    hasRecord: Boolean,
    onChangeScale: (Float) -> Unit,
    onCommitScale: () -> Unit,
    onToggleQuickRead: () -> Unit,
    onQuizBar: (Boolean) -> Unit,
    onAutoNext: (Long) -> Unit,
    onAskClearQuestion: () -> Unit,
    onExportRecord: () -> Unit,
    onCopyRecord: () -> Unit,
    onDismiss: () -> Unit,
) {
    val skin = LocalSkin.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            SectionLabel("字号")
            ScaleRow(scale = scale, onChangeScale = onChangeScale, onCommitScale = onCommitScale)

            if (!finished) {
                Spacer(Modifier.height(16.dp))
                SectionLabel("阅读方式")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ModePill("单步", active = !quickRead) { onToggleQuickRead() }
                    Spacer(Modifier.width(8.dp))
                    ModePill("速读", active = quickRead) { onToggleQuickRead() }
                    Spacer(Modifier.weight(1f))
                    SkinSwitch(checked = quizBar, onCheckedChange = onQuizBar)
                }

                Spacer(Modifier.height(16.dp))
                SectionLabel("答题")
                SheetAutoNextRow(value = autoNextMs, onPick = onAutoNext)
                Spacer(Modifier.height(2.dp))
                ClearQuestionRow(enabled = hasRecord, onClick = onAskClearQuestion)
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
                    SheetRow("导出学习记录 Markdown", onExportRecord)
                    SheetRow("复制当前进度", onCopyRecord)
                }
            }
            Spacer(Modifier.height(26.dp))
        }
    }
}

@Composable
private fun ClearQuestionRow(enabled: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(skin.radiusChoice))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "清空本题记录",
            fontSize = skin.smallSize,
            color = if (enabled) skin.wrong else skin.line,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.Rounded.DeleteOutline,
            contentDescription = null,
            tint = if (enabled) skin.wrong else skin.line,
            modifier = Modifier.size(skin.ui(17f)),
        )
    }
}

@Composable
private fun QuizSegments(total: Int, current: Int, onClick: () -> Unit) {
    val skin = LocalSkin.current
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

@Composable
private fun QuestionBody(
    session: QuizSession,
    question: QuizQuestion,
    dx: Float,
    contentPad: PaddingValues,
    onSelect: (String) -> Unit,
    onUnsure: () -> Unit,
    onSubmit: (String?) -> Unit,
    onReveal: () -> Unit,
    onRedo: () -> Unit,
) {
    val skin = LocalSkin.current
    val record = session.currentAnswer
    val answered = record != null
    val isJudge = question.type == QuizType.JUDGE
    val isOpen = question.type == QuizType.FILL || question.type == QuizType.ESSAY
    val options = when {
        question.options.isNotEmpty() -> question.options
        isJudge -> listOf(QuizOption("√", "正确"), QuizOption("×", "错误"))
        else -> emptyList()
    }
    val correctKeys = if (isJudge) listOf(question.answer) else question.correctKeys

    val scroll = rememberScrollState()
    LaunchedEffect(session.index) { scroll.scrollTo(0) }

    Column(
        Modifier
            .fillMaxSize()
            .offset { IntOffset(dx.roundToInt(), 0) }
            .verticalScroll(scroll)
            .padding(horizontal = 20.dp)
            .padding(contentPad)
    ) {
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                question.type.label,
                fontSize = skin.fs(11f),
                fontWeight = FontWeight.Medium,
                color = skin.accentDeep,
                modifier = Modifier
                    .background(skin.accentSoft, RoundedCornerShape(100.dp))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            )
            if (question.source.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    question.source,
                    fontSize = skin.fs(11f),
                    color = skin.sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (question.id.isNotBlank()) {
                Spacer(Modifier.weight(1f))
                Text(question.id, fontSize = skin.fs(11f), color = skin.sub)
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = inlineMarkdown(question.stem, skin),
            fontSize = skin.fs(16.5f),
            lineHeight = skin.fs(27f),
            color = skin.text,
            fontWeight = FontWeight.Medium,
        )

        if (question.attachments.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "附件 · ${question.attachments}",
                fontSize = skin.fs(11.5f),
                color = skin.sub,
            )
        }

        Spacer(Modifier.height(16.dp))
        when {
            isOpen -> {
                OpenAnswerBlock(
                    question = question,
                    revealed = session.revealedNow || answered,
                    onReveal = onReveal,
                )
            }

            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { opt ->
                        val chosen = if (question.type == QuizType.MULTIPLE) {
                            val letters = if (answered) record?.response.orEmpty() else session.selected
                            letters.contains(opt.key)
                        } else {
                            answered && record?.response == opt.key
                        }
                        val isAnswer = answered && opt.key in correctKeys
                        val isWrongPick = answered && chosen && !isAnswer
                        val shape = RoundedCornerShape(skin.radiusChoice)
                        val background = when {
                            isAnswer && skin.filledCorrect -> skin.accent
                            isAnswer -> skin.accentSoft
                            isWrongPick -> skin.wrongSoft
                            chosen -> skin.accentSoft
                            else -> when (skin.style) {
                                UiStyle.APPLE -> skin.surface
                                UiStyle.MIUI -> skin.codeBg
                                else -> skin.bg
                            }
                        }
                        val borderColor = when {
                            isAnswer -> skin.accent
                            isWrongPick -> skin.wrong
                            chosen -> skin.accent
                            else -> skin.line
                        }
                        val textColor = when {
                            isAnswer && skin.filledCorrect -> skin.onAccent
                            isAnswer -> skin.accentDeep
                            isWrongPick -> skin.wrong
                            chosen -> skin.accentDeep
                            else -> skin.text
                        }
                        val showBorder = skin.borderWidth > 0.dp || skin.style == UiStyle.APPLE || chosen || isAnswer || isWrongPick
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(background, shape)
                                .then(
                                    if (showBorder) Modifier.border(
                                        if (chosen || isAnswer || isWrongPick) maxOf(skin.borderWidth, 1.dp)
                                        else (if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp),
                                        borderColor,
                                        shape,
                                    ) else Modifier
                                )
                                .clickable(enabled = !answered) { onSelect(opt.key) }
                                .padding(horizontal = 14.dp, vertical = if (skin.style == UiStyle.MATERIAL) 13.dp else 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                opt.key,
                                fontSize = skin.fs(13f),
                                fontWeight = FontWeight.Bold,
                                color = if (isAnswer && skin.filledCorrect) skin.onAccent else if (chosen || isAnswer) textColor else skin.sub,
                                modifier = Modifier.width(24.dp),
                            )
                            Text(
                                text = inlineMarkdown(opt.text, skin),
                                fontSize = skin.bodySize,
                                lineHeight = skin.bodyLine,
                                color = textColor,
                                modifier = Modifier.weight(1f),
                            )
                            if (isAnswer) {
                                Text(
                                    "✓",
                                    fontSize = skin.bodySize,
                                    color = if (skin.filledCorrect) skin.onAccent else skin.accent,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            } else if (isWrongPick) {
                                Text(
                                    "✕",
                                    fontSize = skin.bodySize,
                                    color = skin.wrong,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 选项（或填空/简答的作答区）下面：「不确定」直接按答错收进错题本
        if (!answered && !(isOpen && session.revealedNow)) {
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                QuizUnsureButton(onClick = onUnsure)
            }
        }

        val showFeedback = answered
        if (showFeedback) {
            Spacer(Modifier.height(18.dp))
            FeedbackBlock(question = question, session = session)
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                QuizPillButton("点错了", primary = false, height = 42f, onClick = onRedo)
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun QuizBottomBar(
    session: QuizSession,
    question: QuizQuestion,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSubmit: (String?) -> Unit,
    onReveal: () -> Unit,
    onSelfGrade: (Boolean) -> Unit,
) {
    val skin = LocalSkin.current
    val answered = session.currentAnswer != null
    val isOpen = question.type == QuizType.FILL || question.type == QuizType.ESSAY
    val keyShape = if (skin.pillChoices) CircleShape else RoundedCornerShape(skin.radiusCard)
    val allAnswered = session.answers.isNotEmpty() && session.answers.all { it != null }
    val isLast = session.index == session.total - 1

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuizBarKey(
            icon = Icons.Rounded.ChevronLeft,
            label = "上一题",
            enabled = session.index > 0,
            shape = keyShape,
            onClick = onPrev,
        )
        Spacer(Modifier.weight(1f))

        when {
            isOpen && session.revealedNow && !answered -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuizPillButton("没记住", primary = false, height = 46f) { onSelfGrade(false) }
                    QuizPillButton("记住了", primary = true, height = 46f) { onSelfGrade(true) }
                }
            }

            isOpen && !answered -> {
                QuizBarKey(
                    icon = Icons.Rounded.Visibility,
                    label = "看答案",
                    enabled = true,
                    shape = keyShape,
                    onClick = onReveal,
                )
            }

            !answered && question.type == QuizType.MULTIPLE -> {
                QuizBarKey(
                    icon = Icons.Rounded.Check,
                    label = "确认",
                    enabled = session.selected.isNotBlank(),
                    shape = keyShape,
                    onClick = { onSubmit(null) },
                )
            }

            else -> {
                QuizBarKey(
                    icon = if (isLast && allAnswered) Icons.Rounded.Check else Icons.Rounded.ChevronRight,
                    label = if (isLast && allAnswered) "完成" else "下一题",
                    enabled = true,
                    shape = keyShape,
                    onClick = onNext,
                )
            }
        }
    }
}

@Composable
private fun OpenAnswerBlock(
    question: QuizQuestion,
    revealed: Boolean,
    onReveal: () -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusBlock)
    val answer = openAnswer(question)
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (revealed) skin.accentSoft else skin.codeBg, shape)
            .border(
                if (revealed) 0.75.dp else 0.5.dp,
                if (revealed) skin.accent.copy(alpha = 0.4f) else skin.line,
                shape,
            )
            .clip(shape)
            .then(if (revealed) Modifier else Modifier.clickable(onClick = onReveal))
    ) {
        if (!revealed) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp)) {
                listOf(0.86f, 0.62f, 0.74f).forEach { w ->
                    Box(
                        Modifier
                            .fillMaxWidth(w)
                            .height(13.dp)
                            .background(skin.line.copy(alpha = 0.55f), RoundedCornerShape(5.dp))
                    )
                    Spacer(Modifier.height(7.dp))
                }
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Visibility,
                        contentDescription = null,
                        tint = skin.accent,
                        modifier = Modifier.size(skin.ui(15f)),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "点击显示答案",
                        fontSize = skin.fs(12.5f),
                        fontWeight = FontWeight.Medium,
                        color = skin.accentDeep,
                    )
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 14.dp)) {
                Text(
                    text = inlineMarkdown(answer, skin),
                    fontSize = skin.fs(15f),
                    lineHeight = skin.fs(25f),
                    color = skin.text,
                )
            }
        }
    }
}

private fun openAnswer(q: QuizQuestion): String {
    if (q.type == QuizType.FILL) {
        val blanks = q.answerBlanks
        if (!blanks.isNullOrEmpty()) {
            return if (blanks.size > 1) blanks.mapIndexed { i, v -> "${i + 1}. $v" }.joinToString("\n")
            else blanks.first()
        }
        return q.answer
    }
    return q.answer
}

@Composable
private fun QuizBarKey(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
) {
    val skin = LocalSkin.current
    Box(
        Modifier
            .size(skin.ui(46f))
            .background(if (enabled) skin.accent else skin.codeBg, shape)
            .then(if (enabled) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) skin.onAccent else skin.line,
            modifier = Modifier.size(skin.ui(20f)),
        )
    }
}

/** 「不确定」：不猜，直接按答错收进错题本。 */
@Composable
private fun QuizUnsureButton(onClick: () -> Unit) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusChoice)
    Row(
        Modifier
            .height(skin.ui(48f))
            .background(skin.codeBg, shape)
            .border(1.dp, skin.line, shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.HelpOutline,
            contentDescription = null,
            tint = skin.accent,
            modifier = Modifier.size(skin.ui(21f)),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            "不确定，加入错题本",
            fontSize = skin.fs(14.5f),
            fontWeight = FontWeight.Medium,
            color = skin.accentDeep,
            maxLines = 1,
        )
    }
}

@Composable
private fun QuizPillButton(
    label: String,
    primary: Boolean,
    height: Float = 42f,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(100.dp)
    Box(
        modifier
            .height(skin.ui(height))
            .background(if (primary) skin.accent else skin.codeBg, shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = skin.fs(13.5f),
            fontWeight = if (primary) FontWeight.Medium else FontWeight.Normal,
            color = if (primary) skin.onAccent else skin.accentDeep,
            maxLines = 1,
        )
    }
}

@Composable
private fun FeedbackBlock(question: QuizQuestion, session: QuizSession) {
    val skin = LocalSkin.current
    val record = session.currentAnswer
    val isOpen = question.type == QuizType.FILL || question.type == QuizType.ESSAY
    val graded = record != null
    val ok = record?.correct == true
    val tone = if (!graded || ok) skin.accent else skin.wrong
    val soft = if (!graded) skin.accentSoft else if (ok) skin.okSoft else skin.wrongSoft
    val shape = RoundedCornerShape(skin.radiusBlock)
    Column(
        Modifier
            .fillMaxWidth()
            .background(soft, shape)
            .border(0.5.dp, tone.copy(alpha = 0.25f), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (!graded || ok) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                contentDescription = null,
                tint = tone,
                modifier = Modifier.size(skin.ui(18f)),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                when {
                    isOpen && !graded -> "参考答案"
                    isOpen -> if (ok) "记住了" else "没记住"
                    ok -> "答对了"
                    else -> "答错了"
                },
                fontSize = skin.fs(14f),
                fontWeight = FontWeight.Bold,
                color = tone,
                modifier = Modifier.weight(1f),
            )
            if (!ok && !isOpen) {
                Text(
                    "正确答案 · ${answerText(question)}",
                    fontSize = skin.fs(12.5f),
                    fontWeight = FontWeight.Medium,
                    color = tone,
                )
            }
        }
        if (question.analysis.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text("解析", fontSize = skin.fs(11f), fontWeight = FontWeight.Medium, color = skin.sub)
            Spacer(Modifier.height(3.dp))
            Text(
                text = inlineMarkdown(question.analysis, skin),
                fontSize = skin.fs(13.5f),
                lineHeight = skin.fs(22f),
                color = skin.text,
            )
        }
        if (question.note.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "备注 · ${question.note}",
                fontSize = skin.fs(11.5f),
                lineHeight = skin.fs(18f),
                color = skin.sub,
            )
        }
    }
}

internal fun answerText(q: QuizQuestion): String {
    if (q.type == QuizType.FILL) {
        val blanks = q.answerBlanks
        if (!blanks.isNullOrEmpty() && blanks.size > 1) {
            return blanks.mapIndexed { i, v -> "${i + 1}.$v" }.joinToString("  ")
        }
        return blanks?.firstOrNull() ?: q.answer
    }
    return when (q.type) {
        QuizType.JUDGE -> if (q.answer == "√") "√ 正确" else "× 错误"
        else -> q.answer
    }
}

@Composable
private fun QuizFinished(
    modifier: Modifier,
    session: QuizSession,
    onRestart: () -> Unit,
    onRetryWrong: () -> Unit,
    onClose: () -> Unit,
) {
    val skin = LocalSkin.current
    val total = session.total
    val correct = session.correctCount
    val wrong = total - correct
    val percent = if (total > 0) (correct * 100f / total).toInt() else 0
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 26.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(skin.ui(84f))
                .background(skin.accentSoft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "$percent%",
                fontSize = skin.fs(24f),
                fontWeight = FontWeight.Bold,
                color = skin.accentDeep,
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "答对 $correct / $total",
            fontSize = skin.stepTitleSize,
            fontWeight = FontWeight.Bold,
            color = skin.text,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (wrong == 0) "全对，这一组可以过了。" else "错了 $wrong 道，可以只重刷错题。",
            fontSize = skin.smallSize,
            color = skin.sub,
        )

        Spacer(Modifier.height(22.dp))
        if (wrong > 0) {
            QuizPillButton(
                "只刷错题 $wrong",
                primary = true,
                modifier = Modifier.fillMaxWidth(),
                onClick = onRetryWrong,
            )
            Spacer(Modifier.height(10.dp))
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            QuizPillButton("返回题库", primary = false, modifier = Modifier.weight(1f), onClick = onClose)
            QuizPillButton("再来一遍", primary = false, modifier = Modifier.weight(1f), onClick = onRestart)
        }

        val wrongItems = session.questions.filterIndexed { index, _ -> session.answerAt(index)?.correct == false }
        if (wrongItems.isNotEmpty()) {
            Spacer(Modifier.height(26.dp))
            Text(
                "错题",
                fontSize = skin.fs(12f),
                fontWeight = FontWeight.Medium,
                color = skin.sub,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                wrongItems.forEach { q ->
                    val shape = RoundedCornerShape(skin.radiusBlock)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(skin.surface, shape)
                            .skinBorder(skin, skin.line, shape)
                            .padding(horizontal = 13.dp, vertical = 11.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                q.type.label,
                                fontSize = skin.fs(10.5f),
                                fontWeight = FontWeight.Medium,
                                color = skin.accentDeep,
                                modifier = Modifier
                                    .background(skin.accentSoft, RoundedCornerShape(100.dp))
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(q.id, fontSize = skin.fs(11f), color = skin.sub)
                            Spacer(Modifier.weight(1f))
                            if (q.type != QuizType.ESSAY) {
                                Text(
                                    "答案 ${answerText(q)}",
                                    fontSize = skin.fs(11.5f),
                                    color = skin.sub,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1.2f, fill = false),
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = inlineMarkdown(q.stem, skin),
                            fontSize = skin.smallSize,
                            lineHeight = skin.fs(21f),
                            color = skin.text,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuizDirectorySheet(
    session: QuizSession,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val skin = LocalSkin.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        if (session.index > 0) runCatching { listState.scrollToItem(session.index) }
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
                .fillMaxWidth()
                .fillMaxHeight(0.94f)
                .padding(horizontal = 20.dp)
        ) {
            if (session.title.isNotBlank()) {
                Text(
                    session.title,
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
                    "${session.total} 题 · 已答 ${session.answered}",
                    fontSize = skin.fs(11.5f),
                    color = skin.sub,
                )
            }
            Spacer(Modifier.height(8.dp))

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                itemsIndexed(session.questions) { index, q ->
                    val record = session.answerAt(index)
                    val current = index == session.index
                    QuizOutlineRow(
                        index = index,
                        question = q,
                        current = current,
                        record = record,
                        onClick = { onPick(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuizOutlineRow(
    index: Int,
    question: QuizQuestion,
    current: Boolean,
    record: QuizRecord?,
    onClick: () -> Unit,
) {
    val skin = LocalSkin.current
    val box = skin.ui(24f)
    val shape = RoundedCornerShape(skin.radiusChoice)
    val correct = record?.correct == true
    val wrong = record?.correct == false
    val framed = current || wrong
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 1.dp)
            .background(
                when {
                    current -> skin.accentSoft
                    correct -> skin.accentSoft.copy(alpha = 0.45f)
                    wrong -> skin.wrongSoft
                    else -> skin.bg
                },
                shape,
            )
            .then(
                if (!framed) Modifier else Modifier.border(
                    if (current) 1.5.dp else 0.5.dp,
                    if (wrong && !current) skin.wrong.copy(alpha = 0.6f) else skin.accent,
                    shape,
                )
            )
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val label = "${index + 1}"
        val long = label.length > 2
        Box(
            Modifier
                .height(box)
                .widthIn(min = box)
                .background(
                    when {
                        current -> skin.accent
                        correct -> skin.accentSoft
                        wrong -> skin.wrongSoft
                        else -> skin.codeBg
                    },
                    RoundedCornerShape(box * 0.28f),
                )
                .padding(horizontal = if (long) 5.dp else 0.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                fontSize = skin.fs(if (long) 10.5f else 12f),
                fontWeight = FontWeight.Bold,
                color = when {
                    current -> skin.onAccent
                    correct -> skin.accent
                    wrong -> skin.wrong
                    else -> skin.sub
                },
            )
        }
        Spacer(Modifier.width(9.dp))
        Text(
            text = inlineMarkdown(question.stem.replace('\n', ' '), skin),
            fontSize = skin.smallSize,
            color = if (current) skin.accentDeep else skin.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (record != null) {
            Spacer(Modifier.width(6.dp))
            Icon(
                if (correct) Icons.Rounded.Check else Icons.Rounded.Cancel,
                contentDescription = if (correct) "答对" else "答错",
                tint = if (correct) skin.accent else skin.wrong,
                modifier = Modifier.size(skin.ui(14f)),
            )
        }
    }
}

@Composable
private fun QuickReadList(
    modifier: Modifier,
    session: QuizSession,
    onOpen: (Int) -> Unit,
) {
    LazyColumn(
        modifier = modifier.padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(session.questions, key = { index, q -> "$index-${q.id}" }) { index, q ->
            QuickReadCard(
                index = index,
                question = q,
                record = session.answerAt(index),
                onClick = { onOpen(index) },
            )
        }
    }
}

@Composable
private fun QuickReadCard(
    index: Int,
    question: QuizQuestion,
    record: QuizRecord?,
    onClick: () -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusBlock)
    val isJudge = question.type == QuizType.JUDGE
    val correctKeys = if (isJudge) listOf(question.answer) else question.correctKeys
    val options = when {
        question.options.isNotEmpty() -> question.options
        isJudge -> listOf(QuizOption("√", "正确"), QuizOption("×", "错误"))
        else -> emptyList()
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(skin.surface, shape)
            .skinBorder(skin, skin.line, shape)
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${index + 1}",
                fontSize = skin.fs(11.5f),
                fontWeight = FontWeight.Bold,
                color = skin.accentDeep,
                modifier = Modifier
                    .background(skin.accentSoft, RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                question.type.label,
                fontSize = skin.fs(11f),
                color = skin.sub,
            )
            if (record != null) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    if (record.correct) Icons.Rounded.Check else Icons.Rounded.Cancel,
                    contentDescription = null,
                    tint = if (record.correct) skin.accent else skin.wrong,
                    modifier = Modifier.size(skin.ui(13f)),
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = inlineMarkdown(question.stem, skin),
            fontSize = skin.fs(15f),
            lineHeight = skin.fs(24f),
            fontWeight = FontWeight.Medium,
            color = skin.text,
        )
        if (options.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { opt ->
                    val isAnswer = opt.key in correctKeys
                    val filled = isAnswer && skin.filledCorrect
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                when {
                                    filled -> skin.accent
                                    isAnswer -> skin.accentSoft
                                    else -> Color.Transparent
                                },
                                RoundedCornerShape(skin.radiusChoice),
                            )
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            opt.key,
                            fontSize = skin.fs(13f),
                            fontWeight = if (isAnswer) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                filled -> skin.onAccent
                                isAnswer -> skin.accentDeep
                                else -> skin.sub
                            },
                            modifier = Modifier.width(22.dp),
                        )
                        Text(
                            text = inlineMarkdown(opt.text, skin),
                            fontSize = skin.fs(14f),
                            lineHeight = skin.fs(22f),
                            color = when {
                                filled -> skin.onAccent
                                isAnswer -> skin.accentDeep
                                else -> skin.text
                            },
                            fontWeight = if (isAnswer) FontWeight.Medium else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        } else {
            Spacer(Modifier.height(8.dp))
            Column {
                Text(
                    "【答案】",
                    fontSize = skin.fs(14f),
                    lineHeight = skin.fs(23f),
                    fontWeight = FontWeight.Bold,
                    color = skin.accentDeep,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = inlineMarkdown(openAnswer(question), skin),
                    fontSize = skin.fs(14f),
                    lineHeight = skin.fs(23f),
                    color = skin.text,
                )
            }
        }
        if (question.analysis.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = inlineMarkdown(question.analysis, skin),
                fontSize = skin.fs(12.5f),
                lineHeight = skin.fs(20f),
                color = skin.sub,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
