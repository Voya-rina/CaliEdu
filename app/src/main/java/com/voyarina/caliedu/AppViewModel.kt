package com.voyarina.caliedu

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voyarina.caliedu.core.Judge
import com.voyarina.caliedu.core.Prompts
import com.voyarina.caliedu.core.LessonDoc
import com.voyarina.caliedu.core.MdLesson
import com.voyarina.caliedu.core.Category
import com.voyarina.caliedu.core.Progress
import com.voyarina.caliedu.core.Qa
import com.voyarina.caliedu.core.QaParser
import com.voyarina.caliedu.core.QuizQuestion
import com.voyarina.caliedu.core.QuizType
import com.voyarina.caliedu.core.Subject
import com.voyarina.caliedu.core.Track
import com.voyarina.caliedu.core.TrackDetector
import com.voyarina.caliedu.core.Verdict
import com.voyarina.caliedu.data.AutoNext
import com.voyarina.caliedu.data.ChannelMode
import com.voyarina.caliedu.data.DockItem
import com.voyarina.caliedu.data.LessonRecord
import com.voyarina.caliedu.data.LessonStore
import com.voyarina.caliedu.data.Mistake
import com.voyarina.caliedu.data.Monet
import com.voyarina.caliedu.data.PdfItem
import com.voyarina.caliedu.data.PdfLibrary
import com.voyarina.caliedu.data.PdfText
import com.voyarina.caliedu.data.Review
import com.voyarina.caliedu.data.PdfScanner
import com.voyarina.caliedu.data.QuizFile
import com.voyarina.caliedu.data.QuizFolder
import com.voyarina.caliedu.data.QuizLibrary
import com.voyarina.caliedu.data.QuizScanner
import com.voyarina.caliedu.data.Vault
import com.voyarina.caliedu.data.RecentLimit
import com.voyarina.caliedu.data.SUPPORTED_HINT
import com.voyarina.caliedu.data.LlmSettings
import com.voyarina.caliedu.data.SettingsStore
import com.voyarina.caliedu.data.TextDecode
import com.voyarina.caliedu.data.TextScale
import com.voyarina.caliedu.data.ThemeMode
import com.voyarina.caliedu.data.readingTagKey
import com.voyarina.caliedu.data.WrongBook
import com.voyarina.caliedu.data.WrongEntry
import com.voyarina.caliedu.data.withoutMistake
import com.voyarina.caliedu.data.withoutMistakes
import com.voyarina.caliedu.llm.ChatException
import com.voyarina.caliedu.llm.DayUsage
import com.voyarina.caliedu.llm.LessonGenerator
import com.voyarina.caliedu.llm.RelayBroker
import com.voyarina.caliedu.llm.UsageMeter
import com.voyarina.caliedu.model.Block
import com.voyarina.caliedu.model.Choice
import com.voyarina.caliedu.model.LessonPlan
import com.voyarina.caliedu.model.Question
import com.voyarina.caliedu.model.StepBrief
import com.voyarina.caliedu.model.StepContent
import com.voyarina.caliedu.sample.MathSample
import com.voyarina.caliedu.sample.Sample
import com.voyarina.caliedu.sample.SampleLesson
import com.voyarina.caliedu.ui.UiStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class Screen { RECORDS, SETTINGS, STYLE, MONET, MODEL, TERMINAL, DOCK, READER, LIBRARY, QUIZ, LESSON, PLAY, REVIEW }

/** 点「不确定」时记下的作答内容：按答错计入，并收进错题本。 */
const val UNSURE_RESPONSE = "不确定"

/** 一轮刷题里某道题的作答记录。 */
@Serializable
data class QuizRecord(val response: String, val correct: Boolean)

/**
 * 正在刷的一轮题。退出刷题页时先留着（挂起在「继续上次」里），
 * 不因为误触返回键就把刚做的几十道清掉。
 */
@Immutable
@Serializable
data class QuizSession(
    val key: String = "",
    val title: String = "",
    val source: String = "",
    val questions: List<QuizQuestion> = emptyList(),
    /** 每道题来自哪个 CSV 的 uri，和 [questions] 对齐；错题归类和按题库筛错题用。 */
    val origins: List<String> = emptyList(),
    /** 每题一条作答记录，未答为 null；长度与 [questions] 对齐，回看/跳题都不丢状态。 */
    val answers: List<QuizRecord?> = emptyList(),
    val index: Int = 0,
    /** 多选还没到判定时的临时勾选。 */
    val selected: String = "",
    /** 已点开参考答案的简答题下标（还没自评）。 */
    val revealed: Set<Int> = emptySet(),
    /** 速读模式：整份题库连着往下翻，只看不答。 */
    val quickRead: Boolean = false,
    /** 刚答对，界面等半秒自动翻到下一题。 */
    val autoNext: Boolean = false,
    val finished: Boolean = false,
    val updatedAt: Long = 0L,
) {
    val total: Int get() = questions.size
    val current: QuizQuestion? get() = questions.getOrNull(index)
    fun answerAt(i: Int): QuizRecord? = answers.getOrNull(i)
    val currentAnswer: QuizRecord? get() = answerAt(index)
    val answered: Int get() = answers.count { it != null }
    val correctCount: Int get() = answers.count { it?.correct == true }
    val wrongIndices: List<Int> get() = answers.mapIndexedNotNull { i, r -> if (r != null && !r.correct) i else null }
    val revealedNow: Boolean get() = index in revealed
}

/** 题库列表按「文件夹 → 子目录」分组后的一组 CSV。 */
data class QuizGroup(
    val folder: QuizFolder,
    val dir: String,
    val files: List<QuizFile>,
) {
    val label: String get() = dir.substringAfterLast('/').ifBlank { "全部" }
    val total: Int get() = files.sumOf { it.total }
}

/** 从讲义出题的四种方式：遮罩在本地完成，其余三种都走模型。 */
enum class QuizMode { MASK, CHOICE, FILL, VARIANT }

/** 从资料夹导入时最多填这么多字，再多上下文撑不住，钱也撑不住。 */
private const val MAX_IMPORT_CHARS = 12_000

/**
 * 直接粘进来的题面最多这么长。
 *
 * 首页的文件选择器一次能读 60 万字符，`start()` 原来对长度不设防——
 * 粘进一份 300KB 的 txt 就会发出去几十万 token，服务端回 400，
 * 用户看到的是一段 HTTP 报文。这里截断并明确告知，比原样发出去好。
 */
private const val MAX_INPUT_CHARS = 20_000

/** 开放题批改最多等这么久，超时就按本地判定走。 */
private const val GRADE_TIMEOUT_MS = 45_000L

/** 答案超过这个长度就不做成选择题了：选项装不下，判也判不准。 */
private const val CHOICE_ANSWER_MAX = 320

/** 填空可以比选择题多容纳几个字，但再长就不是一个空能填完的。 */
private const val FILL_ANSWER_MAX = 160

/** 一次最多拆几道长答案。拆得越多请求越多，长答案通常也就那几道。 */
private const val MAX_SPLIT_ANSWERS = 6

/** 变式题一次最多拿几道做种子：多了模型就开始应付。 */
private const val MAX_VARIANT_SEEDS = 8

private enum class QuizKind { READ, CHOICE, FILL }

/** 自测题里的一道：[qa] 是原文出处，[prompt]/[answer] 才是这一道真正要显示和判定的。 */
private data class QuizItem(
    val qa: Qa,
    val kind: QuizKind,
    val prompt: String = qa.question,
    val answer: String = qa.answer,
    val options: List<String> = emptyList(),
)

/** 接力模式一批写几步。再多，单次输出就容易在 4k token 处被截断。 */
private const val RELAY_BATCH_STEPS = 6
/** 做完的刷题轮次最多留几轮落盘；够回看结算就行，别把整份题库越囤越大。 */
private const val MAX_SAVED_FINISHED = 6

@Immutable
data class Feedback(val verdict: Verdict, val text: String)

/** 追问里的一条消息。 */
@Immutable
data class AskMessage(val fromUser: Boolean, val text: String)

/**
 * 复习队列的一条。渲染要用的字段全部拍平——
 * 复习过程中不应该再去翻记录，也不该因为记录被删就崩掉。
 * [at] 是这条错题的时间戳，配合 [step] 用来定位它。
 */
data class ReviewItem(
    val recordId: String,
    val course: String,
    val step: Int,
    val title: String,
    val prompt: String,
    val answer: String,
    val input: String,
    val major: String,
    val at: Long,
)

@Immutable
data class UiState(
    val screen: Screen = Screen.RECORDS,
    val plan: LessonPlan? = null,
    val contents: Map<Int, StepContent> = emptyMap(),
    val progress: Progress = Progress(),
    val loading: String? = null,
    val error: String? = null,
    val feedback: Feedback? = null,
    val notes: String = "",
    val offline: Boolean = false,
    val finished: Boolean = false,
    /**
     * 走完之后又翻回去看。
     *
     * 和 [finished] 分开：finished 是「这课算完了，记录上要留着」，
     * reviewing 是「完事了但人正在里面翻页」。回看时不能重新作答（passed 全给上），
     * 也不能因为翻到某一步就把记录改回未完成。
     */
    val reviewing: Boolean = false,
    /** 进回看之前停在哪一步、过了哪几步：回看翻页不该把这些推走，退出时按这个还原。 */
    val reviewResume: Int = 0,
    val reviewPassed: Set<Int> = emptySet(),
    val settings: LlmSettings = LlmSettings(),
    val usage: DayUsage = DayUsage(),
    val style: UiStyle = UiStyle.PRINT,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** 应用内 Material You 自定义种子色；null = 默认紫。 */
    val monetSeed: Int? = null,
    val monetStyle: String = Monet.DEFAULT_STYLE,
    val records: List<LessonRecord> = emptyList(),
    val recordId: String = "",
    val relay: RelayBroker.Pending? = null,
    val grading: Boolean = false,
    val waitingStep: Int = -1,
    val reading: Boolean = false,
    /** 通读读到第几节（从 0 起）；-1 表示这节课还没通读过。 */
    val readingAt: Int = -1,
    /** 顶栏要不要直接放一个通读/单步切换：默认收在齿轮里。 */
    val readingBar: Boolean = false,
    /** 答题器顶栏要不要直接放速读开关；默认显示。 */
    val quizBar: Boolean = true,
    /** 答对后自动翻到下一题的等待毫秒数；0 = 不自动翻。 */
    val autoNextMs: Long = AutoNext.DEFAULT,
    /** 记录页顶部那张汇总卡（几门课、答对几题）要不要显示。 */
    val statsStrip: Boolean = true,
    /** 首页「最近」按条数或按时间二选一，存的是 RecentLimit 的 key。 */
    val recentRule: String = RecentLimit.DEFAULT,
    /** Dock 栏全部栏目的顺序（含被隐藏的）与隐藏集合。 */
    val dockOrder: List<String> = DockItem.DEFAULT_ORDER,
    val dockHidden: Set<String> = emptySet(),
    /** 这一份讲义按什么标记分节；做题课用不上，恒为 auto。 */
    val mark: String = MdLesson.MARK_AUTO,
    val toast: String? = null,
    val solved: Int = 0,
    val wrongs: Int = 0,
    val playCode: String = "",
    val mistakes: List<Mistake> = emptyList(),
    val askOpen: Boolean = false,
    val askMessages: List<AskMessage> = emptyList(),
    val asking: Boolean = false,
    val recordsTab: Int = 0,
    /** 记录页选中的一级分类。放在这里，切到别的页面再回来不会被重置。 */
    val recordsFilter: String = "",
    val textScale: Float = 1f,
    val library: PdfLibrary = PdfLibrary(),
    val libraryBusy: Boolean = false,
    val tagPromptKey: String = "",
    val tagPromptTitle: String = "",
    /** 阅读器正在从原文件重读当前讲义。 */
    val docRefreshing: Boolean = false,
    /** 阅读 / 答题里各分组的手动展开覆盖：没记录过的组「有内容就默认展开」。 */
    val libSections: Map<String, Boolean> = emptyMap(),
    /** 资料页当前分支：0 阅读 / 1 答题。 */
    val libraryTab: Int = 0,
    /** 资料页按标签筛选：空 = 全部。阅读 / 答题各管各的。 */
    val readingTagFilter: String = "",
    val quizTagFilter: String = "",
    val quizLibrary: QuizLibrary = QuizLibrary(),
    val quizBusy: Boolean = false,
    /** 可以同时挂起多轮刷题，未完成的在答题页置顶显示进度。 */
    val quizSessions: List<QuizSession> = emptyList(),
    val activeQuizKey: String = "",
    /** 跨轮次累计的错题本。 */
    val wrongBook: WrongBook = WrongBook(),
    val reviewQueue: List<ReviewItem> = emptyList(),
    val reviewIdx: Int = 0,
    val reviewRevealed: Boolean = false,
    val reviewKnown: Int = 0,
    val reviewLost: Int = 0,
    val reviewDone: Boolean = false,
    /** 这一课里已经过关的步（从 0 起）。翻回去看一眼，不用把中间几步重答一遍。 */
    val passed: Set<Int> = emptySet(),
    /** 这一课是从哪进来的：退出要回原处，从记录进来的不该被送回首页。 */
    val lessonReturn: Screen = Screen.RECORDS,
    /** 复习是从首页还是记录页进来的，退出去要回到原处。 */
    val reviewReturn: Screen = Screen.RECORDS,
) {
    val stepCount: Int get() = plan?.steps?.size ?: 0
    val brief get() = plan?.steps?.getOrNull(progress.idx)
    val content get() = brief?.let { contents[it.n] }
    /** 当前打开的那一轮刷题；没有打开时为空。 */
    val quiz: QuizSession? get() = quizSessions.firstOrNull { it.key == activeQuizKey }

    /**
     * 讲义型课程：整门课都没有提问，只有正文。
     *
     * 必须同时满足「离线」——讲义的正文存在 source 里，contents 是不落盘的；
     * 从问答生成的自测课也可能整门都是长答案节，但它的正文在 contents 里，
     * 当成讲义就会在保存时被清空。
     */
    val isDoc: Boolean
        get() = offline && plan?.steps?.let { steps -> steps.isNotEmpty() && steps.all { it.judgeKind == "none" } } ?: false

    /** 这一步能不能往下走：本步刚答对（或看过答案），或者这一课里它早就过了。 */
    val canAdvance: Boolean
        get() = isDoc || progress.canAdvance || progress.idx in passed ||
            // 模型偶尔漏写提问，这一步就没有可答的东西；不能因此把人钉在这一页。
            content?.question?.prompt?.isBlank() == true

    /** 通读模式下判断还有哪些步骤没写。 */
    val pending: List<Int> get() = plan?.steps?.map { it.n }?.filterNot { contents.containsKey(it) } ?: emptyList()
}

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SettingsStore(app)
    private val lessons = LessonStore(app)
    private val libraryMutex = Mutex()
    private val generator = LessonGenerator()
    private val broker: RelayBroker get() = generator.relay

    private var work: Job? = null
    /**
     * 换课或退出时 +1。后台补写（预取、通读补写）拿着一份旧编号回来时，
     * 就知道自己已经过期了——否则旧课的正文会写进新课的 contents 里。
     */
    private var lessonSeq = 0
    private var askWork: Job? = null
    /** 开放题批改单独一个句柄：它没有正文可取消，但必须能被打断、也必须能超时。 */
    private var gradeWork: Job? = null
    private var ticker: Job? = null
    /** 后台预取的下一步。记着 Job 才能在换课 / 取消时把没必要的网络请求掐掉，token 已经花的不算了。 */
    private val inflight = mutableMapOf<Int, Job>()
    /** 正在补写的步号。单个 Int 挡不住「先点第 5 步再点第 8 步」。 */
    private val filling = mutableMapOf<Int, Job>()
    /** 记录写满被淘汰时只提醒一次，否则每答一题弹一次。 */
    private var evictWarned = false

    var state by mutableStateOf(UiState())
        private set

    // 高频输入单独放：input / draft / askInput 每次按键、seconds 每秒、askPartial 流式每 70ms
    // 都要变一次。留在 UiState 里，一次 copy 就把整棵 UI 树推着重组一遍。
    var input by mutableStateOf("")
        private set
    var draft by mutableStateOf("")
        private set
    var askInput by mutableStateOf("")
        private set
    var askPartial by mutableStateOf("")
        private set
    var seconds by mutableIntStateOf(0)
        private set

    private fun switchLesson() {
        lessonSeq++
        inflight.values.forEach { it.cancel() }
        inflight.clear()
        filling.values.forEach { it.cancel() }
        filling.clear()
        gradeWork?.cancel()
        gradeWork = null
        // 取消是异步生效的，先同步复位，别让下一课的 submit() 撞上残留的 grading。
        state = state.copy(grading = false)
    }

    /** 从记录页点进来的课，退出就该回记录页；讲义回资料页；其余都回首页。 */
    private fun lessonReturnOf(): Screen = when (state.screen) {
        Screen.RECORDS -> Screen.RECORDS
        Screen.LIBRARY -> Screen.LIBRARY
        else -> Screen.RECORDS
    }

    init {
        viewModelScope.launch {
            store.flow.collect { saved -> state = state.copy(settings = saved) }
        }
        viewModelScope.launch {
            store.styleFlow.collect { saved -> state = state.copy(style = saved) }
        }
        viewModelScope.launch {
            store.themeFlow.collect { saved -> state = state.copy(themeMode = saved) }
        }
        viewModelScope.launch {
            store.monetSeedFlow.collect { saved -> state = state.copy(monetSeed = saved) }
        }
        viewModelScope.launch {
            store.monetStyleFlow.collect { saved -> state = state.copy(monetStyle = saved) }
        }
        viewModelScope.launch {
            store.scaleFlow.collect { saved -> state = state.copy(textScale = saved) }
        }
        viewModelScope.launch {
            store.readingBarFlow.collect { saved -> state = state.copy(readingBar = saved) }
        }
        viewModelScope.launch {
            store.quizBarFlow.collect { saved -> state = state.copy(quizBar = saved) }
        }
        viewModelScope.launch {
            store.autoNextFlow.collect { saved -> state = state.copy(autoNextMs = saved) }
        }
        viewModelScope.launch {
            store.statsFlow.collect { saved -> state = state.copy(statsStrip = saved) }
        }
        viewModelScope.launch {
            store.recentRuleFlow.collect { saved -> state = state.copy(recentRule = saved) }
        }
        viewModelScope.launch {
            store.dockFlow.collect { (order, hidden) -> state = state.copy(dockOrder = order, dockHidden = hidden) }
        }
        viewModelScope.launch {
            store.libraryFlow.collect { saved -> state = state.copy(library = saved) }
        }
        // 每次进程启动都重扫一次：文件夹里新加的讲义、题库不用手动点「重新扫描」。
        // 授权失效时保留上次扫到的列表，不在启动瞬间弹错误。
        viewModelScope.launch {
            val saved = store.libraryFlow.first()
            val scanned = scanLibraryAll(saved)
            libraryMutex.withLock {
                val library = scanned.copy(tags = state.library.tags, tagPrompted = state.library.tagPrompted)
                runCatching { store.saveLibrary(library) }
                state = state.copy(library = library)
            }
        }
        viewModelScope.launch {
            val saved = store.quizLibraryFlow.first()
            val quizLibrary = scanQuizAll(saved)
            state = state.copy(quizLibrary = quizLibrary)
        }
        viewModelScope.launch {
            store.wrongBookFlow.collect { saved -> state = state.copy(wrongBook = saved) }
        }
        // 上次没做完的刷题轮次接回来：进度、已答、每道题的作答都跟着回来。
        viewModelScope.launch {
            val saved = store.quizSessionsFlow.first()
            if (saved.isNotEmpty() && state.quizSessions.isEmpty()) {
                state = state.copy(quizSessions = saved.map { it.copy(autoNext = false, selected = "") })
            }
        }
        viewModelScope.launch {
            broker.pending.collect { pending -> state = state.copy(relay = pending) }
        }
        // 用量：先把 DataStore 存档灌进 UsageMeter（只认今天的），之后每次变动都存回去。
        viewModelScope.launch {
            store.usageFlow.collect { saved -> UsageMeter.init(saved) }
        }
        viewModelScope.launch {
            var last: DayUsage? = null
            UsageMeter.today.collect { usage ->
                state = state.copy(usage = usage)
                if (usage != last) {
                    last = usage
                    runCatching { store.saveUsage(usage) }
                }
            }
        }
        refreshRecords()
    }

    fun setStyle(style: UiStyle) {
        state = state.copy(style = style)
        viewModelScope.launch { store.saveStyle(style) }
    }

    fun setTheme(mode: ThemeMode) {
        state = state.copy(themeMode = mode)
        viewModelScope.launch { store.saveTheme(mode) }
    }

    fun cycleTheme() {
        setTheme(ThemeMode.next(state.themeMode))
    }

    fun setMonet(seed: Int, style: String) {
        state = state.copy(monetSeed = seed, monetStyle = Monet.normalizeStyle(style))
        viewModelScope.launch { store.saveMonet(seed, style) }
    }

    fun resetMonet() {
        state = state.copy(monetSeed = null, monetStyle = Monet.DEFAULT_STYLE)
        viewModelScope.launch { store.clearMonet() }
    }

    /** 拖动时只改内存，松手才落盘——否则每一帧都在写 DataStore。 */
    fun setTextScale(scale: Float) {
        state = state.copy(textScale = TextScale.snap(scale))
    }

    fun commitTextScale() {
        viewModelScope.launch { store.saveScale(state.textScale) }
    }

    fun setReadingBar(on: Boolean) {
        state = state.copy(readingBar = on)
        viewModelScope.launch { store.saveReadingBar(on) }
    }

    fun setQuizBar(on: Boolean) {
        state = state.copy(quizBar = on)
        viewModelScope.launch { store.saveQuizBar(on) }
    }

    fun setAutoNext(ms: Long) {
        val value = AutoNext.of(ms)
        state = state.copy(autoNextMs = value)
        viewModelScope.launch { store.saveAutoNext(value) }
    }

    fun setStatsStrip(on: Boolean) {
        state = state.copy(statsStrip = on)
        viewModelScope.launch { store.saveStats(on) }
    }

    fun setRecentRule(key: String) {
        val rule = RecentLimit.of(key).key
        state = state.copy(recentRule = rule)
        viewModelScope.launch { store.saveRecentRule(rule) }
    }

    /** 设置页改成边改边存，所以这里不跳页面。 */
    fun updateSettings(settings: LlmSettings) {
        state = state.copy(settings = settings)
        viewModelScope.launch { store.save(settings) }
    }

    fun onInput(text: String) {
        input = text
        state = state.copy(error = null)
    }

    fun go(screen: Screen) {
        state = state.copy(screen = screen, feedback = null)
        if (screen == Screen.RECORDS) refreshRecords()
        if (screen == Screen.LIBRARY && state.libraryTab == 1 && !state.quizBusy) refreshQuizVault()
    }

    fun goRecords(tab: Int) {
        state = state.copy(screen = Screen.RECORDS, recordsTab = tab)
        refreshRecords()
    }

    fun setRecordsTab(tab: Int) {
        state = state.copy(recordsTab = tab)
    }

    fun setRecordsFilter(tag: String) {
        state = state.copy(recordsFilter = tag)
    }

    /** 折叠 / 展开一个资料分组；状态留在 ViewModel 里，切到别的页面再回来不丢。 */
    fun toggleLibSection(key: String, open: Boolean) {
        if (key.isBlank()) return
        state = state.copy(libSections = state.libSections + (key to open))
    }

    // ---------------------------------------------------------------- Dock 栏

    /** 点 Dock 上的栏目：阅读 / 答题都落在资料页，区别只是当前分支。 */
    fun openDock(item: DockItem) {
        when (item) {
            DockItem.RECORDS -> {
                state = state.copy(screen = Screen.RECORDS, feedback = null)
                refreshRecords()
            }

            DockItem.READING -> state = state.copy(screen = Screen.LIBRARY, libraryTab = 0, feedback = null)

            DockItem.QUIZ -> {
                state = state.copy(screen = Screen.LIBRARY, libraryTab = 1, feedback = null)
                if (!state.quizBusy) refreshQuizVault()
            }

            DockItem.SETTINGS -> state = state.copy(screen = Screen.SETTINGS, feedback = null)
        }
    }

    fun moveDock(key: String, delta: Int) {
        val order = state.dockOrder.toMutableList()
        val from = order.indexOf(key)
        if (from < 0) return
        val to = (from + delta).coerceIn(0, order.lastIndex)
        if (to == from) return
        val moved = order.removeAt(from)
        order.add(to, moved)
        val next = DockItem.normalize(order)
        state = state.copy(dockOrder = next)
        viewModelScope.launch { store.saveDock(next, state.dockHidden) }
    }

    fun setDockVisible(key: String, visible: Boolean) {
        if (DockItem.of(key) == null) return
        if (key == DockItem.SETTINGS.key) return // 设置页是本页入口，不允许隐藏
        val hidden = if (visible) state.dockHidden - key else state.dockHidden + key
        if (DockItem.entries.all { it.key in hidden }) {
            toast("Dock 栏至少留一项")
            return
        }
        state = state.copy(dockHidden = hidden)
        viewModelScope.launch { store.saveDock(state.dockOrder, hidden) }
    }

    /**
     * 改一条记录的一级分类。
     *
     * 只动 tags，不动 updatedAt——整理一下分类不该把这条记录顶到「最近学习」的最前面。
     * 细分标签保留：用户改的是大类，没道理顺手把「数列」抹掉。
     */
    fun setCategory(id: String, major: String) {
        val record = state.records.firstOrNull { it.id == id } ?: return
        val tags = listOf(major) + record.plan.tags
            .drop(1)
            .filter { it != major && Subject.match(it) == null && it.length in 2..8 }
            .take(2)
        val updated = record.copy(plan = record.plan.copy(tags = tags))
        state = state.copy(
            records = state.records.map { if (it.id == id) updated else it },
            plan = if (state.recordId == id) updated.plan else state.plan,
        )
        viewModelScope.launch { lessons.save(updated) }
        toast("已归到「$major」")
    }

    fun back(): Boolean = when (state.screen) {
        Screen.QUIZ -> {
            quizBack()
            true
        }

        Screen.PLAY -> {
            state = state.copy(screen = Screen.LESSON)
            true
        }

        Screen.LESSON -> {
            work?.cancel()
            askWork?.cancel()
            askWork = null
            broker.cancel()
            endLoading()
            // 回看中直接退出：把游标和已过步数还原成进回看之前，别把「看了几页」当成绩写进记录。
            if (state.reviewing) {
                state = state.copy(
                    progress = Progress(idx = state.reviewResume),
                    passed = state.reviewPassed,
                )
            }
            persist()
            switchLesson()
            val backTo = state.lessonReturn
            state = state.copy(
                screen = backTo,
                // 出栈动画还有 280ms。这时候 lesson 的那几个可见字段一个都不能动：
                // 清 finished 会让「走完了」那一屏变回正文，清 reading 会从通读弹回单步，
                // 清 draft / passed / feedback 会让用户刚写完的答案和判定当场消失——
                // 于是滑出去的根本不是他刚才看的那个界面。
                // 下一课进来时 startSample / openNew / openRecord 都会整份重置。
                recordId = "",
                lessonReturn = Screen.RECORDS,
                // 退出时把加载态一并按死：不让「正在读题」跟着回到首页。
                loading = null,
                // 追问是盖在上面的弹层，退出时必须收起；其余一概留给动画。
                askOpen = false,
                asking = false,
                askMessages = emptyList(),
            )
            seconds = 0
            askInput = ""
            askPartial = ""
            refreshRecords()
            true
        }

        Screen.STYLE, Screen.MONET, Screen.MODEL, Screen.TERMINAL, Screen.DOCK, Screen.READER -> {
            state = state.copy(screen = Screen.SETTINGS)
            true
        }

        Screen.REVIEW -> {
            // 这里不 refreshRecords：内存里的记录已经跟着每次自评改过了，
            // 立刻回读磁盘反而可能抢在 save 之前，把最后一次结果读没了。
            state = state.copy(
                screen = state.reviewReturn,
                reviewQueue = emptyList(),
                reviewDone = false,
            )
            true
        }

        // 三个一级页就是根：返回键交回系统，不再绕回某个中间页。
        Screen.RECORDS, Screen.SETTINGS, Screen.LIBRARY -> false
    }

    fun saveSettings(settings: LlmSettings) {
        viewModelScope.launch { store.save(settings) }
        state = state.copy(settings = settings, screen = Screen.SETTINGS)
    }

    // ---------------------------------------------------------------- 资料夹

    /** 本机专用资料夹 + 用户用 SAF 选的多个文件夹一起重扫。单个文件夹读不了就保留上次结果。
     *  顺序沿用当前 folders（用户拖过顺序），新出现的本机资料夹放最前。 */
    private suspend fun scanLibraryAll(base: PdfLibrary): PdfLibrary = withContext(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        runCatching { Vault.ensure(ctx) }
        val vault = runCatching { Vault.scanReading(ctx) }.getOrNull()
        val scannedUsers = base.allFolders.filterNot { it.vault }.associate { folder ->
            folder.treeUri to runCatching { PdfScanner.scanFolder(ctx, Uri.parse(folder.treeUri)) }.getOrElse { folder }
        }
        val ordered = base.allFolders.mapNotNull { old ->
            if (old.vault) vault ?: old else scannedUsers[old.treeUri] ?: old
        }.toMutableList()
        if (ordered.none { it.vault } && vault != null) ordered.add(0, vault)
        base.withFolders(ordered)
    }

    private suspend fun scanQuizAll(base: QuizLibrary): QuizLibrary = withContext(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        runCatching { Vault.ensure(ctx) }
        val vault = runCatching { Vault.scanQuiz(ctx) }.getOrNull()
        val scannedUsers = base.folders.filterNot { it.vault }.associate { folder ->
            folder.treeUri to runCatching { QuizScanner.scanFolder(ctx, Uri.parse(folder.treeUri)) }.getOrElse { folder }
        }
        val byUri = buildMap {
            vault?.let { put(it.treeUri, it) }
            putAll(scannedUsers)
        }
        val ordered = base.folderOrder.mapNotNull { byUri[it] }.toMutableList()
        if (ordered.none { it.vault }) vault?.let { ordered.add(0, it) }
        base.folders.forEach { folder -> if (ordered.none { it.treeUri == folder.treeUri }) byUri[folder.treeUri]?.let { ordered.add(it) } }
        val visible = if (base.hidden.isEmpty()) ordered else ordered.map { folder ->
            folder.copy(files = folder.files.filterNot { it.uri in base.hidden })
        }
        QuizLibrary(visible, tags = base.tags, folderOrder = ordered.map { it.treeUri }, hidden = base.hidden)
    }

    /** 题库存档只存用户选的文件夹（本机题库靠重扫），但标签、顺序和隐藏名单要一起带上。 */
    private fun quizLibraryForStore(lib: QuizLibrary): QuizLibrary = QuizLibrary(
        folders = lib.folders.filterNot { it.vault },
        tags = lib.tags,
        folderOrder = lib.folders.map { it.treeUri },
        hidden = lib.hidden,
    )

    private fun persistQuizLibrary(lib: QuizLibrary) {
        val stored = quizLibraryForStore(lib)
        viewModelScope.launch { runCatching { store.saveQuizLibrary(stored) } }
    }

    private fun cleanTags(raw: List<String>): List<String> =
        raw.map { it.trim().trimStart('#').take(16) }.filter { it.isNotBlank() }.distinct().take(8)

    fun setReadingTagFilter(tag: String) {
        state = state.copy(readingTagFilter = tag.trim())
    }

    fun setQuizTagFilter(tag: String) {
        state = state.copy(quizTagFilter = tag.trim())
    }

    /** 给一份阅读资料（文件或讲义）换标签。key 见 LibraryScreen 的 tagKey。 */
    fun setEntryTags(key: String, tags: List<String>) {
        if (key.isBlank()) return
        val clean = cleanTags(tags)
        viewModelScope.launch {
            libraryMutex.withLock {
                val lib = state.library
                val nextTags = if (clean.isEmpty()) lib.tags - key else lib.tags + (key to clean)
                if (nextTags == lib.tags) return@withLock
                val next = lib.copy(tags = nextTags)
                state = state.copy(library = next)
                runCatching { store.saveLibrary(next) }
            }
        }
    }

    fun setCurrentReadingTags(tags: List<String>) {
        val record = state.records.firstOrNull { it.id == state.recordId }
        val key = readingTagKey(record, state.library.allItems, state.recordId)
        if (key.isNotBlank()) setEntryTags(key, tags)
    }

    private fun maybePromptTagInvite(record: LessonRecord) {
        if (!record.isDoc) return
        val key = readingTagKey(record, state.library.allItems)
        if (key.isBlank() || key in state.library.tagPrompted) return
        if (!state.library.tags[key].isNullOrEmpty()) return
        val lib = state.library.copy(tagPrompted = (state.library.tagPrompted + key).distinct())
        state = state.copy(library = lib, tagPromptKey = key, tagPromptTitle = record.headline)
        viewModelScope.launch {
            libraryMutex.withLock {
                val latest = state.library
                val next = latest.copy(tagPrompted = (latest.tagPrompted + key).distinct())
                runCatching { store.saveLibrary(next) }
            }
        }
    }

    fun dismissTagPrompt() {
        state = state.copy(tagPromptKey = "", tagPromptTitle = "")
    }

    fun saveTagPrompt(tags: List<String>) {
        val key = state.tagPromptKey
        state = state.copy(tagPromptKey = "", tagPromptTitle = "")
        if (key.isNotBlank()) setEntryTags(key, tags)
    }

    /** 给一份 CSV 题库换标签。 */
    fun setQuizFileTags(uri: String, tags: List<String>) {
        if (uri.isBlank()) return
        val clean = cleanTags(tags)
        val lib = state.quizLibrary
        val nextTags = if (clean.isEmpty()) lib.tags - uri else lib.tags + (uri to clean)
        if (nextTags == lib.tags) return
        val next = lib.copy(tags = nextTags)
        state = state.copy(quizLibrary = next)
        persistQuizLibrary(next)
    }

    /** 拖动文件夹排序：把 treeUri 挪到 toIndex（按当前文件夹列表的下标）。 */
    fun moveReadingFolder(treeUri: String, toIndex: Int) {
        val current = state.library.allFolders
        val from = current.indexOfFirst { it.treeUri == treeUri }
        val to = toIndex.coerceIn(0, current.lastIndex)
        if (from < 0 || from == to) return
        val moved = current.toMutableList().apply { add(to, removeAt(from)) }
        val next = state.library.withFolders(moved)
        state = state.copy(library = next)
        viewModelScope.launch { runCatching { store.saveLibrary(next) } }
    }

    fun moveQuizFolder(treeUri: String, toIndex: Int) {
        val current = state.quizLibrary.folders
        val from = current.indexOfFirst { it.treeUri == treeUri }
        val to = toIndex.coerceIn(0, current.lastIndex)
        if (from < 0 || from == to) return
        val moved = current.toMutableList().apply { add(to, removeAt(from)) }
        val next = state.quizLibrary.copy(folders = moved, folderOrder = moved.map { it.treeUri })
        state = state.copy(quizLibrary = next)
        persistQuizLibrary(next)
    }

    /** 添加一个资料文件夹。可以反复调用叠加多个；同一个文件夹再选一次只是刷新它。 */
    fun importFolder(uri: Uri) {
        val ctx = getApplication<Application>()
        state = state.copy(libraryBusy = true, error = null)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    // 先拿到持久授权，否则重启后就读不到了
                    ctx.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                    PdfScanner.scanFolder(ctx, uri)
                }
            }
            result.onSuccess { scanned ->
                val current = state.library
                // 新加的排在本机资料夹后面、已有用户文件夹的后面；重选同一个就原位替换。
                val next = current.withFolders(current.allFolders.filterNot { it.treeUri == scanned.treeUri } + scanned)
                store.saveLibrary(next)
                state = state.copy(library = next, libraryBusy = false)
                toast("已添加文件夹：${scanned.folderName.ifBlank { "已选文件夹" }}")
            }.onFailure { e ->
                state = state.copy(libraryBusy = false, error = "读不了这个文件夹：${e.message ?: e::class.simpleName}")
            }
        }
    }

    fun removeFolder(treeUri: String) {
        if (treeUri.startsWith("vault:")) return
        val next = state.library.withFolders(state.library.allFolders.filterNot { it.treeUri == treeUri })
        state = state.copy(library = next)
        viewModelScope.launch { store.saveLibrary(next) }
        toast("已移出文件夹，磁盘上的文件没动")
    }

    fun rescanFolder() {
        if (state.libraryBusy) return
        state = state.copy(libraryBusy = true, error = null)
        viewModelScope.launch {
            val scanned = scanLibraryAll(state.library)
            libraryMutex.withLock {
                val next = scanned.copy(tags = state.library.tags, tagPrompted = state.library.tagPrompted)
                runCatching { store.saveLibrary(next) }
                state = state.copy(library = next, libraryBusy = false)
            }
        }
    }

    fun forgetFolder() {
        state = state.copy(library = PdfLibrary())
        viewModelScope.launch {
            val next = scanLibraryAll(PdfLibrary())
            runCatching { store.saveLibrary(next) }
            state = state.copy(library = next)
        }
    }

    /**
     * 单独挑几个文件收进资料夹，和文件夹扫出来的并列。
     * 只认 md / txt / tex（PDF 暂时关掉了）：别的收进来也只是占一行点不动。
     */
    fun addFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val ctx = getApplication<Application>()
        state = state.copy(libraryBusy = true, error = null)
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { describe(ctx, it) }
            }
            var library = state.library
            added.forEach { library = library.plus(it) }
            if (added.isNotEmpty()) store.saveLibrary(library)
            state = state.copy(library = library, libraryBusy = false)
            val skipped = uris.size - added.size
            when {
                added.isEmpty() ->
                    state = state.copy(error = "这几个文件收不进来：$SUPPORTED_HINT。")

                skipped > 0 -> toast("收了 ${added.size} 个，跳过 $skipped 个不支持的")
                else -> toast("收了 ${added.size} 个文件")
            }
        }
    }

    fun removeFile(item: PdfItem) {
        val library = state.library.minus(item)
        state = state.copy(library = library)
        viewModelScope.launch { store.saveLibrary(library) }
        toast("不再列在资料夹里，磁盘上的文件没动")
    }

    /**
     * 重命名一份已存的资料或题库 CSV（真实改文件名 / SAF 文档名）。
     * 目录项、进度记录、标签、错题本与进行中的题库引用一起跟着改，别留下指向旧 uri 的死引用。
     */
    fun renameStoredFile(oldUri: String, rawName: String) {
        val ctx = getApplication<Application>()
        val newName = rawName.trim()
        if (newName.isEmpty() || newName == "." || newName == "..") { toast("文件名不能为空"); return }
        if (newName.any { it == '/' || it == '\\' || it == ':' || it == '*' || it == '?' || it == '"' || it == '<' || it == '>' || it == '|' }) {
            toast("文件名里不能带 / \\ : * ? \" < > |")
            return
        }
        if (newName.length > 80) { toast("文件名太长了"); return }
        val readItem = state.library.allItems.firstOrNull { it.uri == oldUri }
        val quizFile = state.quizLibrary.folders.flatMap { it.files }.firstOrNull { it.uri == oldUri }
        if (readItem == null && quizFile == null) { toast("找不到这个文件"); return }
        val newUri: String = when {
            oldUri.startsWith("file://") -> {
                val file = File(Uri.parse(oldUri).path ?: return)
                if (!file.exists()) { toast("原文件已经不在了"); return }
                val target = File(file.parentFile, newName)
                if (target.exists() && target.canonicalPath != file.canonicalPath) { toast("同名文件已存在"); return }
                if (!file.renameTo(target)) { toast("重命名失败"); return }
                Uri.fromFile(target).toString()
            }
            oldUri.startsWith("content://") -> {
                val renamed = runCatching {
                    DocumentsContract.renameDocument(ctx.contentResolver, Uri.parse(oldUri), newName)
                }.getOrNull()
                if (renamed == null) { toast("这个位置不支持重命名"); return }
                renamed.toString()
            }
            else -> { toast("这个文件不支持重命名"); return }
        }

        if (readItem != null) {
            val lib = state.library
            val nextFolders = lib.allFolders.map { f ->
                f.copy(items = f.items.map { if (it.uri == oldUri) it.copy(name = newName, uri = newUri) else it })
            }
            val next = lib.withFolders(nextFolders).copy(
                extraItems = lib.extraItems.map { if (it.uri == oldUri) it.copy(name = newName, uri = newUri) else it },
                hidden = lib.hidden.map { if (it == oldUri) newUri else it },
                tags = lib.tags.mapKeys { (k, _) -> if (k == oldUri) newUri else k },
            )
            state = state.copy(library = next)
            viewModelScope.launch { runCatching { store.saveLibrary(next) } }
            val changed = state.records.filter { it.uri == oldUri }
            if (changed.isNotEmpty()) {
                state = state.copy(records = state.records.map { if (it.uri == oldUri) it.copy(uri = newUri) else it })
                viewModelScope.launch {
                    changed.forEach { rec -> runCatching { lessons.save(rec.copy(uri = newUri)) } }
                }
            }
        }

        if (quizFile != null) {
            val lib = state.quizLibrary
            val next = lib.copy(
                folders = lib.folders.map { f ->
                    f.copy(files = f.files.map { qf ->
                        if (qf.uri != oldUri) qf else qf.copy(
                            name = newName,
                            uri = newUri,
                            relPath = renameRelPath(qf.relPath, newName),
                        )
                    })
                },
                tags = lib.tags.mapKeys { (k, _) -> if (k == oldUri) newUri else k },
                hidden = lib.hidden.map { if (it == oldUri) newUri else it },
            )
            state = state.copy(quizLibrary = next)
            persistQuizLibrary(next)
            // 错题本 origin
            val book = state.wrongBook
            if (book.entries.any { it.origin == oldUri }) {
                val nextBook = book.copy(entries = book.entries.map { if (it.origin == oldUri) it.copy(origin = newUri) else it })
                state = state.copy(wrongBook = nextBook)
                viewModelScope.launch { runCatching { store.saveWrongBook(nextBook) } }
            }
            // 挂起的刷题轮次：origins / source / key 一起换到新 uri，继续做也接得上
            var changedSessions = false
            var activeKey = state.activeQuizKey
            val nextSessions = state.quizSessions.map { s ->
                val hit = s.origins.any { it == oldUri } || s.source.contains(oldUri)
                if (!hit) s else {
                    changedSessions = true
                    val wrong = s.source.startsWith("wrongbook") || s.source.startsWith("wrongset")
                    val nextOrigins = s.origins.map { if (it == oldUri) newUri else it }
                    val nextSource = if (wrong) s.source else s.source.replace(oldUri, newUri)
                    val nextKey = if (wrong) s.key else "${s.title}::$nextSource"
                    if (s.key == activeKey) activeKey = nextKey
                    s.copy(key = nextKey, source = nextSource, origins = nextOrigins)
                }
            }
            if (changedSessions) {
                state = state.copy(quizSessions = nextSessions, activeQuizKey = activeKey)
                saveSessions()
            }
        }
        toast("已重命名为 $newName")
    }

    private fun renameRelPath(relPath: String, newName: String): String {
        val slash = relPath.lastIndexOf('/')
        return if (slash < 0) newName else relPath.substring(0, slash + 1) + newName
    }

    /** 文件管理页里彻底删掉 Vault 里的一个真实文件，然后重扫两边列表。 */
    fun deleteVaultFile(path: String) {
        val ctx = getApplication<Application>()
        val root = runCatching { Vault.root(ctx).canonicalFile }.getOrNull() ?: return
        val file = runCatching { File(path).canonicalFile }.getOrNull() ?: return
        if (!file.path.startsWith(root.path + File.separator)) {
            toast("只能删除 CaliEdu 资料目录里的文件")
            return
        }
        if (!file.exists()) { toast("文件已经不在了"); return }
        val ok = runCatching { file.delete() }.getOrDefault(false)
        if (!ok) { toast("删除失败，检查一下文件是否被占用"); return }
        val oldUri = Uri.fromFile(file).toString()
        val doomedDocs = state.records.filter { it.uri == oldUri }
        val lib = state.library
        val quizLib = state.quizLibrary
        state = state.copy(
            library = lib.copy(
                tags = lib.tags - oldUri - doomedDocs.map { it.id },
                hidden = lib.hidden - oldUri,
            ),
            quizLibrary = quizLib.copy(tags = quizLib.tags - oldUri, hidden = quizLib.hidden - oldUri),
            records = state.records.filterNot { it.uri == oldUri },
            libraryBusy = true,
            quizBusy = true,
        )
        viewModelScope.launch {
            doomedDocs.forEach { runCatching { lessons.delete(it.id) } }
            val nextLib = scanLibraryAll(state.library)
            val nextQuiz = scanQuizAll(state.quizLibrary)
            runCatching { store.saveLibrary(nextLib) }
            runCatching { store.saveQuizLibrary(quizLibraryForStore(nextQuiz)) }
            state = state.copy(library = nextLib, quizLibrary = nextQuiz, libraryBusy = false, quizBusy = false)
            toast("已删除文件")
        }
    }

    /**
     * 删除导入文件夹（SAF）里的一个文档。App 只拿了读取授权时系统会拒绝，
     * 这时通过 onBlocked 告诉界面去引导用户用系统文件管理器处理。
     */
    fun deleteImportedFile(uri: String, onBlocked: (String) -> Unit) {
        val ctx = getApplication<Application>()
        val docUri = runCatching { Uri.parse(uri) }.getOrNull()
        if (docUri == null || !uri.startsWith("content://")) {
            onBlocked("这个文件所在的位置不支持在 App 里删除。")
            return
        }
        state = state.copy(libraryBusy = true, quizBusy = true)
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, docUri) }.getOrDefault(false)
            }
            if (!ok) {
                state = state.copy(libraryBusy = false, quizBusy = false)
                onBlocked("这个导入的文件夹没有写入权限，App 删不掉里面的文件。")
                return@launch
            }
            val doomedDocs = state.records.filter { it.uri == uri }
            val lib = state.library
            val quizLib = state.quizLibrary
            state = state.copy(
                library = lib.copy(
                    tags = lib.tags - uri - doomedDocs.map { it.id },
                    hidden = lib.hidden - uri,
                ).withFolders(
                    lib.allFolders.map { f -> f.copy(items = f.items.filterNot { it.uri == uri }) }
                ).copy(extraItems = lib.extraItems.filterNot { it.uri == uri }),
                quizLibrary = quizLib.copy(
                    tags = quizLib.tags - uri,
                    hidden = quizLib.hidden - uri,
                    folders = quizLib.folders.map { f -> f.copy(files = f.files.filterNot { it.uri == uri }) },
                ),
                records = state.records.filterNot { it.uri == uri },
                libraryBusy = true,
                quizBusy = true,
            )
            viewModelScope.launch {
                doomedDocs.forEach { runCatching { lessons.delete(it.id) } }
                val nextLib = scanLibraryAll(state.library)
                val nextQuiz = scanQuizAll(state.quizLibrary)
                runCatching { store.saveLibrary(nextLib) }
                runCatching { store.saveQuizLibrary(quizLibraryForStore(nextQuiz)) }
                state = state.copy(library = nextLib, quizLibrary = nextQuiz, libraryBusy = false, quizBusy = false)
                toast("已删除文件")
            }
        }
    }

    /**
     * 微信 / QQ 等「用 CaliEdu 打开」或分享过来的文件：按扩展名复制进
     * CaliEdu/阅读 或 CaliEdu/答题，重扫资料库，然后尽量直接打开。
     */
    fun importSharedFile(uri: Uri) {
        val ctx = getApplication<Application>()
        state = state.copy(libraryBusy = true, quizBusy = true, error = null)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    Vault.ensure(ctx)
                    var name = ""
                    runCatching {
                        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) name = c.getString(0).orEmpty()
                        }
                    }
                    if (name.isBlank()) name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
                    name = name.substringAfterLast('/').substringAfterLast('\\').trim()
                    if (name.isBlank()) name = "导入文件"
                    val lower = name.lowercase()
                    val isQuiz = lower.endsWith(".csv")
                    val isRead = PdfItem.TEXT_SUFFIXES.any { lower.endsWith(it) }
                    if (!isQuiz && !isRead) throw IllegalArgumentException("只支持 md / txt / tex 讲义和 csv 题库")
                    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("读不出文件内容")
                    if (bytes.isEmpty()) throw IllegalStateException("文件是空的")
                    val dir = if (isQuiz) Vault.quizDir(ctx) else Vault.readingDir(ctx)
                    dir.mkdirs()
                    var target = File(dir, name)
                    if (target.exists()) {
                        val same = runCatching { target.readBytes().contentEquals(bytes) }.getOrDefault(false)
                        if (!same) {
                            val base = name.substringBeforeLast('.')
                            val ext = name.substringAfterLast('.', "")
                            var i = 1
                            while (true) {
                                val cand = File(dir, if (ext.isBlank()) "$base ($i)" else "$base ($i).$ext")
                                if (!cand.exists()) { target = cand; break }
                                i += 1
                            }
                            target.writeBytes(bytes)
                            name = target.name
                        }
                    } else {
                        target.writeBytes(bytes)
                    }
                    Triple(isQuiz, target, name)
                }
            }
            result.onFailure { e ->
                state = state.copy(libraryBusy = false, quizBusy = false)
                toast("导入失败：${e.message ?: "读不出文件"}")
            }
            result.onSuccess { (isQuiz, file, name) ->
                val savedUri = Uri.fromFile(file).toString()
                if (isQuiz) {
                    state = state.copy(
                        quizLibrary = state.quizLibrary.copy(hidden = state.quizLibrary.hidden - savedUri),
                        libraryBusy = false,
                        quizBusy = false,
                    )
                    val nextQuiz = scanQuizAll(state.quizLibrary)
                    state = state.copy(quizLibrary = nextQuiz, libraryBusy = false, quizBusy = false)
                    val qf = nextQuiz.folders.flatMap { it.files }.firstOrNull { it.uri == savedUri }
                    toast("已保存到 答题/$name")
                    state = state.copy(screen = Screen.LIBRARY, libraryTab = 1)
                    if (qf != null && qf.error.isBlank() && qf.total > 0) {
                        startQuizFile(qf)
                    }
                } else {
                    // 同名同位置的旧文件之前可能被「移出列表」隐藏过，新导入的要显示出来
                    state = state.copy(library = state.library.copy(hidden = state.library.hidden - savedUri))
                    val nextLib = scanLibraryAll(state.library)
                    runCatching { store.saveLibrary(nextLib) }
                    state = state.copy(
                        library = nextLib,
                        libraryBusy = false,
                        quizBusy = false,
                        screen = Screen.LIBRARY,
                        libraryTab = 0,
                    )
                    val item = nextLib.allItems.firstOrNull { it.uri == savedUri }
                    toast("已保存到 阅读/$name")
                    if (item != null && item.isMarkdown) {
                        openAsDoc(item)
                    }
                }
            }
        }
    }

    /**
     * 把一个 uri 读成资料夹条目；查不到名字或类型不支持就返回 null。
     * [keep] 为真时申请持久授权，重启后还能读——一次性导入不需要占着这个授权。
     */
    private fun describe(ctx: Context, uri: Uri, keep: Boolean = true): PdfItem? {
        if (keep) {
            // 有的提供方不支持持久授权，失败也要能继续用——只是重启后会失效。
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        var name = ""
        var size = 0L
        var modified = 0L
        runCatching {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    fun column(key: String): String? =
                        cursor.getColumnIndex(key).takeIf { it >= 0 }?.let {
                            if (cursor.isNull(it)) null else cursor.getString(it)
                        }
                    name = column(OpenableColumns.DISPLAY_NAME).orEmpty()
                    size = column(OpenableColumns.SIZE)?.toLongOrNull() ?: 0L
                    // OpenableColumns 没有 LAST_MODIFIED，用 DocumentsContract 那一个的列名。
                    modified = column("last_modified")?.toLongOrNull() ?: 0L
                }
            }
        }
        if (name.isBlank()) name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        val item = PdfItem(name = name, uri = uri.toString(), size = size, modified = modified)
        return item.takeIf { it.supported && it.name.isNotBlank() }
    }

    private fun readText(ctx: Context, uri: Uri, limit: Int = Int.MAX_VALUE): String? = runCatching {
        val stream = if (uri.scheme == "file") {
            File(uri.path ?: return@runCatching null).inputStream()
        } else {
            ctx.contentResolver.openInputStream(uri) ?: return@runCatching null
        }
        stream.use { input ->
            val bytes = if (limit >= Int.MAX_VALUE) input.readBytes() else {
                val buf = ByteArray(limit)
                var filled = 0
                while (filled < limit) {
                    val read = input.read(buf, filled, limit - filled)
                    if (read <= 0) break
                    filled += read
                }
                buf.copyOf(filled)
            }
            TextDecode.decode(bytes)
        }
    }.getOrNull()

    /**
     * 资料夹里的文件拿来做题。
     * 纯文本直接读；PDF 交给本机 Python 抽文字层——扫描件抽不出就如实说。
     */
    fun useFile(item: PdfItem, startPage: Int = 1, pages: Int = 10) {
        if (!item.isText) {
            importPdf(item, startPage, pages)
            return
        }
        val ctx = getApplication<Application>()
        state = state.copy(libraryBusy = true, error = null)
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { readText(ctx, Uri.parse(item.uri), MAX_IMPORT_CHARS * 2) }
            if (text.isNullOrBlank()) {
                state = state.copy(libraryBusy = false, error = "这个文件读不出内容。")
                return@launch
            }
            fillInput(item, text)
        }
    }

    /** 把 md 当讲义读：按小标题切节，整份留在记录里，不是塞进输入框。 */
    fun openAsDoc(item: PdfItem) {
        val ctx = getApplication<Application>()
        state = state.copy(libraryBusy = true, error = null)
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) { readText(ctx, Uri.parse(item.uri)) }
            state = state.copy(libraryBusy = false)
            if (raw.isNullOrBlank()) {
                state = state.copy(error = "这个文件读不出内容。")
                return@launch
            }
            openDoc(raw, item.name.substringBeforeLast('.'), item.uri)
        }
    }

    /**
     * 从系统文件选择器直接导入一个文件，按类型走各自的入口。
     * PDF 一律先抽文字层——以前是当纯文本读的，读出来全是乱码。
     */
    fun importFile(uri: Uri) {
        val ctx = getApplication<Application>()
        state = state.copy(libraryBusy = true, error = null)
        viewModelScope.launch {
            val item = withContext(Dispatchers.IO) { describe(ctx, uri, keep = false) }
            if (item == null) {
                state = state.copy(libraryBusy = false)
                toast(SUPPORTED_HINT)
                return@launch
            }
            when {
                item.isPdf -> {
                    val result = PdfText.extract(ctx, uri, 1, 10)
                    if (!result.ok) {
                        state = state.copy(libraryBusy = false, error = result.text)
                        return@launch
                    }
                    fillInput(item, result.text)
                }

                item.isMarkdown -> {
                    val raw = withContext(Dispatchers.IO) { readText(ctx, uri) }
                    state = state.copy(libraryBusy = false)
                    if (raw.isNullOrBlank()) {
                        state = state.copy(error = "这个文件读不出内容。")
                        return@launch
                    }
                    openDoc(raw, item.name.substringBeforeLast('.'))
                }

                else -> {
                    val raw = withContext(Dispatchers.IO) { readText(ctx, uri, MAX_IMPORT_CHARS * 2) }
                    if (raw.isNullOrBlank()) {
                        state = state.copy(libraryBusy = false, error = "这个文件读不出内容。")
                        return@launch
                    }
                    fillInput(item, raw)
                }
            }
        }
    }

    private fun importPdf(item: PdfItem, startPage: Int, pages: Int) {
        val ctx = getApplication<Application>()
        state = state.copy(libraryBusy = true, error = null)
        viewModelScope.launch {
            val result = PdfText.extract(ctx, Uri.parse(item.uri), startPage, pages)
            if (!result.ok) {
                state = state.copy(libraryBusy = false, error = result.text)
                return@launch
            }
            fillInput(item, result.text)
        }
    }

    private fun fillInput(item: PdfItem, raw: String) {
        val text = raw.trim()
        val kept = text.take(MAX_IMPORT_CHARS)
        state = state.copy(
            libraryBusy = false,
            screen = Screen.RECORDS,
            error = null,
        )
        input = kept
        val extra = if (text.length > kept.length) "，只填了前 $MAX_IMPORT_CHARS 字" else ""
        toast("从「${item.name}」取了 ${text.length} 字$extra")
    }

    // ---------------------------------------------------------------- 答题分支

    fun setLibraryTab(tab: Int) {
        state = state.copy(libraryTab = if (tab == 1) 1 else 0)
        if (tab == 1 && !state.quizBusy) refreshQuizVault()
    }

    /** 只重扫本机「答题」目录：用户刚用电脑往里丢了 CSV，切回列表就能看到。 */
    fun refreshQuizVault() {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val vault = withContext(Dispatchers.IO) { runCatching { Vault.scanQuiz(ctx) }.getOrNull() } ?: return@launch
            val lib = state.quizLibrary
            val hidden = lib.hidden
            val ordered = lib.folders.map {
                if (!it.vault) it
                else if (hidden.isEmpty()) vault
                else vault.copy(files = vault.files.filterNot { f -> f.uri in hidden })
            }.toMutableList()
            if (ordered.none { it.vault }) ordered.add(0, if (hidden.isEmpty()) vault else vault.copy(files = vault.files.filterNot { f -> f.uri in hidden }))
            state = state.copy(quizLibrary = lib.copy(folders = ordered, folderOrder = ordered.map { it.treeUri }))
        }
    }

    fun rescanQuiz() {
        if (state.quizBusy) return
        state = state.copy(quizBusy = true, error = null, libraryBusy = true)
        viewModelScope.launch {
            val next = scanQuizAll(state.quizLibrary)
            runCatching { store.saveQuizLibrary(quizLibraryForStore(next)) }
            state = state.copy(quizLibrary = next, quizBusy = false, libraryBusy = false)
        }
    }

    fun importQuizFolder(uri: Uri) {
        val ctx = getApplication<Application>()
        state = state.copy(quizBusy = true, error = null)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    QuizScanner.scanFolder(ctx, uri)
                }
            }
            result.onSuccess { scanned ->
                val current = state.quizLibrary.folders
                val ordered = (current.filterNot { it.treeUri == scanned.treeUri } + scanned).toMutableList()
                val vault = current.firstOrNull { it.vault }
                if (ordered.none { it.vault } && vault != null) ordered.add(0, vault)
                val next = state.quizLibrary.copy(folders = ordered, folderOrder = ordered.map { it.treeUri })
                runCatching { store.saveQuizLibrary(quizLibraryForStore(next)) }
                state = state.copy(quizLibrary = next, quizBusy = false)
                toast("已添加题库：${scanned.folderName.ifBlank { "已选文件夹" }} · ${scanned.total} 题")
            }.onFailure { e ->
                state = state.copy(quizBusy = false, error = "读不了这个题库文件夹：${e.message ?: e::class.simpleName}")
            }
        }
    }

    fun removeQuizFolder(treeUri: String) {
        if (treeUri.startsWith(QuizFolder.VAULT_PREFIX)) return
        val lib = state.quizLibrary
        val ordered = lib.folders.filterNot { it.treeUri == treeUri }
        val next = lib.copy(folders = ordered, folderOrder = ordered.map { it.treeUri })
        state = state.copy(quizLibrary = next)
        persistQuizLibrary(next)
        toast("已移出题库文件夹，磁盘上的文件没动")
    }

    /** 删除一份题库相关的答题记录：进度、结算与错题本里的记录一起清；CSV 文件、标签和列表位置不动。 */
    fun clearQuizFileRecords(uri: String) {
        if (uri.isBlank()) return
        val now = System.currentTimeMillis()
        val dropped = mutableSetOf<String>()
        val nextSessions = mutableListOf<QuizSession>()
        state.quizSessions.forEach { s ->
            val hits = s.origins.indices.filter { s.origins[it] == uri }
            val legacyHit = s.origins.isEmpty() && s.source.split("|").contains(uri)
            when {
                legacyHit || (hits.isNotEmpty() && hits.size >= s.total) -> dropped += s.key
                hits.isEmpty() -> nextSessions += s
                else -> {
                    val list = s.answers.toMutableList()
                    hits.forEach { i -> if (i in list.indices) list[i] = null }
                    nextSessions += s.copy(
                        answers = list,
                        revealed = s.revealed - hits.toSet(),
                        index = if (s.index in hits) hits.first() else s.index,
                        selected = "",
                        autoNext = false,
                        finished = false,
                        updatedAt = now,
                    )
                }
            }
        }
        val book = state.wrongBook
        val nextBook = if (book.entries.any { it.origin == uri }) {
            book.copy(entries = book.entries.filterNot { it.origin == uri })
        } else book
        val changedSession = dropped.isNotEmpty() || nextSessions != state.quizSessions
        val changed = changedSession || nextBook != book
        if (!changed) {
            toast("这份题库没有答题记录")
            return
        }
        state = state.copy(
            quizSessions = nextSessions,
            activeQuizKey = if (state.activeQuizKey in dropped) "" else state.activeQuizKey,
            wrongBook = nextBook,
        )
        saveSessions()
        if (nextBook != book) viewModelScope.launch { runCatching { store.saveWrongBook(nextBook) } }
        toast("已删除答题记录")
    }

    /** 把之前从列表里移走（记在 hidden 里）的文件重新导入列表，文件本身一直在磁盘上。 */
    fun restoreHiddenFile(uri: String) {
        if (uri.isBlank()) return
        val lib = state.library
        val quizLib = state.quizLibrary
        val inRead = uri in lib.hidden
        val inQuiz = uri in quizLib.hidden
        if (!inRead && !inQuiz) {
            toast("这个文件已经在列表里")
            return
        }
        val nextLib = if (inRead) lib.copy(hidden = lib.hidden - uri) else lib
        val nextQuiz = if (inQuiz) quizLib.copy(hidden = quizLib.hidden - uri) else quizLib
        state = state.copy(
            library = nextLib,
            quizLibrary = nextQuiz,
            libraryBusy = state.libraryBusy || inRead,
            quizBusy = state.quizBusy || inQuiz,
        )
        viewModelScope.launch {
            val scannedLib = if (inRead) scanLibraryAll(nextLib) else nextLib
            val scannedQuiz = if (inQuiz) scanQuizAll(nextQuiz) else nextQuiz
            if (inRead) runCatching { store.saveLibrary(scannedLib) }
            if (inQuiz) runCatching { store.saveQuizLibrary(quizLibraryForStore(scannedQuiz)) }
            state = state.copy(
                library = scannedLib,
                quizLibrary = scannedQuiz,
                libraryBusy = false,
                quizBusy = false,
            )
            toast("已导入列表")
        }
    }

    /** 开始刷一个 CSV：读原文 → 解析 → 开一轮。同一份还有没做完的就直接接着做。 */
    fun startQuizFile(file: QuizFile) = startQuiz(listOf(file), file.title)

    /** 把一组 CSV 合成一轮（按文件顺序拼起来）。 */
    fun startQuizGroup(files: List<QuizFile>, title: String) = startQuiz(files, title)

    private fun startQuiz(files: List<QuizFile>, title: String) {
        val usable = files.filter { it.error.isBlank() && it.total > 0 }
        if (usable.isEmpty()) {
            toast("这里面没有能刷的题")
            return
        }
        val source = usable.joinToString("|") { it.uri }
        val key = "$title::$source"
        // 做完的轮次也认：再点同一份题库先回到上次的结算，想清空重来只能点「再来一遍」确认。
        val existing = state.quizSessions.firstOrNull { it.key == key }
        if (existing != null) {
            state = state.copy(screen = Screen.QUIZ, libraryTab = 1, activeQuizKey = key)
            return
        }
        val ctx = getApplication<Application>()
        state = state.copy(quizBusy = true, error = null)
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                usable.flatMap { file ->
                    val uri = Uri.parse(file.uri)
                    val text = if (uri.scheme == "file") {
                        runCatching { TextDecode.decode(File(uri.path ?: "").readBytes()) }.getOrNull()
                    } else {
                        QuizScanner.readText(ctx, uri)
                    }
                    if (text.isNullOrBlank()) emptyList()
                    else com.voyarina.caliedu.core.QuestionCsv.parse(text, file.name).questions.map { it to file.uri }
                }
            }
            if (loaded.isEmpty()) {
                state = state.copy(quizBusy = false)
                toast("这些文件现在读不出题来")
                return@launch
            }
            val questions = loaded.map { it.first }
            val session = QuizSession(
                key = key,
                title = title,
                source = source,
                questions = questions,
                origins = loaded.map { it.second },
                answers = List(questions.size) { null },
                updatedAt = System.currentTimeMillis(),
            )
            val sessions = state.quizSessions.filterNot { it.key == key } + session
            state = state.copy(
                quizBusy = false,
                screen = Screen.QUIZ,
                libraryTab = 1,
                activeQuizKey = key,
                quizSessions = sessions,
            )
            saveSessions()
        }
    }

    private fun activeSession(): QuizSession? =
        state.quizSessions.firstOrNull { it.key == state.activeQuizKey }

    private fun putSession(session: QuizSession) {
        state = state.copy(
            quizSessions = state.quizSessions.map { if (it.key == session.key) session else it }
        )
        saveSessions()
    }

    /** 刷题进度落盘：没做完的接回来继续，做完的留最近几轮供回头看结算。 */
    private fun saveSessions() {
        val finished = state.quizSessions
            .filter { it.finished }
            .sortedByDescending { it.updatedAt }
            .distinctBy { it.key }
            .take(MAX_SAVED_FINISHED)
        val keep = state.quizSessions.filterNot { it.finished } + finished
        viewModelScope.launch { runCatching { store.saveQuizSessions(keep) } }
    }

    private fun recordAnswer(session: QuizSession, response: String, correct: Boolean) {
        val list = session.answers.toMutableList()
        if (session.index !in list.indices) return
        list[session.index] = QuizRecord(response, correct)
        val now = System.currentTimeMillis()
        putSession(
            session.copy(
                answers = list,
                selected = "",
                autoNext = correct,
                updatedAt = now,
            )
        )
        session.current?.let { q ->
            syncWrongBook(q, session.title, session.origins.getOrNull(session.index).orEmpty(), correct, now)
        }
    }

    /** 答错记进错题本；再答对就划掉。 */
    private fun syncWrongBook(question: QuizQuestion, from: String, origin: String, correct: Boolean, now: Long) {
        val book = if (correct) state.wrongBook.remove(question) else state.wrongBook.add(question, from, origin, now)
        if (book == state.wrongBook) return
        state = state.copy(wrongBook = book)
        viewModelScope.launch { runCatching { store.saveWrongBook(book) } }
    }

    /**
     * 按下选项即作答：单选取该字母、判断取 √/×，立刻判定；
     * 多选只切换勾选，要按右下角确认（或点右侧边缘）才提交。
     */
    fun quizSelect(value: String) {
        val s = activeSession() ?: return
        if (s.finished || s.currentAnswer != null) return
        val q = s.current ?: return
        when (q.type) {
            QuizType.SINGLE, QuizType.JUDGE -> {
                val resp = if (q.type == QuizType.JUDGE) (com.voyarina.caliedu.core.QuestionCsv.normalizeJudge(value) ?: value) else value
                recordAnswer(s, resp, q.check(resp))
            }

            QuizType.MULTIPLE -> {
                val ch = value.firstOrNull() ?: return
                val set = s.selected.toCharArray().filter { it in 'A'..'H' }.toMutableSet()
                if (!set.add(ch)) set.remove(ch)
                putSession(s.copy(selected = set.sorted().joinToString(""), updatedAt = System.currentTimeMillis()))
            }

            else -> Unit
        }
    }

    /** 不确定：不猜，直接按答错记下并收进错题本，同时展开答案与解析。 */
    fun quizUnsure() {
        val s = activeSession() ?: return
        if (s.finished || s.currentAnswer != null) return
        if (s.current == null) return
        recordAnswer(s, UNSURE_RESPONSE, false)
        toast("已加入错题本")
    }

    /** 填空/多选的确认（多选勾好后按确认才提交）。 */
    fun quizSubmit(response: String? = null) {
        val s = activeSession() ?: return
        val q = s.current ?: return
        if (s.finished || s.currentAnswer != null) return
        if (q.type == QuizType.ESSAY) return
        val resp = (response ?: if (q.type == QuizType.MULTIPLE) s.selected else "").trim()
        if (resp.isBlank()) {
            toast("先作答")
            return
        }
        recordAnswer(s, resp, q.check(resp))
    }

    /** 简答题：先看参考答案，再自己评「记住 / 没记住」。 */
    fun quizReveal() {
        val s = activeSession() ?: return
        val q = s.current ?: return
        if ((q.type != QuizType.ESSAY && q.type != QuizType.FILL) || s.currentAnswer != null || s.revealedNow) return
        putSession(s.copy(revealed = s.revealed + s.index, updatedAt = System.currentTimeMillis()))
    }

    fun quizSelfGrade(ok: Boolean) {
        val s = activeSession() ?: return
        val q = s.current ?: return
        if ((q.type != QuizType.ESSAY && q.type != QuizType.FILL) || !s.revealedNow || s.currentAnswer != null) return
        recordAnswer(s, if (ok) "记住" else "没记住", ok)
    }

    /** 往后翻一题；没答的题也能翻过去。最后一题往后：没答完的跳回第一道没答的，全答完才结束。 */
    fun quizNext() {
        val s = activeSession() ?: return
        if (s.finished) return
        val now = System.currentTimeMillis()
        if (s.index + 1 < s.total) {
            putSession(s.copy(index = s.index + 1, selected = "", autoNext = false, updatedAt = now))
        } else {
            val missing = s.answers.indexOfFirst { it == null }
            if (missing >= 0) {
                putSession(s.copy(index = missing, selected = "", autoNext = false, updatedAt = now))
            } else {
                putSession(s.copy(finished = true, autoNext = false, updatedAt = now))
            }
        }
    }

    fun quizPrev() {
        val s = activeSession() ?: return
        if (s.finished || s.index <= 0) return
        putSession(s.copy(index = s.index - 1, selected = "", autoNext = false, updatedAt = System.currentTimeMillis()))
    }

    /** 目录里点某一题直接跳过去；答过的题保留状态，只读回看。速读里点题会切回单步。 */
    fun quizJump(index: Int) {
        val s = activeSession() ?: return
        if (s.finished || index !in 0 until s.total) return
        putSession(
            s.copy(
                index = index,
                selected = "",
                quickRead = false,
                autoNext = false,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    /** 单步 / 速读切换：速读把整份题连着排下来，只看不答。 */
    fun quizToggleQuickRead() {
        val s = activeSession() ?: return
        if (s.finished) return
        putSession(
            s.copy(
                quickRead = !s.quickRead,
                autoNext = false,
                selected = "",
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    fun quizRestart() {
        val s = activeSession() ?: return
        putSession(
            s.copy(
                index = 0,
                answers = List(s.total) { null },
                selected = "",
                revealed = emptySet(),
                quickRead = false,
                autoNext = false,
                finished = false,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    /** 清空当前这道题的作答记录：回到未作答；答错记进错题本的那条也一并撤掉。 */
    fun quizClearCurrent() {
        val s = activeSession() ?: return
        val q = s.current ?: return
        val rec = s.answerAt(s.index)
        if (rec == null && !s.revealedNow) return
        val list = s.answers.toMutableList()
        list[s.index] = null
        putSession(
            s.copy(
                answers = list,
                selected = "",
                revealed = s.revealed - s.index,
                autoNext = false,
                finished = false,
                updatedAt = System.currentTimeMillis(),
            )
        )
        if (rec != null && !rec.correct) {
            val book = state.wrongBook.remove(q)
            if (book != state.wrongBook) {
                state = state.copy(wrongBook = book)
                viewModelScope.launch { runCatching { store.saveWrongBook(book) } }
            }
        }
        toast("本题记录已清空")
    }

    /** 「点错了」：撤掉本题作答，重新做这一题；答错记进错题本的那条也一并撤掉。 */
    fun quizRedoCurrent() {
        val s = activeSession() ?: return
        val q = s.current ?: return
        val rec = s.answerAt(s.index) ?: return
        val list = s.answers.toMutableList()
        list[s.index] = null
        putSession(
            s.copy(
                answers = list,
                selected = "",
                revealed = s.revealed - s.index,
                autoNext = false,
                finished = false,
                updatedAt = System.currentTimeMillis(),
            )
        )
        if (!rec.correct) {
            val book = state.wrongBook.remove(q)
            if (book != state.wrongBook) {
                state = state.copy(wrongBook = book)
                viewModelScope.launch { runCatching { store.saveWrongBook(book) } }
            }
        }
        toast("已撤销，重新做这一题")
    }

    /** 一轮做完后只重刷刚才错的那几道。 */
    fun quizRetryWrong() {
        val s = activeSession() ?: return
        val wrongIdx = s.questions.indices.filter { s.answerAt(it)?.correct == false }
        if (wrongIdx.isEmpty()) {
            toast("这一轮没有错题")
            return
        }
        val wrong = wrongIdx.map { s.questions[it] }
        val now = System.currentTimeMillis()
        val next = QuizSession(
            key = "${s.key}::wrong::$now",
            title = "${s.title} · 错题",
            source = s.source,
            questions = wrong,
            origins = wrongIdx.map { s.origins.getOrNull(it).orEmpty() },
            answers = List(wrong.size) { null },
            updatedAt = now,
        )
        state = state.copy(
            quizSessions = state.quizSessions.filterNot { it.key == next.key } + next,
            activeQuizKey = next.key,
        )
        saveSessions()
    }

    // ---------------------------------------------------------------- 错题本

    /** 把错题本里的题拉出来刷一轮。错题本变了就按新的题重开一轮。 */
    fun startWrongBook() {
        val entries = state.wrongBook.ordered
        if (entries.isEmpty()) {
            toast("错题本是空的")
            return
        }
        startWrongSubset(entries, "错题本", source = "wrongbook")
    }

    /** 只刷某个题库 / 某个分组下的错题。 */
    fun startWrongFor(uris: List<String>, title: String) {
        val wanted = uris.toSet()
        val entries = state.wrongBook.ordered.filter { it.origin in wanted }
        if (entries.isEmpty()) {
            toast("这部分没有错题")
            return
        }
        val key = "${uris.joinToString("|").hashCode()}"
        startWrongSubset(entries, "${title.ifBlank { "题库" }} · 错题", source = "wrongset::$key")
    }

    private fun startWrongSubset(entries: List<WrongEntry>, title: String, source: String) {
        val questions = entries.map { it.question }
        val key = "$source::$title::${entries.joinToString(",") { it.key }.hashCode()}"
        val existing = state.quizSessions.firstOrNull { it.key == key }
        if (existing != null) {
            state = state.copy(screen = Screen.QUIZ, libraryTab = 1, activeQuizKey = key)
            return
        }
        val now = System.currentTimeMillis()
        val session = QuizSession(
            key = key,
            title = title,
            source = source,
            questions = questions,
            origins = entries.map { it.origin },
            answers = List(questions.size) { null },
            updatedAt = now,
        )
        // 同一时间只留一轮错题练习；做完的错题轮次留着看结算，不再被新一轮顺手抹掉。
        val sessions = state.quizSessions.filterNot {
            it.key == key || ((it.source.startsWith("wrongbook") || it.source.startsWith("wrongset")) && !it.finished)
        } + session
        state = state.copy(
            screen = Screen.QUIZ,
            libraryTab = 1,
            activeQuizKey = key,
            quizSessions = sessions,
        )
        saveSessions()
    }

    fun removeWrong(key: String) {
        val book = state.wrongBook.removeKey(key)
        state = state.copy(wrongBook = book)
        viewModelScope.launch { runCatching { store.saveWrongBook(book) } }
    }

    fun clearWrongBook() {
        val book = state.wrongBook.clear()
        state = state.copy(
            wrongBook = book,
            quizSessions = state.quizSessions.filterNot { (it.source.startsWith("wrongbook") || it.source.startsWith("wrongset")) && !it.finished },
        )
        saveSessions()
        viewModelScope.launch { runCatching { store.saveWrongBook(book) } }
        toast("错题本已清空")
    }

    /**
     * 从刷题页返回：未做完的挂起；做完的结算也留着，再点同一份题库先看结算。
     * 清空进度只能走结算页的「再来一遍」并二次确认。
     */
    fun quizBack() {
        state = state.copy(screen = Screen.LIBRARY, libraryTab = 1, activeQuizKey = "")
        saveSessions()
    }

    fun quizClose() {
        state = state.copy(screen = Screen.LIBRARY, libraryTab = 1, activeQuizKey = "")
        saveSessions()
    }

    fun quizContinue(key: String) {
        if (state.quizSessions.none { it.key == key && !it.finished }) return
        state = state.copy(screen = Screen.QUIZ, libraryTab = 1, activeQuizKey = key)
    }

    fun quizDiscard(key: String) {
        state = state.copy(
            quizSessions = state.quizSessions.filterNot { it.key == key },
            activeQuizKey = if (state.activeQuizKey == key) "" else state.activeQuizKey,
        )
        saveSessions()
    }

    fun quizDiscard() {
        val key = state.activeQuizKey
        if (key.isNotBlank()) quizDiscard(key)
    }

    // ---------------------------------------------------------------- 一课的生命周期

    fun startSample(track: Track = Track.CODE) {
        work?.cancel()
        endLoading()
        val sample: Sample = if (track == Track.MATH) MathSample else SampleLesson
        // 同一份示例只留一条记录：反复点示例不该堆出一串一模一样的课。
        val existing = state.records.firstOrNull {
            it.offline && it.plan.title == sample.plan.title && Track.of(it.plan.kind) == track
        }
        // 没走完的接着走；已经走完的重跑，但复用同一条记录。
        if (existing != null && !existing.finished) {
            openRecord(existing)
            return
        }
        switchLesson()
        val now = System.currentTimeMillis()
        val record = LessonRecord(
            id = existing?.id ?: UUID.randomUUID().toString(),
            title = sample.plan.title,
            oneLine = sample.plan.oneLine,
            source = "内置示例",
            offline = true,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            plan = sample.plan,
        )
        draft = ""
        state = state.copy(
            plan = sample.plan,
            contents = sample.contents,
            screen = Screen.LESSON,
            offline = true,
            progress = Progress(),
            feedback = null,
            notes = "",
            finished = false,
            reviewing = false,
            reading = false,
            readingAt = -1,
            recordId = record.id,
            lessonReturn = lessonReturnOf(),
            solved = 0,
            wrongs = 0,
            mistakes = emptyList(),
            passed = emptySet(),
            waitingStep = -1,
        )
        saveRecord(record)
    }

    /** 内置讲义示例：直接读 assets 里的 md，不走模型。 */
    fun startDocSample() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.assets.open("samples/abalone.md").bufferedReader().use { it.readText() }
                }.getOrNull()
            }
            if (raw.isNullOrBlank()) {
                state = state.copy(error = "内置讲义读不出来。")
                return@launch
            }
            openDoc(raw, "鲍鱼年龄预测 · 讲义")
            // 讲义现在住在资料页：从记录页点「示例」打开，退出也该落到它该在的地方。
            state = state.copy(lessonReturn = Screen.LIBRARY)
        }
    }

    private fun openDoc(raw: String, name: String, uri: String = "") {
        work?.cancel()
        endLoading()
        // 同一份原文再打开一次，接着上次读到的地方，而不是复制一份 176KB 的原文进记录。
        // 比字符串本身而不是长度：两篇长度相同的不同讲义会被误判成同一份。
        val same = state.records.firstOrNull { it.offline && it.source == raw }
        val mark = same?.mark ?: MdLesson.MARK_AUTO
        val doc = MdLesson.parse(raw, name, mark)
        if (same != null) {
            var target = refreshDoc(same, doc, raw)
            // 老记录没存 uri，资料页就只能按文件名猜。这次既然知道是哪个文件读进来的，补上。
            if (uri.isNotBlank() && target.uri != uri) {
                target = target.copy(uri = uri)
                saveRecord(target)
            }
            openRecord(target)
            return
        }
        switchLesson()
        if (doc.plan.steps.isEmpty()) {
            state = state.copy(error = "这份 Markdown 里没找到可分节的标记（# / ## / > ）。")
            return
        }
        val now = System.currentTimeMillis()
        val record = LessonRecord(
            id = UUID.randomUUID().toString(),
            title = doc.plan.title,
            oneLine = doc.plan.oneLine,
            // 讲义把全文存在 source 里：正文是解析出来的，没必要再存一份
            source = raw,
            offline = true,
            createdAt = now,
            updatedAt = now,
            plan = doc.plan,
            mark = mark,
            uri = uri,
        )
        maybePromptTagInvite(record)
        draft = ""
        state = state.copy(
            plan = doc.plan,
            contents = doc.contents,
            screen = Screen.LESSON,
            offline = true,
            progress = Progress(),
            feedback = null,
            notes = "",
            finished = false,
            reviewing = false,
            reading = false,
            readingAt = -1,
            recordId = record.id,
            lessonReturn = lessonReturnOf(),
            mark = mark,
            solved = 0,
            wrongs = 0,
            mistakes = emptyList(),
            passed = emptySet(),
        )
        saveRecord(record)
    }

    /**
     * 换一份讲义的分节标记。
     *
     * 自动判断认错的时候（整篇只有一节，或者被 `###` 切得太碎），在这里改一次，
     * 之后每次打开都按这个标记切。位置按「读到第几成」换算，不会一下跳回开头。
     */
    fun setSectionMark(mark: String) {
        val record = state.records.firstOrNull { it.id == state.recordId }
        if (record == null || record.source.isBlank()) {
            toast("这一课不是从讲义来的，没有分节标记可换。")
            return
        }
        val doc = MdLesson.parse(record.source, record.headline, mark)
        if (doc.plan.steps.isEmpty()) {
            toast("按「${MdLesson.labelOf(mark)}」切不出任何一节。")
            return
        }
        val oldTotal = state.plan?.steps?.size ?: 0
        val ratio = if (oldTotal <= 1) 0f else state.progress.idx.toFloat() / (oldTotal - 1)
        val newTotal = doc.plan.steps.size
        val cursor = (ratio * (newTotal - 1)).roundToInt().coerceIn(0, newTotal - 1)
        val at = if (state.readingAt >= 0) cursor else state.readingAt

        val keptPlan = doc.plan.copy(tags = record.plan.tags)
        val updated = record.copy(
            title = keptPlan.title,
            oneLine = keptPlan.oneLine,
            plan = keptPlan,
            contents = doc.contents,
            mark = doc.mark,
            cursor = cursor,
            readingAt = at,
            finished = false,
            updatedAt = System.currentTimeMillis(),
        )
        state = state.copy(
            plan = keptPlan,
            contents = doc.contents,
            progress = Progress(idx = cursor),
            readingAt = at,
            mark = doc.mark,
            finished = false,
            passed = emptySet(),
        )
        saveRecord(updated)
        toast("分节标记：${MdLesson.labelOf(doc.mark)} · 共 $newTotal 节")
    }

    /**
     * 从原文件重读当前讲义。
     *
     * 讲义打开后原文和切好的节都留在记录里，外部把 md 改了这边看不到。
     * 按记录里的 uri 重读一遍、按当前分节标记重切，读到第几节沿着走。
     */
    fun refreshCurrentDoc() {
        if (state.docRefreshing) return
        val record = state.records.firstOrNull { it.id == state.recordId } ?: return
        if (!state.isDoc || record.uri.isBlank()) return
        val ctx = getApplication<Application>()
        state = state.copy(docRefreshing = true, error = null)
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) { readText(ctx, Uri.parse(record.uri)) }
            if (raw.isNullOrBlank()) {
                state = state.copy(docRefreshing = false)
                toast("读不到这个文件，可能已被移动或删除")
                return@launch
            }
            if (raw == record.source) {
                state = state.copy(docRefreshing = false)
                toast("原文没有变化")
                return@launch
            }
            val doc = MdLesson.parse(raw, record.headline, record.mark)
            if (doc.plan.steps.isEmpty()) {
                state = state.copy(docRefreshing = false)
                toast("这份 Markdown 里没找到可分节的标记")
                return@launch
            }
            val total = doc.plan.steps.size
            val idx = (if (state.reading && state.readingAt >= 0) state.readingAt else state.progress.idx)
                .coerceIn(0, total - 1)
            val passed = state.passed.filter { it < total }.toSet()
            val keptPlan = doc.plan.copy(tags = record.plan.tags)
            val updated = record.copy(
                title = keptPlan.title,
                oneLine = keptPlan.oneLine,
                source = raw,
                plan = keptPlan,
                contents = emptyMap(),
                mark = doc.mark,
                cursor = idx,
                passed = passed.sorted(),
                readingAt = idx,
                updatedAt = System.currentTimeMillis(),
            )
            val evicted = lessons.save(updated)
            reportStoreIssues(evicted)
            state = state.copy(
                plan = keptPlan,
                contents = doc.contents,
                progress = Progress(idx = idx),
                passed = passed,
                readingAt = idx,
                mark = doc.mark,
                finished = false,
                feedback = null,
                waitingStep = -1,
                docRefreshing = false,
                records = (state.records.filterNot { it.id == updated.id } + updated)
                    .sortedByDescending { it.updatedAt },
            )
            toast("已刷新 · 共 $total 节")
        }
    }

    /**
     * 从讲义里的 Q/A 出一整套自测题。
     *
     * 遮罩不用模型；其余三种都只在原文上做最小改动：补干扰项、挖一个空、换情境重出。
     * 答案太长又拆不动的留成阅读节——宁可少一道题，也不出一道判不准的题。
     */
    fun quizFromDoc(item: PdfItem, mode: QuizMode = QuizMode.CHOICE) {
        if (mode == QuizMode.MASK) {
            openAsDoc(item)
            return
        }
        if (!state.settings.canTalk) {
            toast("这种出题方式需要模型。可以先选「遮罩自测」，不用配 Key。")
            return
        }
        val ctx = getApplication<Application>()
        state = state.copy(libraryBusy = true, error = null)
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) { readText(ctx, Uri.parse(item.uri)) }
            if (raw.isNullOrBlank()) {
                state = state.copy(libraryBusy = false, error = "这个文件读不出内容。")
                return@launch
            }
            val qas = withContext(Dispatchers.Default) { QaParser.parse(raw) }
            if (qas.isEmpty()) {
                state = state.copy(libraryBusy = false)
                toast("没识别到成对的 Q/A（Q: … A: …，引用块、列表、加粗都认）")
                return@launch
            }
            state = state.copy(libraryBusy = false)
            val settings = store.current()
            val name = item.name.substringBeforeLast('.').ifBlank { "问答自测" }
            beginLoading("正在准备 ${qas.size} 道问答")
            try {
                val items = when (mode) {
                    QuizMode.CHOICE -> choiceItems(settings, name, qas)
                    QuizMode.FILL -> fillItems(settings, name, qas)
                    QuizMode.VARIANT -> variantItems(settings, name, qas)
                    QuizMode.MASK -> emptyList()
                }
                if (items.none { it.kind != QuizKind.READ }) {
                    fail(ChatException("模型没给出可用的题目。可以先用「遮罩自测」。"))
                    return@launch
                }
                openQuiz(quizPlan(item, raw, items, name), items)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    /** 选择题：长答案先在原文里拆短，再让模型只补三个干扰项。 */
    private suspend fun choiceItems(settings: LlmSettings, name: String, qas: List<Qa>): List<QuizItem> {
        val long = qas.mapIndexedNotNull { index, qa ->
            if (qa.answer.length > CHOICE_ANSWER_MAX) (index + 1) to qa else null
        }
        state = state.copy(
            loading = if (long.isEmpty()) "正在给 ${qas.size} 道问答出选项" else "正在把长答案拆成小题"
        )
        val splits = if (long.isEmpty()) emptyMap()
        else generator.splitLongAnswers(settings, name, long.take(MAX_SPLIT_ANSWERS))
        val items = buildList {
            qas.forEachIndexed { index, qa ->
                val sub = splits[index + 1]
                when {
                    qa.answer.length <= CHOICE_ANSWER_MAX -> add(QuizItem(qa, QuizKind.CHOICE))
                    !sub.isNullOrEmpty() -> sub.forEach { add(QuizItem(it, QuizKind.CHOICE)) }
                    else -> add(QuizItem(qa, QuizKind.READ))
                }
            }
        }
        val asking = items.mapIndexedNotNull { index, item ->
            if (item.kind == QuizKind.CHOICE) (index + 1) to item.qa else null
        }
        state = state.copy(loading = "正在给 ${asking.size} 道问答出选项")
        val options = if (asking.isEmpty()) emptyMap() else generator.quizOptions(settings, name, asking)
        return items.mapIndexed { index, item ->
            if (item.kind == QuizKind.CHOICE) item.copy(options = options[index + 1].orEmpty()) else item
        }
    }

    /** 填空题：模型从答案里挖一个短空，题干和答案都还是原文的。 */
    private suspend fun fillItems(settings: LlmSettings, name: String, qas: List<Qa>): List<QuizItem> {
        val long = qas.mapIndexedNotNull { index, qa ->
            if (qa.answer.length > FILL_ANSWER_MAX) (index + 1) to qa else null
        }
        state = state.copy(
            loading = if (long.isEmpty()) "正在把 ${qas.size} 道问答改成填空" else "正在把长答案拆成小题"
        )
        val splits = if (long.isEmpty()) emptyMap()
        else generator.splitLongAnswers(settings, name, long.take(MAX_SPLIT_ANSWERS))
        val items = buildList {
            qas.forEachIndexed { index, qa ->
                val sub = splits[index + 1]
                when {
                    qa.answer.length <= FILL_ANSWER_MAX -> add(QuizItem(qa, QuizKind.FILL))
                    !sub.isNullOrEmpty() -> sub.forEach { add(QuizItem(it, QuizKind.FILL)) }
                    else -> add(QuizItem(qa, QuizKind.READ))
                }
            }
        }
        val asking = items.mapIndexedNotNull { index, item ->
            if (item.kind == QuizKind.FILL) (index + 1) to item.qa else null
        }
        state = state.copy(loading = "正在给 ${asking.size} 道题挖空")
        val blanks = if (asking.isEmpty()) emptyMap() else generator.fillBlanks(settings, name, asking)
        return items.mapIndexed { index, item ->
            val blank = blanks[index + 1]
            if (item.kind == QuizKind.FILL && blank != null && blank.answer.isNotBlank()) {
                item.copy(prompt = blank.question, answer = blank.answer)
            } else item
        }
    }

    /** 变式题：只拿短问答做种子，一次接力就拿到「新题 + 答案 + 干扰项」。 */
    private suspend fun variantItems(settings: LlmSettings, name: String, qas: List<Qa>): List<QuizItem> {
        val seeds = qas.mapIndexedNotNull { index, qa ->
            if (qa.answer.length <= CHOICE_ANSWER_MAX) (index + 1) to qa else null
        }.take(MAX_VARIANT_SEEDS)
        if (seeds.isEmpty()) return qas.map { QuizItem(it, QuizKind.READ) }
        state = state.copy(loading = "正在按 ${seeds.size} 道问答出变式题")
        val made = generator.variantQuiz(settings, name, seeds)
        return seeds.mapIndexed { index, (_, original) ->
            val generated = made[index + 1]
            if (generated == null || generated.qa.answer.isBlank()) {
                QuizItem(original, QuizKind.FILL)
            } else {
                QuizItem(
                    qa = generated.qa,
                    kind = if (generated.options.size >= 2) QuizKind.CHOICE else QuizKind.FILL,
                    answer = generated.qa.answer,
                    options = generated.options,
                )
            }
        }
    }

    /** 题干当步骤名时只折空白，不截字：目录和顶栏的省略号负责显示，数据本身要完整。 */
    private fun stepTitle(text: String): String =
        text.replace(Regex("\\s+"), " ").trim().ifBlank { "自测" }

    private fun quizPlan(item: PdfItem, raw: String, items: List<QuizItem>, name: String): LessonPlan {
        val track = TrackDetector.detect(raw)
        return LessonPlan(
            title = name.take(40),
            kind = track.key,
            oneLine = "${items.count { it.kind != QuizKind.READ }} 问",
            tags = Subject.guess(raw, name)?.let { listOf(it) }
                ?: Subject.normalize(emptyList(), track, name),
            steps = items.mapIndexed { index, item ->
                StepBrief(
                    n = index + 1,
                    title = stepTitle(item.prompt),
                    stage = "自测",
                    goal = "",
                    judgeKind = when (item.kind) {
                        QuizKind.CHOICE -> "choice"
                        QuizKind.FILL -> "short"
                        QuizKind.READ -> "none"
                    },
                )
            },
            needsRun = false,
        )
    }

    /** 填空的答案可能和原文略有出入，两个都收；归一化后重复的只留一个。 */
    private fun expectedAnswers(item: QuizItem): String =
        listOf(item.answer, item.qa.answer)
            .filter { it.isNotBlank() }
            .distinctBy { Judge.normalize(it) }
            .joinToString("|")

    private fun openQuiz(plan: LessonPlan, items: List<QuizItem>) {
        val contents = items.mapIndexed { index, item ->
            val n = index + 1
            when (item.kind) {
                QuizKind.READ -> StepContent(
                    n = n,
                    blocks = listOf(Block("core", item.qa.answer)),
                    question = Question(),
                    hints = emptyList(),
                    onCorrect = "",
                    summary = emptyList(),
                )

                QuizKind.FILL -> StepContent(
                    n = n,
                    question = Question(
                        prompt = item.prompt,
                        kind = "short",
                        answer = item.answer,
                        expect = expectedAnswers(item),
                    ),
                    onCorrect = item.qa.answer,
                )

                QuizKind.CHOICE -> {
                    val distractors = item.options
                        .filter { Judge.normalize(it) != Judge.normalize(item.answer) }
                        .distinctBy { Judge.normalize(it) }
                        .take(3)
                    if (distractors.isEmpty()) {
                        // 模型没给可用选项：降级成填空，不硬造一道一眼能猜中的选择题。
                        StepContent(
                            n = n,
                            question = Question(
                                prompt = item.qa.question,
                                kind = "short",
                                answer = item.answer,
                                expect = expectedAnswers(item),
                            ),
                            onCorrect = item.qa.answer,
                        )
                    } else {
                        StepContent(
                            n = n,
                            question = Question(
                                prompt = item.prompt,
                                kind = "choice",
                                choices = buildChoices(item.answer, distractors, n),
                                answer = item.answer,
                            ),
                            // 答对之后才给完整答案，答题前它只藏在选项里。
                            onCorrect = item.qa.answer,
                        )
                    }
                }
            }
        }.associateBy { it.n }

        val now = System.currentTimeMillis()
        val record = LessonRecord(
            id = UUID.randomUUID().toString(),
            title = plan.title,
            oneLine = plan.oneLine,
            offline = false,
            createdAt = now,
            updatedAt = now,
            plan = plan,
            contents = contents,
        )
        endLoading()
        draft = ""
        state = state.copy(
            plan = plan,
            contents = contents,
            screen = Screen.LESSON,
            offline = false,
            progress = Progress(),
            feedback = null,
            notes = "",
            finished = false,
            reviewing = false,
            reading = false,
            readingAt = -1,
            recordId = record.id,
            lessonReturn = lessonReturnOf(),
            solved = 0,
            wrongs = 0,
            mistakes = emptyList(),
            passed = emptySet(),
        )
        saveRecord(record)
        val reading = plan.steps.count { it.judgeKind == "none" }
        if (reading > 0) toast("$reading 条答案太长，留成了阅读节")
    }

    /** 正确项轮换位置：全放第一个，用户闭眼都能答对。 */
    private fun buildChoices(answer: String, distractors: List<String>, n: Int): List<Choice> {
        val items = distractors.toMutableList()
        items.add((n - 1) % (items.size + 1), answer)
        return items.map { Choice(label = it, value = it) }
    }

    fun start(track: Track? = null) {
        val raw = input.trim()
        if (raw.isBlank()) {
            state = state.copy(error = "先粘一道题，或者一段代码。")
            return
        }
        val text = if (raw.length > MAX_INPUT_CHARS) {
            val cut = raw.take(MAX_INPUT_CHARS)
            input = cut
            toast("题面 ${raw.length} 字，只取了前 $MAX_INPUT_CHARS 字")
            cut
        } else {
            raw
        }
        work?.cancel()
        work = viewModelScope.launch {
            val settings = store.current()
            if (!settings.canTalk) {
                state = state.copy(error = "还没配模型。去设置里填 Key，或者切到「手动接力」。下面先用示例演示。")
                startSample()
                return@launch
            }
            beginLoading("正在读题")
            try {
                openNew(generator.analyze(settings, text, track), text, settings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    /** 拆题成功之后：建记录、进学习页、写讲义。手输的题和同类题共用这一段。 */
    private fun openNew(plan: LessonPlan, source: String, settings: LlmSettings) {
        switchLesson()
        val now = System.currentTimeMillis()
        val record = LessonRecord(
            id = UUID.randomUUID().toString(),
            title = plan.title,
            oneLine = plan.oneLine,
            source = source.take(4000),
            offline = false,
            createdAt = now,
            updatedAt = now,
            plan = plan,
        )
        draft = ""
        state = state.copy(
            plan = plan,
            // 必须清空：从「练一道同类的」进来时，上一课的 contents 还在，
            // 新第 1 步的编号同样是 1，会直接把旧课的正文顶上来。
            contents = emptyMap(),
            screen = Screen.LESSON,
            offline = false,
            progress = Progress(),
            feedback = null,
            notes = "",
            finished = false,
            readingAt = -1,
            reviewing = false,
            reading = false,
            recordId = record.id,
            lessonReturn = lessonReturnOf(),
            solved = 0,
            wrongs = 0,
            mistakes = emptyList(),
            passed = emptySet(),
            waitingStep = -1,
            askOpen = false,
            asking = false,
            askMessages = emptyList(),
        )
        askInput = ""
        askPartial = ""
        saveRecord(record)
        endLoading()
        // loadStep 开头会 work?.cancel()；此刻 work 就是正在跑的这一条，先摘掉它。
        work = null
        // 接力模式下逐步写就是逐步复制粘贴：6 步课要人工往返 7 次。
        // 这里一次把整份讲义要回来，整节课只剩两次：拆题、写讲义。
        if (settings.mode == ChannelMode.RELAY) teachAllSteps(plan) else loadStep(0)
    }

    /**
     * 接力模式：一次写完所有步骤。
     *
     * 漏写的步骤不在这里自动补——补一次就是又一次复制粘贴，
     * 交给用户在学习页按需「补写」，一次失败不至于把人拖进第三轮。
     */
    private fun teachAllSteps(plan: LessonPlan) {
        val seq = lessonSeq
        work = viewModelScope.launch {
            beginLoading("正在写整份讲义 · 共 ${plan.steps.size} 步")
            try {
                val settings = store.current()
                // 一批最多 6 步：多数模型单次输出在 4k token 封顶，6 步正文差不多 3k。
                val batches = plan.steps.chunked(RELAY_BATCH_STEPS)
                val all = mutableMapOf<Int, StepContent>()
                batches.forEach { batch ->
                    if (seq != lessonSeq) return@launch
                    val part = generator.teachAll(settings, plan, batch, state.notes)
                    if (seq != lessonSeq) return@launch
                    if (part.isEmpty()) {
                        throw ChatException("第 ${batch.first().n}–${batch.last().n} 步没解析出来，可以在通读里点「补写」。")
                    }
                    all += part
                    state = state.copy(contents = all)
                    persist()
                }
                endLoading()
                loadStep(0)
                val missing = plan.steps.size - all.size
                if (missing > 0) {
                    state = state.copy(error = "有 $missing 步没写出来，可以在通读里点「补写」。")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    /**
     * 同类型再来一道。
     *
     * 只换情境和数，不换知识点与解题骨架，所以先让模型照原题改写出一道新题，
     * 再走同一条拆题流水线——不另起一套 prompt，也不降低后续讲义的稳定性。
     * 手动接力模式下要人肉转两趟，不划算，直接挡掉。
     */
    fun practiseSimilar() {
        val plan = state.plan ?: return
        // 接力模式要人肉转两趟（出题一趟、拆题一趟），不如让用户自己换一道。
        if (state.settings.mode != ChannelMode.DIRECT || !state.settings.configured) {
            state = state.copy(error = "出同类题需要直连模型。手动接力模式下不划算。")
            return
        }
        work?.cancel()
        work = viewModelScope.launch {
            beginLoading("正在出一道同类题")
            try {
                val settings = store.current()
                val text = generator.variant(settings, plan, state.notes)
                // 同类题沿用原题的题型，不重新猜：模型改写时可能把代码题写成应用题。
                openNew(generator.analyze(settings, text, Track.of(plan.kind)), text, settings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    /** 往回翻一步。已经过掉的步骤不会因为翻回来就要求重答。 */
    fun prev() {
        val idx = state.progress.idx - 1
        if (idx < 0) return
        loadStep(idx)
    }

    fun loadStep(index: Int) {
        val plan = state.plan ?: return
        if (index !in plan.steps.indices) return
        // 换了步，上一段的追问就不再是「关于这一步」的了，留着会答串题。
        askWork?.cancel()
        askWork = null
        // 走完的课点目录跳进来，是回看，不是把这一课重新打开：
        // 已过的步全给上，题目不再要求作答，记录也保持「已完成」。
        val reviewing = state.reviewing || state.finished
        draft = ""
        state = state.copy(
            progress = Progress(idx = index),
            // 讲义只有一条进度：逐步翻到第几节，通读也停在那一节。
            readingAt = if (state.isDoc) index else state.readingAt,
            feedback = null,
            finished = false,
            reviewing = reviewing,
            passed = if (reviewing && state.passed.size < plan.steps.size) {
                plan.steps.indices.toSet()
            } else {
                state.passed
            },
            askOpen = false,
            asking = false,
            askMessages = emptyList(),
        )
        askInput = ""
        askPartial = ""
        // 回看只是翻着看，游标不能跟着走。
        if (!state.reviewing) persist()
        val brief = plan.steps[index]
        if (state.contents.containsKey(brief.n)) {
            prefetch(plan, index + 1)
            return
        }
        if (state.offline) return

        work?.cancel()
        val seq = lessonSeq
        work = viewModelScope.launch {
            beginLoading("正在写第 ${brief.n} 步")
            try {
                val settings = store.current()
                val content = generator.teach(settings, plan, brief, state.notes)
                if (seq != lessonSeq) return@launch
                state = state.copy(contents = state.contents + (brief.n to content))
                persist()
                endLoading()
                prefetch(plan, index + 1)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    /** 通读模式下补写某一步，不动游标。 */
    fun ensureStep(index: Int) {
        val plan = state.plan ?: return
        val brief = plan.steps.getOrNull(index) ?: return
        if (state.contents.containsKey(brief.n) || state.offline) return
        // 用集合挡并发：只用一个 waitingStep 的话，先点第 5 步再点第 8 步，
        // 第 5 步写完会把 waitingStep 清成 -1，同一步就能被再点一次，白花一份 token。
        if (filling.containsKey(brief.n)) return
        val seq = lessonSeq
        filling[brief.n] = viewModelScope.launch {
            state = state.copy(waitingStep = brief.n, error = null)
            try {
                val settings = store.current()
                val content = generator.teach(settings, plan, brief, state.notes)
                if (seq != lessonSeq) return@launch
                state = state.copy(contents = state.contents + (brief.n to content), waitingStep = -1)
                persist()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (seq != lessonSeq) return@launch
                state = state.copy(waitingStep = -1)
                fail(e)
            } finally {
                filling.remove(brief.n)
            }
        }
    }

    private fun prefetch(plan: LessonPlan, index: Int) {
        if (state.offline) return
        // 接力模式下每写一步都要人肉转一趟。提前把下一步的提示词弹出来，
        // 用户还没读完当前这一步，屏幕就被接力页盖住了。
        if (state.settings.mode != ChannelMode.DIRECT) return
        val brief = plan.steps.getOrNull(index) ?: return
        if (state.contents.containsKey(brief.n) || inflight.containsKey(brief.n)) return
        val seq = lessonSeq
        inflight[brief.n] = viewModelScope.launch {
            try {
                val settings = store.current()
                val content = generator.teach(settings, plan, brief, state.notes)
                if (seq != lessonSeq) return@launch
                state = state.copy(contents = state.contents + (brief.n to content))
                persist()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                inflight.remove(brief.n)
            }
        }
    }

    // ---------------------------------------------------------------- 判定

    fun submit(value: String) {
        val content = state.content ?: return
        val brief = state.brief ?: return
        if (state.progress.canAdvance) return
        // 批改还没回来就再点一次，会叠出第二个请求。
        if (state.grading) return
        val local = Judge.judge(content.question, value)

        if (local == Verdict.CORRECT) {
            accept(value, content.onCorrect)
            return
        }
        val openEnded = Judge.isOpenEnded(content.question)
        if (!openEnded || !state.settings.canGrade) {
            reject(value, content, local, null)
            return
        }
        // 本地判不准，交给模型复核一次。批改失败就当没发生，不能把学生卡住。
        val seq = lessonSeq
        val stepAtSubmit = state.progress.idx
        gradeWork?.cancel()
        gradeWork = viewModelScope.launch {
            state = state.copy(grading = true)
            try {
                // 读超时是 10 分钟。不设上限的话，一次挂死的批改会让「提交」一直灰着。
                val grade = withTimeoutOrNull(GRADE_TIMEOUT_MS) {
                    try {
                        generator.grade(state.settings, brief, content.question, value)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
                // 这期间用户可能换了课、也可能翻到了别的步，结果不能再写回去。
                if (seq != lessonSeq || state.progress.idx != stepAtSubmit) return@launch
                if (grade?.verdict == Verdict.CORRECT) {
                    accept(value, grade.note.ifBlank { content.onCorrect })
                } else {
                    reject(value, content, grade?.verdict ?: local, grade?.note)
                }
            } finally {
                // 换课和取消都会把协程打断；不复位的话 submit() 的守卫会把提交永久锁死。
                state = state.copy(grading = false)
            }
        }
    }

    private fun accept(value: String, reply: String) {
        val idx = state.progress.idx
        // 同一个关口只记一次：翻回来重答不会把「答对」累加。
        val already = state.progress.canAdvance || idx in state.passed
        draft = value
        state = state.copy(
            progress = state.progress.correct(),
            passed = state.passed + idx,
            feedback = Feedback(Verdict.CORRECT, reply.ifBlank { "对。" }),
            solved = if (already) state.solved else state.solved + 1,
            // 这一步之前错过，现在答对了：订正，并把下次复习往后推一档。
            mistakes = state.mistakes.map {
                if (it.step == idx && !it.fixed) Review.afterCorrect(it) else it
            },
        )
        persist()
    }

    private fun reject(value: String, content: StepContent, verdict: Verdict, note: String?) {
        val progressed = state.progress.wrong()
        val hint = content.hints.getOrNull(progressed.hintsShown - 1)
        val text = when {
            progressed.revealed ->
                "连错三次，这一步的答案先给你：${content.question.answer.ifBlank { content.question.expect }}"

            !note.isNullOrBlank() -> note
            verdict == Verdict.PARTIAL -> "差一点。$hint"
            hint != null -> hint
            else -> "再想想。"
        }
        val brief = state.brief
        val last = state.mistakes.lastOrNull()
        val duplicate = last != null && last.step == state.progress.idx && last.input == value
        val mistake = Mistake(
            step = state.progress.idx,
            title = brief?.title.orEmpty(),
            prompt = content.question.prompt,
            input = value,
            answer = content.question.answer.ifBlank { content.question.expect },
            at = System.currentTimeMillis(),
        )
        draft = value
        state = state.copy(
            progress = progressed,
            // 连错三次把答案给出来，这一步就算过去了；否则离开再回来还得再错三次。
            passed = if (progressed.revealed) state.passed + state.progress.idx else state.passed,
            // 公布答案不等于答对。用中性色，别让学生以为自己做对了。
            feedback = Feedback(if (progressed.revealed) Verdict.PARTIAL else verdict, text),
            notes = state.notes + "第 ${state.progress.idx + 1} 步答错：$value\n",
            wrongs = state.wrongs + 1,
            mistakes = if (duplicate) state.mistakes else (state.mistakes + mistake).takeLast(80),
        )
        persist()
    }

    /** 回看中途想退出：记录仍然是已完成；讲义直接回来源页，不去那张多余的完结屏。 */
    fun endReview() {
        if (!state.reviewing) return
        state = state.copy(
            reviewing = false,
            finished = true,
            progress = Progress(idx = state.reviewResume),
            passed = state.reviewPassed,
        )
        if (state.isDoc) {
            back()
            return
        }
        persist(finished = true)
        refreshRecords()
    }

    fun askHint() {
        val content = state.content ?: return
        val progressed = state.progress.hint()
        val hint = content.hints.getOrNull(progressed.hintsShown - 1)
        state = state.copy(progress = progressed, feedback = hint?.let { Feedback(Verdict.PARTIAL, it) })
        persist()
    }

    fun onDraft(text: String) {
        draft = text
    }

    fun next() {
        val plan = state.plan ?: return
        // 讲义型的「读过了」记在当前节上：目录里能看出读到哪，不必再问一遍。
        if (state.isDoc && state.progress.idx !in state.passed) {
            state = state.copy(passed = state.passed + state.progress.idx)
        }
        val nextIndex = state.progress.idx + 1
        if (nextIndex >= plan.steps.size) {
            // 讲义没有「答对几题」可总结，完结屏只是挡在正文和记录之间的一道墙：
            // 读完最后一节直接回来源页，进度照记，回看从目录里挑一节就行。
            if (state.isDoc) {
                state = state.copy(finished = true, reviewing = false)
                persist(finished = true)
                back()
                return
            }
            // 回看走到最后一步，回的是「走完了」那一屏，不是把这一课再结一次。
            if (state.reviewing) {
                state = state.copy(finished = true, reviewing = false)
                persist(finished = true)
                return
            }
            state = state.copy(finished = true)
            persist(finished = true)
            refreshRecords()
            return
        }
        loadStep(nextIndex)
    }

    /**
     * 走完之后回看。
     *
     * 记录里存着整份讲义，翻一遍不该再花钱重新生成。
     * 这里只是把游标挪回第一步，并把这课标成「已完成、正在翻」。
     */
    fun reviewSteps() {
        val plan = state.plan ?: return
        if (plan.steps.isEmpty()) return
        state = state.copy(
            finished = false,
            reviewing = true,
            // 回看是逐步翻题，不是接着读；上次停在通读也得回到单步。
            reading = false,
            reviewResume = state.progress.idx,
            reviewPassed = state.passed,
            progress = Progress(idx = 0),
            passed = plan.steps.indices.toSet(),
            feedback = null,
        )
        draft = ""
        // 这里不落盘：游标刚被归零，写下去记录页的进度条就当没学过。
    }

    // ---------------------------------------------------------------- 追问

    fun openAsk() {
        if (!state.settings.canTalk || state.settings.mode != ChannelMode.DIRECT) {
            state = state.copy(error = "追问需要直连模型。手动接力模式下每问一句都要人工转一趟，不划算。")
            return
        }
        askPartial = ""
        state = state.copy(askOpen = true)
    }

    fun closeAsk() {
        askWork?.cancel()
        askWork = null
        askPartial = ""
        state = state.copy(askOpen = false, asking = false)
    }

    fun onAskInput(text: String) {
        askInput = text
    }

    /** 输入框的发送键。App.kt 传的是方法引用，读当前 askInput 就不用每次重组都重建闭包。 */
    fun sendAsk() {
        ask(askInput)
    }

    fun ask(question: String) {
        val text = question.trim()
        if (text.isEmpty() || state.asking) return
        val plan = state.plan ?: return
        val brief = state.brief ?: return
        val content = state.content
        val history = state.askMessages.map { (if (it.fromUser) "user" else "assistant") to it.text }
        val stepMd = content?.blocks?.joinToString("\n\n") { it.md }.orEmpty()

        askInput = ""
        askPartial = ""
        state = state.copy(
            askMessages = state.askMessages + AskMessage(true, text),
            asking = true,
        )
        askWork?.cancel()
        askWork = viewModelScope.launch {
            try {
                val settings = store.current()
                val acc = StringBuilder()
                var lastPush = 0L
                generator.ask(
                    settings = settings,
                    system = Prompts.askSystem(Track.of(plan.kind)),
                    user = Prompts.askUser(plan, brief, stepMd, history, text),
                ) { delta ->
                    acc.append(delta)
                    val now = System.currentTimeMillis()
                    // 每个 token 都刷一次 UI 会卡；攒到 70ms 再推一次。
                    // 回调跑在 IO 线程，写回要回主线程。
                    if (now - lastPush > 70) {
                        lastPush = now
                        viewModelScope.launch { askPartial = acc.toString() }
                    }
                }
                askPartial = ""
                state = state.copy(
                    askMessages = state.askMessages + AskMessage(false, acc.toString().trim()),
                    asking = false,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                askPartial = ""
                state = state.copy(
                    asking = false,
                    askMessages = state.askMessages + AskMessage(false, "没答上来：${e.message ?: e::class.simpleName}"),
                )
            }
        }
    }

    fun toggleReading() {
        val next = !state.reading
        // 第一次进通读就停在正在做的那一步；之后沿用上次读到的地方。
        val at = if (next && state.readingAt < 0) state.progress.idx else state.readingAt
        state = state.copy(reading = next, readingAt = at)
        persist()
    }

    /** 通读滚到哪一节就记到哪一节。 */
    fun noteReadingAt(index: Int) {
        if (!state.reading) return
        val total = state.plan?.steps?.size ?: return
        if (total <= 0) return
        val at = index.coerceIn(0, total - 1)
        // 讲义没有作答，读到哪就是进度，三处（记录页 / 逐步 / 阅读器）共用一个数；
        // 做题课的通读位置单独记，不能因为翻了两页就把「做到第几步」推走。
        val moveCursor = state.isDoc && at != state.progress.idx
        if (at == state.readingAt && !moveCursor) return
        // 通读翻到哪一节就算读过哪一节：目录里这一节和整章才会变色
        val seen = if (state.isDoc && at !in state.passed) state.passed + at else state.passed
        state = state.copy(
            readingAt = at,
            progress = if (state.isDoc) Progress(idx = at) else state.progress,
            passed = seen,
        )
        persist()
    }

    fun openPlay() {
        val md = state.content?.blocks?.joinToString("\n\n") { it.md }.orEmpty()
        state = state.copy(screen = Screen.PLAY, playCode = LessonDoc.firstCode(md))
    }

    // ---------------------------------------------------------------- 复习

    /**
     * 把到期的错题串成一条队列。
     *
     * 之前「该复习 N 条」只是跳到最到期的那一步，看完还得自己退回记录页找下一条；
     * 真正要的是一条能一路走完的队。
     */
    fun startReview() {
        val now = System.currentTimeMillis()
        val due = state.records
            .flatMap { record -> record.mistakes.filter { Review.isDue(it, now) }.map { record to it } }
            .sortedBy { Review.dueAt(it.second) }
        // 还没到期的日子也得能进来：先过一遍没订正的。
        // 否则装上新版当天根本看不到这个页面，只能等明天。
        val pairs = due.ifEmpty {
            state.records
                .flatMap { record -> record.mistakes.filter { !it.fixed }.map { record to it } }
                .sortedByDescending { it.second.at }
        }
        if (pairs.isEmpty()) {
            toast("没有要复习的错题。")
            return
        }
        state = state.copy(
            screen = Screen.REVIEW,
            reviewReturn = state.screen,
            reviewQueue = pairs.map { (record, mistake) ->
                ReviewItem(
                    recordId = record.id,
                    course = record.headline,
                    step = mistake.step,
                    title = mistake.title,
                    prompt = mistake.prompt,
                    answer = mistake.answer,
                    input = mistake.input,
                    major = Category.majorOf(record.plan),
                    at = mistake.at,
                )
            },
            reviewIdx = 0,
            reviewRevealed = false,
            reviewKnown = 0,
            reviewLost = 0,
            reviewDone = false,
        )
    }

    fun revealReview() {
        if (state.reviewIdx >= 0 && !state.reviewDone) state = state.copy(reviewRevealed = true)
    }

    /** 记住了往后推一档，没记住打回一天后。两个结果都要写回记录。 */
    fun gradeReview(known: Boolean) {
        val item = state.reviewQueue.getOrNull(state.reviewIdx) ?: return
        state.records.firstOrNull { it.id == item.recordId }?.let { record ->
            val mistakes = record.mistakes.map { mistake ->
                if (mistake.step == item.step && mistake.at == item.at) {
                    if (known) Review.afterCorrect(mistake) else Review.afterWrong(mistake)
                } else {
                    mistake
                }
            }
            val updated = record.copy(mistakes = mistakes)
            state = state.copy(
                records = state.records.map { if (it.id == record.id) updated else it },
                mistakes = if (state.recordId == record.id) mistakes else state.mistakes,
            )
            viewModelScope.launch { lessons.save(updated) }
        }

        val knownCount = state.reviewKnown + if (known) 1 else 0
        val lostCount = state.reviewLost + if (known) 0 else 1
        val next = state.reviewIdx + 1
        state = if (next >= state.reviewQueue.size) {
            state.copy(reviewKnown = knownCount, reviewLost = lostCount, reviewDone = true, reviewRevealed = false)
        } else {
            state.copy(reviewKnown = knownCount, reviewLost = lostCount, reviewIdx = next, reviewRevealed = false)
        }
    }

    // ---------------------------------------------------------------- 记录

    fun refreshRecords() {
        viewModelScope.launch {
            val list = runCatching { lessons.all() }.getOrDefault(emptyList())
            state = state.copy(records = list)
            reportStoreIssues()
        }
    }

    fun openRecord(record: LessonRecord) {
        if (record.plan.steps.isEmpty()) {
            state = state.copy(error = "这条记录里没有步骤，可能已经损坏。")
            return
        }
        work?.cancel()
        switchLesson()
        endLoading()
        // 讲义型记录只存了原文，正文在打开时重新切一遍。
        // 顺手把目录也补上：老记录存的是没有层级的那一版 plan，目录会退化成一条平表。
        val doc = if (isDocPlan(record) &&
            (record.contents.isEmpty() || record.plan.outline.isEmpty())
        ) {
            runCatching { MdLesson.parse(record.source, record.headline, record.mark) }.getOrNull()
                ?.takeIf { it.plan.steps.isNotEmpty() }
        } else {
            null
        }
        val plan = (doc?.plan ?: record.plan).copy(tags = record.plan.tags)
        // 重新切过就用新切出来的正文：节号对不上旧的那一份，混着用会串页。
        val restored = doc?.contents ?: record.contents
        // 讲义只有「读到哪」这一个进度：旧记录里可能只存了 readingAt，
        // 取两者较大的，别让刚读的十几节退回去。
        val startIdx = (if (record.isDoc) maxOf(record.cursor, record.readingAt) else record.cursor)
            .coerceIn(0, maxOf(0, plan.steps.lastIndex))
        draft = ""
        state = state.copy(
            plan = plan,
            contents = restored,
            screen = Screen.LESSON,
            offline = record.offline,
            progress = Progress(idx = startIdx),
            feedback = null,
            notes = "",
            // 讲义即使标了「已读完」也直接回到正文；完结屏只对有问答的课程有意义。
            finished = if (record.isDoc) false else record.finished,
            reviewing = false,
            // 上次退出时停在通读，这次进来就还在通读，而且翻回读到的那一节。
            reading = record.reading,
            readingAt = record.readingAt,
            mark = record.mark,
            recordId = record.id,
            lessonReturn = lessonReturnOf(),
            solved = record.solved,
            wrongs = record.wrongs,
            mistakes = record.mistakes,
            waitingStep = -1,
            askOpen = false,
            asking = false,
            askMessages = emptyList(),
            passed = when {
                record.passed.isNotEmpty() -> record.passed.toSet()
                // 旧记录只有 cursor：走到第 N 步，就当前面都过了，不然一打开全是没答的。
                record.cursor > 0 ->
                    (0 until record.cursor.coerceAtMost(plan.steps.size)).toSet()
                else -> emptySet()
            },
        )
        askInput = ""
        askPartial = ""
        maybePromptTagInvite(record)
    }

    /**
     * 讲义记录的 plan / contents 都是从 source 解析出来的派生数据。
     *
     * 解析规则改过之后，旧记录还停在旧的分节上——用户打开看到的仍是那堆
     * 被代码注释切碎的碎节。所以结构变了就按新解析重建一次，进度和错题留着。
     * 结构没变则一个字都不动：用户手动改过的分类不能被覆盖掉。
     */
    private fun refreshDoc(record: LessonRecord, doc: MdLesson.Doc, raw: String): LessonRecord {
        if (doc.plan.steps.isEmpty()) return record
        val sameShape = record.plan.steps.size == doc.plan.steps.size &&
            record.plan.steps.map { it.title } == doc.plan.steps.map { it.title } &&
            record.plan.outline == doc.plan.outline
        if (sameShape) return record

        val keptPlan = doc.plan.copy(tags = record.plan.tags)
        val updated = record.copy(
            title = keptPlan.title,
            oneLine = keptPlan.oneLine,
            source = raw,
            plan = keptPlan,
            contents = doc.contents,
            mark = doc.mark,
            cursor = record.cursor.coerceIn(0, doc.plan.steps.lastIndex),
            passed = record.passed.filter { it < doc.plan.steps.size },
            updatedAt = System.currentTimeMillis(),
        )
        viewModelScope.launch {
            lessons.save(updated)
            refreshRecords()
        }
        return updated
    }

    private fun isDocPlan(record: LessonRecord): Boolean = record.isDoc

    /** 从错题本跳到某一课的具体一步。 */
    fun openAt(record: LessonRecord, step: Int) {
        openRecord(record)
        // 从错题点进来是要看那道题，不是接着读——记录里的通读位置留着，但这一趟先回单步。
        state = state.copy(reading = false)
        loadStep(step.coerceIn(0, maxOf(0, record.plan.steps.lastIndex)))
    }

    fun deleteRecord(id: String) {
        viewModelScope.launch {
            lessons.delete(id)
            refreshRecords()
            toast("已删除")
        }
    }

    fun clearRecords() {
        viewModelScope.launch {
            lessons.clear()
            state = state.copy(recordsFilter = "")
            refreshRecords()
        }
    }

    /** 删一条错题。只动错题本，不动这一课的进度和答题数。 */
    fun deleteMistake(recordId: String, mistake: Mistake) {
        val record = state.records.firstOrNull { it.id == recordId } ?: return
        val next = record.withoutMistake(mistake)
        if (next === record) return
        viewModelScope.launch {
            val evicted = lessons.save(next)
            reportStoreIssues(evicted)
            state = state.copy(records = state.records.map { if (it.id == next.id) next else it })
            toast("这条错题删了")
        }
    }

    fun clearMistakes() {
        val dirty = state.records.filter { it.mistakes.isNotEmpty() }
        if (dirty.isEmpty()) return
        viewModelScope.launch {
            var updated = state.records
            var evicted = 0
            dirty.forEach { record ->
                val next = record.withoutMistakes()
                evicted = maxOf(evicted, lessons.save(next))
                updated = updated.map { if (it.id == next.id) next else it }
            }
            reportStoreIssues(evicted)
            state = state.copy(records = updated)
            toast("错题本清空了")
        }
    }

    private fun saveRecord(record: LessonRecord) {
        viewModelScope.launch {
            val evicted = lessons.save(record)
            reportStoreIssues(evicted)
            state = state.copy(
                records = (state.records.filterNot { it.id == record.id } + record).sortedByDescending { it.updatedAt }
            )
        }
    }

    /**
     * 存储层出问题时说一次。
     *
     * 这三件事原来都是静默的：写盘失败、记录文件损坏、超出上限被淘汰。
     * 用户看到的现象分别是「白答了」「历史全没了」「最旧的一课不见了」，
     * 如果不说明，只会以为 App 有 bug。
     */
    private fun reportStoreIssues(evicted: Int = 0) {
        lessons.lastWriteError?.let { reason ->
            toast("记录没能写进磁盘：$reason")
            return
        }
        lessons.consumeQuarantine()?.let { name ->
            toast("上一次的记录文件读不出来，已备份为 $name")
            return
        }
        if (evicted > 0 && !evictWarned) {
            evictWarned = true
            toast("记录最多 ${LessonStore.MAX} 条，最旧的 $evicted 条已移出")
        }
    }

    /** 把当前状态写回记录。没有记录 id 时什么也不做（比如示例课刚进来的瞬间）。 */
    private fun persist(finished: Boolean = state.finished || state.reviewing) {
        val plan = state.plan ?: return
        val id = state.recordId
        if (id.isBlank()) return
        viewModelScope.launch {
            // state.records 可能落后于磁盘（读盘失败返回空表、60 条淘汰、刚删完还有未落盘的写）。
            // 凭空造新记录会把 source / uri / mark 清成默认值，讲义原文就丢了，所以先回磁盘找。
            val existing = state.records.firstOrNull { it.id == id }
                ?: lessons.find(id)
            // 讲义重开时 finished 被清掉，只为了让正文直接露出来；「已读完」这个事实不能跟着丢。
            val docFinished = state.isDoc && existing?.finished == true
            val record = (existing ?: LessonRecord(id = id, createdAt = System.currentTimeMillis())).copy(
                title = plan.title,
                oneLine = plan.oneLine,
                offline = state.offline,
                updatedAt = System.currentTimeMillis(),
                plan = plan,
                contents = if (state.isDoc) emptyMap() else state.contents,
                cursor = state.progress.idx,
                solved = state.solved,
                wrongs = state.wrongs,
                finished = finished || docFinished,
                mistakes = state.mistakes,
                passed = state.passed.sorted(),
                reading = state.reading,
                readingAt = state.readingAt,
            )
            val evicted = lessons.save(record)
            reportStoreIssues(evicted)
            state = state.copy(
                records = (state.records.filterNot { it.id == record.id } + record).sortedByDescending { it.updatedAt }
            )
        }
    }

    // ---------------------------------------------------------------- 接力

    fun relaySubmit(text: String) {
        if (text.isBlank()) {
            state = state.copy(error = "粘回来的内容是空的。")
            return
        }
        state = state.copy(error = null)
        if (!broker.submit(text)) {
            state = state.copy(error = "这一包已经收下了，等下一步再说。")
        }
    }

    fun relayCancel() {
        broker.cancel()
        // 只取消 gate 不会走到 fail()：CancellationException 是被重抛的，
        // endLoading() 于是永远不执行，全屏浮层就停在「正在读题」上一直数秒。
        work?.cancel()
        work = null
        endLoading()
        state = state.copy(error = "这一步取消了。可以重新点开始。")
    }

    // ---------------------------------------------------------------- 导出

    fun exportMarkdown(): File? {
        val plan = state.plan ?: return null
        val text = LessonDoc.markdown(plan, state.contents)
        return writeFile(safeName(plan.title) + ".md", text)
    }

    fun exportHtml(): File? {
        val plan = state.plan ?: return null
        // A4 版式：手机版（100×178mm）交给打印机会被缩到左上角，一页挤不了几行。
        val text = LessonDoc.html(plan, state.contents, mobile = false)
        return writeFile(safeName(plan.title) + ".html", text)
    }

    /** 当前这轮刷题的答题记录，整成一份 Markdown；没有打开的轮次时返回 null。 */
    fun quizRecordMarkdown(): String? {
        val s = activeSession() ?: return null
        return buildString {
            appendLine("# ${s.title.ifBlank { "刷题记录" }}")
            appendLine()
            appendLine("- 共 ${s.total} 题，已答 ${s.answered} 题，答对 ${s.correctCount} 题")
            appendLine("- 导出时间：${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())}")
            s.questions.forEachIndexed { i, q ->
                val rec = s.answerAt(i)
                appendLine()
                appendLine("## ${i + 1}. ${q.type.label}")
                appendLine()
                appendLine(q.stem)
                if (q.options.isNotEmpty()) {
                    appendLine()
                    q.options.forEach { appendLine("${it.key}. ${it.text}") }
                }
                appendLine()
                appendLine("- 我的答案：${rec?.response?.takeIf { it.isNotBlank() } ?: "未答"}")
                appendLine("- 正确答案：${q.answer}")
                if (rec != null) appendLine("- 结果：${if (rec.correct) "答对" else "答错"}")
                if (q.analysis.isNotBlank()) appendLine("- 解析：${q.analysis.trim().replace("\n", "  \n  ")}")
            }
        }
    }

    fun exportQuizRecord(): File? {
        val s = activeSession() ?: return null
        val text = quizRecordMarkdown() ?: return null
        return writeFile(safeName(s.title) + "_学习记录.md", text)
    }

    /** 只复制进度：题号、对错、作答；不把题干/选项/解析整份粘进去。 */
    fun quizProgressMarkdown(): String? {
        val s = activeSession() ?: return null
        val wrong = s.answered - s.correctCount
        return buildString {
            appendLine("# ${s.title.ifBlank { "刷题进度" }}")
            appendLine()
            if (s.finished) {
                appendLine("- 状态：本轮已完成（答对 ${s.correctCount} / ${s.total}）")
            } else {
                appendLine("- 状态：进行到第 ${s.index + 1} / ${s.total} 题")
            }
            appendLine("- 已答 ${s.answered} / ${s.total} 题，答对 ${s.correctCount} 题，答错 $wrong 题")
            appendLine("- 记录时间：${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())}")
            s.questions.forEachIndexed { i, q ->
                val rec = s.answerAt(i)
                val label = q.id.ifBlank { "第 ${i + 1} 题" }
                when {
                    rec == null -> appendLine("- $label：未答")
                    rec.correct -> appendLine("- $label：答对（我的答案 ${rec.response.ifBlank { "—" }}）")
                    else -> appendLine("- $label：答错（我的答案 ${rec.response.ifBlank { "—" }}，正确答案 ${answerLabel(q)}）")
                }
            }
        }
    }

    private fun answerLabel(q: QuizQuestion): String {
        if (q.type == com.voyarina.caliedu.core.QuizType.FILL) {
            val blanks = q.answerBlanks
            if (!blanks.isNullOrEmpty()) {
                return if (blanks.size > 1) blanks.mapIndexed { i, v -> "${i + 1}.$v" }.joinToString(" ")
                else blanks.first()
            }
        }
        return q.answer
    }

    private fun writeFile(name: String, text: String): File? {
        val dir = File(getApplication<Application>().cacheDir, "exports")
        return runCatching {
            dir.mkdirs()
            File(dir, name).apply { writeText(text, Charsets.UTF_8) }
        }.getOrElse { e ->
            // 原来返回 null 时调用方什么都不做，用户点了「导出」毫无反应。
            toast("导出失败：${e.message ?: "存储空间不足"}")
            null
        }
    }

    private fun safeName(raw: String): String {
        val cleaned = raw.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }.joinToString("")
        return cleaned.take(40).ifBlank { "lesson" }
    }

    // ---------------------------------------------------------------- 杂项

    fun dismissError() {
        state = state.copy(error = null)
    }

    fun toast(message: String) {
        state = state.copy(toast = message)
    }

    fun clearToast() {
        state = state.copy(toast = null)
    }

    fun cancel() {
        work?.cancel()
        gradeWork?.cancel()
        state = state.copy(grading = false)
        inflight.values.forEach { it.cancel() }
        inflight.clear()
        filling.values.forEach { it.cancel() }
        filling.clear()
        broker.cancel()
        endLoading()
        // 在课里取消（写某一步时），要留一个「重试」出口；
        // 否则正文区会一直转圈，因为没有任何协程还在补它。
        if (state.screen == Screen.LESSON && state.content == null) {
            state = state.copy(error = "这一步停下了。可以重试。")
        }
    }

    private fun beginLoading(label: String) {
        seconds = 0
        state = state.copy(loading = label, error = null)
        ticker?.cancel()
        ticker = viewModelScope.launch {
            while (isActive) {
                delay(1000)
                seconds += 1
            }
        }
    }

    private fun endLoading() {
        ticker?.cancel()
        ticker = null
        state = state.copy(loading = null)
    }

    private fun fail(e: Exception) {
        endLoading()
        val message = when (e) {
            is ChatException -> e.message ?: "请求失败"
            else -> e.message ?: e::class.simpleName ?: "未知错误"
        }
        state = state.copy(error = message)
    }
}
