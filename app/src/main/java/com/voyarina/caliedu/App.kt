package com.voyarina.caliedu

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import com.voyarina.caliedu.core.LessonDoc
import com.voyarina.caliedu.core.Track
import com.voyarina.caliedu.data.DockItem
import com.voyarina.caliedu.ui.CaliTheme
import com.voyarina.caliedu.ui.ExportKind
import com.voyarina.caliedu.ui.Exporter
import com.voyarina.caliedu.ui.LessonScreen
import com.voyarina.caliedu.ui.LibraryHeader
import com.voyarina.caliedu.ui.LibraryHeaderState
import com.voyarina.caliedu.ui.LibraryScreen
import com.voyarina.caliedu.ui.LocalSkin
import com.voyarina.caliedu.ui.ModelScreen
import com.voyarina.caliedu.ui.MonetScreen
import com.voyarina.caliedu.ui.PlayScreen
import com.voyarina.caliedu.ui.QuizScreen
import com.voyarina.caliedu.ui.ReaderSettingsScreen
import com.voyarina.caliedu.ui.RootBar
import com.voyarina.caliedu.ui.DockBar
import com.voyarina.caliedu.ui.DockScreen
import com.voyarina.caliedu.ui.RecordsHeader
import com.voyarina.caliedu.ui.RecordsHeaderState
import com.voyarina.caliedu.ui.RecordsScreen
import com.voyarina.caliedu.ui.RelayScreen
import com.voyarina.caliedu.ui.ReviewScreen
import com.voyarina.caliedu.ui.SettingsHome
import com.voyarina.caliedu.ui.TerminalScreen
import com.voyarina.caliedu.ui.StyleScreen
import com.voyarina.caliedu.ui.TagEditorDialog
import com.voyarina.caliedu.ui.UiStyle

@Composable
fun CaliEduApp(
    vm: AppViewModel = viewModel(),
    sharedText: String? = null,
    onSharedConsumed: () -> Unit = {},
    sharedFile: Uri? = null,
    onFileConsumed: () -> Unit = {},
) {
    val state = vm.state
    LaunchedEffect(sharedText) {
        if (!sharedText.isNullOrBlank()) {
            vm.onInput(sharedText)
            onSharedConsumed()
        }
    }
    LaunchedEffect(sharedFile) {
        if (sharedFile != null) {
            vm.importSharedFile(sharedFile)
            onFileConsumed()
        }
    }
    val context = LocalContext.current
    val dark = when (state.themeMode) {
        com.voyarina.caliedu.data.ThemeMode.SYSTEM -> isSystemInDarkTheme()
        com.voyarina.caliedu.data.ThemeMode.LIGHT -> false
        com.voyarina.caliedu.data.ThemeMode.DARK -> true
    }
    val view = LocalView.current
    LaunchedEffect(dark) {
        val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
    CaliTheme(state.style, dark, state.textScale, state.monetSeed, state.monetStyle) {
        val skin = LocalSkin.current
        val recordsHeader = remember { RecordsHeaderState() }
        val libraryHeader = remember { LibraryHeaderState() }
        // 每个栏目点进去或从二级页回到根页，该栏目的列表都从顶部开始：
        // 阅读 / 答题各换一份新的 LazyListState，记录 / 设置用重置号让整页重建。
        var readingListState by remember { mutableStateOf(LazyListState()) }
        var quizListState by remember { mutableStateOf(LazyListState()) }
        val columnReset = remember { mutableStateMapOf<String, Int>() }
        fun topColumn(key: String) {
            when (key) {
                DockItem.READING.key -> readingListState = LazyListState()
                DockItem.QUIZ.key -> quizListState = LazyListState()
                else -> columnReset[key] = (columnReset[key] ?: 0) + 1
            }
        }
        val isRoot = state.screen == Screen.RECORDS ||
            state.screen == Screen.LIBRARY || state.screen == Screen.SETTINGS
        val visibleDock = remember(state.dockOrder, state.dockHidden) {
            DockItem.normalize(state.dockOrder)
                .mapNotNull { DockItem.of(it) }
                .filterNot { it.key in state.dockHidden }
                .ifEmpty { DockItem.entries }
        }
        fun dockKeyOf(screen: Screen, libraryTab: Int): String = when (screen) {
            Screen.RECORDS -> DockItem.RECORDS.key
            Screen.LIBRARY -> if (libraryTab == 1) DockItem.QUIZ.key else DockItem.READING.key
            Screen.SETTINGS -> DockItem.SETTINGS.key
            else -> ""
        }
        val currentDockKey = dockKeyOf(state.screen, state.libraryTab)
        val dockIndex = visibleDock.indexOfFirst { it.key == currentDockKey }.coerceAtLeast(0)
        val pagerState = rememberPagerState(
            initialPage = dockIndex,
            pageCount = { visibleDock.size.coerceAtLeast(1) },
        )
        val chase = remember { PagerChase() }
        val relay = state.relay

        // 从二级页回到根页：落到的这个栏目回到顶部。
        val rootWasOff = remember { mutableStateOf(false) }
        LaunchedEffect(isRoot) {
            if (!isRoot) {
                rootWasOff.value = true
                return@LaunchedEffect
            }
            if (rootWasOff.value) {
                rootWasOff.value = false
                topColumn(currentDockKey)
            }
        }

        // 加载浮层盖着的时候，返回键先当作「取消」——否则会直接把 App 退掉，
        // 下次进来还留着上一次的「正在读题」。
        BackHandler(
            enabled = !isRoot || relay != null || state.loading != null
        ) {
            when {
                relay != null -> vm.relayCancel()
                // 停在根页等模型时，返回先当「取消」；课里按返回就是退出这节课。
                state.loading != null && state.screen == Screen.RECORDS -> vm.cancel()
                else -> vm.back()
            }
        }

        // 状态（点 dock / 设置里返回 / 隐藏当前页）→ 分页跟着滚过去。
        // 不能拿 currentPage 判断要不要动：动画走到一半被打断时它可能已经等于新目标，
        // 于是跳过动画停在两页中间。这里每次都从当前位置接着追新目标，最后一次点击一定到得了。
        LaunchedEffect(isRoot, dockIndex, visibleDock) {
            if (!isRoot) return@LaunchedEffect
            // 当前栏目被隐藏了（比如在 Dock 设置里关掉「设置」后退回来）：落到第一个还显示的栏目。
            val liveKey = dockKeyOf(state.screen, state.libraryTab)
            if (visibleDock.none { it.key == liveKey }) {
                vm.openDock(visibleDock.first())
                return@LaunchedEffect
            }
            chase.target = dockIndex
            runCatching { pagerState.animateScrollToPage(dockIndex) }
        }
        // 只有手指拖分页、松手停稳之后才把页码写回状态。
        // 程序动画被打断时 settledPage 会暂落在中间某页，那不是用户选择，回写只会把刚点的栏目顶回去。
        LaunchedEffect(isRoot, visibleDock) {
            if (!isRoot) return@LaunchedEffect
            val dragWatch = launch {
                pagerState.interactionSource.interactions.collect { interaction ->
                    if (interaction is DragInteraction.Start) chase.target = null
                }
            }
            snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }.collect { (scrolling, page) ->
                if (scrolling || chase.target != null) return@collect
                val item = visibleDock.getOrNull(page) ?: return@collect
                chase.target = page
                topColumn(item.key)
                val live = vm.state
                if (dockKeyOf(live.screen, live.libraryTab) != item.key) vm.openDock(item)
            }
            dragWatch.cancel()
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(skin.bg)
                .windowInsetsPadding(WindowInsets.systemBars)
        ) {
            // 根页面（顶栏 + 横向分页 + Dock）和二级页放进同一个 AnimatedContent：
            // 两者之间切换才有真实的进出动画，而不是整块内容瞬间替换。
            val stage: Screen? = if (isRoot) null else state.screen
            AnimatedContent(
                targetState = stage,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val fromDepth = initialState?.let { depthOf(it) } ?: 0
                    val toDepth = targetState?.let { depthOf(it) } ?: 0
                    val forward = toDepth > fromDepth
                    val back = fromDepth > toDepth
                    when {
                        forward -> (slideInHorizontally(tween(300)) { it / 5 } + fadeIn(tween(210)))
                            .togetherWith(slideOutHorizontally(tween(300)) { -it / 10 } + fadeOut(tween(150)))

                        back -> (slideInHorizontally(tween(300)) { -it / 10 } + fadeIn(tween(210)))
                            .togetherWith(slideOutHorizontally(tween(300)) { it / 5 } + fadeOut(tween(150)))

                        else -> fadeIn(tween(180)).togetherWith(fadeOut(tween(120)))
                    }
                },
                label = "stage",
            ) { screen ->
                if (screen == null) {
                    Column(Modifier.fillMaxSize()) {
                        val headerItem = DockItem.of(currentDockKey)
                            ?: visibleDock.getOrNull(pagerState.currentPage)?.let { DockItem.of(it.key) }
                            ?: visibleDock.firstOrNull()
                            ?: DockItem.RECORDS
                        RootHeader(
                            item = headerItem,
                            state = state,
                            vm = vm,
                            recordsHeader = recordsHeader,
                            libraryHeader = libraryHeader,
                        )
                        Box(Modifier.weight(1f)) {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize(),
                                beyondViewportPageCount = 1,
                                pageSpacing = 0.dp,
                            ) { page ->
                                val item = visibleDock.getOrNull(page) ?: DockItem.RECORDS
                                val resetTick = if (item == DockItem.RECORDS || item == DockItem.SETTINGS) {
                                    columnReset[item.key] ?: 0
                                } else 0
                                key(resetTick) {
                                    RootPage(
                                        item = item,
                                        state = state,
                                        vm = vm,
                                        recordsHeader = recordsHeader,
                                        libraryHeader = libraryHeader,
                                        readingListState = readingListState,
                                        quizListState = quizListState,
                                    )
                                }
                            }
                        }
                        val last = (visibleDock.size - 1).coerceAtLeast(1).toFloat()
                        val fraction = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                            .coerceIn(0f, last)
                        DockBar(
                            items = visibleDock,
                            fraction = fraction,
                            onSelect = { item ->
                                topColumn(item.key)
                                vm.openDock(item)
                            },
                        )
                    }
                } else {
                    // 二级页从右侧推进来，回退还出去；同级之间只淡入淡出。
                    when (screen) {
                            Screen.DOCK -> DockScreen(
                                order = state.dockOrder,
                                hidden = state.dockHidden,
                                onMove = vm::moveDock,
                                onVisible = vm::setDockVisible,
                                onBack = { vm.back() },
                            )

                            Screen.READER -> ReaderSettingsScreen(
                                readingBar = state.readingBar,
                                quizBar = state.quizBar,
                                autoNextMs = state.autoNextMs,
                                onReadingBar = vm::setReadingBar,
                                onQuizBar = vm::setQuizBar,
                                onAutoNext = vm::setAutoNext,
                                onBack = { vm.back() },
                            )

                            Screen.STYLE -> StyleScreen(
                                style = state.style,
                                dark = dark,
                                themeMode = state.themeMode,
                                monetSeed = state.monetSeed,
                                monetStyle = state.monetStyle,
                                onPick = vm::setStyle,
                                onTheme = vm::setTheme,
                                onMonet = { vm.go(Screen.MONET) },
                                onBack = { vm.back() },
                            )

                            Screen.MONET -> MonetScreen(
                                seed = state.monetSeed,
                                style = state.monetStyle,
                                dark = dark,
                                onPick = vm::setMonet,
                                onReset = vm::resetMonet,
                                onBack = { vm.back() },
                            )

                            Screen.MODEL -> ModelScreen(
                                settings = state.settings,
                                usage = state.usage,
                                onSave = vm::updateSettings,
                                onBack = { vm.back() },
                            )

                            Screen.TERMINAL -> TerminalScreen(onBack = { vm.back() })

                            Screen.QUIZ -> QuizScreen(
                                session = state.quiz,
                                textScale = state.textScale,
                                autoNextMs = state.autoNextMs,
                                quizBar = state.quizBar,
                                onScale = vm::setTextScale,
                                onScaleCommit = vm::commitTextScale,
                                onQuizBar = vm::setQuizBar,
                                onAutoNext = vm::setAutoNext,
                                onExportRecord = {
                                    vm.exportQuizRecord()?.let {
                                        runCatching { Exporter.share(context, it, "text/markdown") }
                                            .onFailure { e -> vm.toast("导出失败：${e.message}") }
                                    }
                                },
                                onCopyRecord = {
                                    vm.quizProgressMarkdown()?.let {
                                        copyToClipboard(context, it)
                                        vm.toast("学习进度已复制")
                                    }
                                },
                                onSelect = vm::quizSelect,
                                onUnsure = vm::quizUnsure,
                                onClearQuestion = vm::quizClearCurrent,
                                onSubmit = vm::quizSubmit,
                                onReveal = vm::quizReveal,
                                onSelfGrade = vm::quizSelfGrade,
                                onRedo = vm::quizRedoCurrent,
                                onNext = vm::quizNext,
                                onPrev = vm::quizPrev,
                                onJump = vm::quizJump,
                                onToggleQuickRead = vm::quizToggleQuickRead,
                                onBack = vm::quizBack,
                                onRestart = vm::quizRestart,
                                onRetryWrong = vm::quizRetryWrong,
                                onClose = vm::quizClose,
                            )

                            Screen.LESSON -> LessonScreen(
                                state = state,
                                draft = vm.draft,
                                askInput = vm.askInput,
                                askPartial = vm.askPartial,
                                onBack = { vm.back() },
                                onSubmit = vm::submit,
                                onDraft = vm::onDraft,
                                onHint = vm::askHint,
                                onNext = vm::next,
                                onPrev = vm::prev,
                                onSimilar = vm::practiseSimilar,
                                onReview = vm::reviewSteps,
                                onEndReview = vm::endReview,
                                onToggleReading = vm::toggleReading,
                                onRetry = { vm.loadStep(state.progress.idx) },
                                onJump = vm::loadStep,
                                onAskOpen = vm::openAsk,
                                onAskClose = vm::closeAsk,
                                onAskInput = vm::onAskInput,
                                onAskSend = vm::sendAsk,
                                onScale = vm::setTextScale,
                                onScaleCommit = vm::commitTextScale,
                                onReadingBar = vm::setReadingBar,
                                onReadAt = vm::noteReadingAt,
                                onRecategorize = { major -> vm.setCategory(state.recordId, major) },
                                onSaveTags = vm::setCurrentReadingTags,
                                onSectionMark = vm::setSectionMark,
                                onRefreshDoc = vm::refreshCurrentDoc,
                                onGenerate = vm::ensureStep,
                                onFocusStep = { index ->
                                    vm.toggleReading()
                                    vm.loadStep(index)
                                },
                                onExport = { kind ->
                                    when (kind) {
                                        ExportKind.PLAY -> vm.openPlay()
                                        ExportKind.COPY -> {
                                            val plan = state.plan
                                            if (plan != null) {
                                                copyToClipboard(context, LessonDoc.markdown(plan, state.contents))
                                                vm.toast("全文已复制")
                                            }
                                        }

                                        ExportKind.MARKDOWN -> vm.exportMarkdown()?.let {
                                            runCatching { Exporter.share(context, it, "text/markdown") }
                                                .onFailure { e -> vm.toast("导出失败：${e.message}") }
                                        }

                                        ExportKind.PDF -> vm.exportHtml()?.let {
                                            runCatching { Exporter.print(context, it) }
                                                .onFailure { e -> vm.toast("打印失败：${e.message}") }
                                        }
                                    }
                                },
                            )

                            Screen.REVIEW -> ReviewScreen(
                                state = state,
                                onReveal = vm::revealReview,
                                onGrade = vm::gradeReview,
                                onBack = { vm.back() },
                            )

                            Screen.PLAY -> PlayScreen(
                                initial = state.playCode,
                                title = state.plan?.steps?.getOrNull(state.progress.idx)?.title.orEmpty(),
                                onBack = { vm.back() },
                            )

                            Screen.RECORDS, Screen.LIBRARY, Screen.SETTINGS -> Unit
                    }
                }
            }

            if (relay != null) {
                RelayScreen(
                    pending = relay,
                    onSubmit = vm::relaySubmit,
                    onCancel = vm::relayCancel,
                )
            }
        }

        if (state.tagPromptKey.isNotBlank()) {
            TagEditorDialog(
                title = "给这份讲义加个标签？",
                subtitle = state.tagPromptTitle,
                hint = "标签完全由你定义，方便以后按标签筛选。这次邀请后不会再提醒。",
                suggestions = state.library.tags.values.flatten(),
                confirmText = "保存标签",
                dismissText = "暂不",
                onConfirm = vm::saveTagPrompt,
                onDismiss = vm::dismissTagPrompt,
            )
        }

        if (state.loading != null && relay == null) {
            LoadingOverlay(state.loading, vm.seconds, vm::cancel)
        }
        state.error?.let { message -> ErrorBanner(message, vm::dismissError) }
        state.toast?.let { message -> ToastBanner(message, vm::clearToast) }
    }
}

/** 固定在顶部的根页面标题栏：左右滑根分页时它不动。 */
@Composable
private fun RootHeader(
    item: DockItem,
    state: UiState,
    vm: AppViewModel,
    recordsHeader: RecordsHeaderState,
    libraryHeader: LibraryHeaderState,
) {
    when (item) {
        DockItem.RECORDS -> RecordsHeader(
            state = recordsHeader,
            hasRecords = remember(state.records) { state.records.any { !it.isDoc } },
            tab = state.recordsTab,
        )

        DockItem.READING, DockItem.QUIZ -> LibraryHeader(
            state = libraryHeader,
            library = state.library,
            quizLibrary = state.quizLibrary,
            libraryTab = if (item == DockItem.QUIZ) 1 else 0,
            busy = state.libraryBusy,
            quizBusy = state.quizBusy,
            onImport = vm::importFolder,
            onAddFiles = vm::addFiles,
            onQuizAddFolder = vm::importQuizFolder,
            onRescan = vm::rescanFolder,
            onQuizRescan = vm::rescanQuiz,
            onDeleteVaultFile = vm::deleteVaultFile,
            onDeleteImportedFile = vm::deleteImportedFile,
            onRestoreHiddenFile = vm::restoreHiddenFile,
            onToast = vm::toast,
        )

        DockItem.SETTINGS -> RootBar("设置")
    }
}

/** 根分页的一页：记录 / 资料-阅读 / 资料-答题 / 设置。 */
@Composable
private fun RootPage(
    item: DockItem,
    state: UiState,
    vm: AppViewModel,
    recordsHeader: RecordsHeaderState,
    libraryHeader: LibraryHeaderState,
    readingListState: LazyListState,
    quizListState: LazyListState,
) {
    when (item) {
        DockItem.RECORDS -> RecordsScreen(
            // 讲义归资料页：记录是做题的地方，混着几十节只读内容会让统计和筛选失真。
            // remember 挡住重复计算：state.records 引用一变这里就重算，下游 6 个 remember 都盯着它。
            records = remember(state.records) { state.records.filterNot { it.isDoc } },
            header = recordsHeader,
            input = vm.input,
            onInput = vm::onInput,
            onStartTrack = vm::start,
            onFile = vm::importFile,
            tab = state.recordsTab,
            filter = state.recordsFilter,
            showStats = state.statsStrip,
            onTab = vm::setRecordsTab,
            onFilter = vm::setRecordsFilter,
            onOpen = vm::openRecord,
            onOpenMistake = vm::openAt,
            onDelete = vm::deleteRecord,
            onDeleteMistake = vm::deleteMistake,
            onClearMistakes = vm::clearMistakes,
            onRecategorize = vm::setCategory,
            onReview = vm::startReview,
            onSample = vm::startSample,
            onDocSample = vm::startDocSample,
            onClear = vm::clearRecords,
        )

        DockItem.SETTINGS -> SettingsHome(
            state = state,
            onStyle = { vm.go(Screen.STYLE) },
            onModel = { vm.go(Screen.MODEL) },
            onScale = vm::setTextScale,
            onScaleCommit = vm::commitTextScale,
            onReaders = { vm.go(Screen.READER) },
            onStats = vm::setStatsStrip,
            onRecentRule = vm::setRecentRule,
            onDock = { vm.go(Screen.DOCK) },
            onTerminal = { vm.go(Screen.TERMINAL) },
        )

        DockItem.READING, DockItem.QUIZ -> LibraryScreen(
            library = state.library,
            docs = remember(state.records) { state.records.filter { it.isDoc }.sortedByDescending { it.updatedAt } },
            busy = state.libraryBusy,
            libraryTab = if (item == DockItem.QUIZ) 1 else 0,
            readingListState = readingListState,
            quizListState = quizListState,
            header = libraryHeader,
            sectionsOpen = state.libSections,
            libraryTags = state.library.tags,
            quizTags = state.quizLibrary.tags,
            readingTagFilter = state.readingTagFilter,
            quizTagFilter = state.quizTagFilter,
            onReadingTagFilter = vm::setReadingTagFilter,
            onQuizTagFilter = vm::setQuizTagFilter,
            onEntryTags = vm::setEntryTags,
            onQuizFileTags = vm::setQuizFileTags,
            onQuizClearRecords = vm::clearQuizFileRecords,
            onRenameFile = vm::renameStoredFile,
            onReorderReadingFolder = vm::moveReadingFolder,
            onReorderQuizFolder = vm::moveQuizFolder,
            onToggleSection = { key, open -> vm.toggleLibSection(key, open) },
            onRemoveFolder = vm::removeFolder,
            onUse = { item2, start, pages -> vm.useFile(item2, start, pages) },
            onDoc = vm::openAsDoc,
            onQuiz = vm::quizFromDoc,
            onOpenDoc = vm::openRecord,
            onDeleteDoc = { vm.deleteRecord(it.id) },
            onRemove = vm::removeFile,
            onToast = vm::toast,
            quizLibrary = state.quizLibrary,
            quizBusy = state.quizBusy,
            quizSessions = state.quizSessions,
            wrongBook = state.wrongBook,
            onQuizRemoveFolder = vm::removeQuizFolder,
            onQuizStartFile = vm::startQuizFile,
            onQuizStartGroup = vm::startQuizGroup,
            onStartWrongFor = { uris, title -> vm.startWrongFor(uris, title) },
        )
    }
}

/** 页面层级：同级淡入淡出，跨级左右滑。 */
private fun depthOf(screen: Screen): Int = when (screen) {
    Screen.RECORDS, Screen.LIBRARY, Screen.SETTINGS -> 0
    Screen.STYLE, Screen.MONET, Screen.MODEL, Screen.TERMINAL, Screen.DOCK, Screen.READER, Screen.REVIEW, Screen.QUIZ -> 1
    Screen.LESSON, Screen.PLAY -> 2
}

private fun copyToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("CaliEdu", text))
}

@Composable
private fun LoadingOverlay(label: String, seconds: Int, onCancel: () -> Unit) {
    val skin = LocalSkin.current
    Box(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
            // clickable(enabled = false) 不会消费指针事件，浮层下面的按钮照样点得到。
            // 这里把所有事件吞掉，浮层才真的是一层遮罩。
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = (skin.bodySize.value * 1.05f).sp, fontWeight = FontWeight.Medium, color = skin.text)
            Text(
                text = if (seconds < 12) "第 $seconds 秒" else "第 $seconds 秒 · 本地模型慢是常态",
                fontSize = skin.smallSize,
                color = skin.sub,
                modifier = Modifier.padding(top = 8.dp),
            )
            TextButton(onClick = onCancel, modifier = Modifier.padding(top = 6.dp)) {
                Text("取消", fontSize = skin.smallSize, color = skin.accent)
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    val skin = LocalSkin.current
    Box(
        Modifier
            .fillMaxSize()
            .padding(20.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(skin.wrongSoft, RoundedCornerShape(skin.radiusCard))
                .border(1.dp, skin.wrong.copy(alpha = 0.25f), RoundedCornerShape(skin.radiusCard))
                .padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(message, fontSize = skin.smallSize, lineHeight = skin.fs(21f), color = skin.wrong)
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                Text("知道了", fontSize = skin.fs(12.5f), color = skin.wrong)
            }
        }
    }
}

/**
 * 根分页当前归谁管。
 *
 * [target] 非空 = 分页在追 state 指定的栏目，这期间停在哪一页都不算用户选择；
 * 空 = 用户正拖着分页或刚松手，松手停稳后由分页反过来决定状态。
 */
private class PagerChase {
    var target: Int? = null
}

@Composable
private fun ToastBanner(message: String, onDone: () -> Unit) {
    val skin = LocalSkin.current
    LaunchedEffect(message) {
        kotlinx.coroutines.delay(1500)
        onDone()
    }
    Box(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Text(
            message,
            fontSize = skin.fs(12.5f),
            // 底色用正文色、字色用页面底色：气泡永远和页面反着来。
            // 原来固定用 onAccent（白），深色主题下就成了白字白底。
            color = skin.bg,
            modifier = Modifier
                .background(skin.text, RoundedCornerShape(100.dp))
                .padding(horizontal = 16.dp, vertical = 9.dp),
        )
    }
}
