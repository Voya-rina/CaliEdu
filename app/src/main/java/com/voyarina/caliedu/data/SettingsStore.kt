package com.voyarina.caliedu.data
import androidx.compose.runtime.Immutable

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.voyarina.caliedu.QuizSession
import com.voyarina.caliedu.llm.DayUsage
import com.voyarina.caliedu.ui.UiStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/** 模型怎么接：直连（填 Key）或手动接力（复制提示词、粘回 JSON）。 */
enum class ChannelMode(val key: String, val label: String, val note: String) {
    DIRECT("direct", "直连", "填 Key，App 自己发请求"),
    RELAY("relay", "手动接力", "复制提示词到任意模型，把 JSON 粘回来"),
    ;

    companion object {
        fun of(key: String?): ChannelMode = entries.firstOrNull { it.key == key } ?: DIRECT
    }
}

/** 底栏（Dock）上可以摆的栏目。顺序和显隐由用户在设置里调。 */
enum class DockItem(val key: String, val label: String) {
    RECORDS("records", "记录"),
    READING("reading", "阅读"),
    QUIZ("quiz", "答题"),
    SETTINGS("settings", "设置"),
    ;

    companion object {
        val DEFAULT_ORDER: List<String> = entries.map { it.key }

        fun of(key: String?): DockItem? = entries.firstOrNull { it.key == key?.trim() }

        /** 补全没记录的、去重，老存档里只有一部分也能拼出完整顺序。 */
        fun normalize(raw: List<String>): List<String> {
            val seen = raw.mapNotNull { of(it)?.key }.distinct()
            return seen + DEFAULT_ORDER.filterNot { it in seen }
        }
    }
}

/** 深浅色：跟随系统 / 固定浅 / 固定深。 */
enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色"),
    ;

    companion object {
        fun of(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
        fun next(mode: ThemeMode): ThemeMode = entries[(mode.ordinal + 1) % entries.size]
    }
}

@Immutable
data class LlmSettings(
    val baseUrl: String = "https://api.deepseek.com/v1",
    val apiKey: String = "",
    val model: String = "deepseek-chat",
    val mode: ChannelMode = ChannelMode.DIRECT,
    val autoGrade: Boolean = true,
    val runCode: Boolean = false,
) {
    val configured: Boolean get() = baseUrl.isNotBlank() && model.isNotBlank() && apiKey.isNotBlank()

    /** 这一课能不能真的调模型（直连要 Key，接力只要有手）。 */
    val canTalk: Boolean get() = mode == ChannelMode.RELAY || configured

    /** 能不能用它批改开放题——接力模式下每判一题都要人工转一趟，不值得。 */
    val canGrade: Boolean get() = canTalk && autoGrade && mode == ChannelMode.DIRECT
}

/**
 * 字号档位：90%~130%，每档 5%。
 *
 * 刻度全用整数百分比算：`(1.3f - 0.9f) / 0.05f` 在浮点里是 7.999…，
 * 取整会掉成 7，档位就变成每格 5.7%——110% 这一档直接被跳过。
 */
object TextScale {
    const val MIN_PERCENT = 90
    const val MAX_PERCENT = 130
    const val STEP_PERCENT = 5

    const val MIN = MIN_PERCENT / 100f
    const val MAX = MAX_PERCENT / 100f

    /** Slider 的 steps 是「两端之间还能停几个点」：(130-90)/5 档去掉两头。 */
    val STEPS: Int = (MAX_PERCENT - MIN_PERCENT) / STEP_PERCENT - 1

    fun clamp(scale: Float): Float = scale.coerceIn(MIN, MAX)

    /** 对齐到最近的 5%：滑块和读数是同一个数，不会出现 103%。 */
    fun snap(scale: Float): Float {
        val percent = (percent(clamp(scale)) + STEP_PERCENT / 2f) / STEP_PERCENT
        return clamp(percent.toInt() * STEP_PERCENT / 100f)
    }

    fun percent(scale: Float): Int = (scale * 100).roundToInt()

    fun label(scale: Float): String = "${percent(scale)}%"
}

/**
 * 首页「最近」的档位：按条数或按时间，二选一。
 * 条数档的 hours 为 0，时间档的 count 为 0，筛选时只认非零的那个。
 */
object RecentLimit {
    data class Option(val key: String, val label: String, val count: Int = 0, val hours: Int = 0)

    val OPTIONS = listOf(
        Option("count3", "3 条", count = 3),
        Option("count5", "5 条", count = 5),
        Option("count10", "10 条", count = 10),
        Option("count20", "20 条", count = 20),
        Option("time24", "24 小时", hours = 24),
        Option("time48", "48 小时", hours = 48),
        Option("time168", "7 天", hours = 168),
    )

    const val DEFAULT = "count3"

    fun of(key: String?): Option = OPTIONS.firstOrNull { it.key == key } ?: OPTIONS.first()

    fun label(key: String?): String = of(key).label
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** 答对后自动翻到下一题的等待时长；0 表示不自动翻。 */
object AutoNext {
    /** 档位里的自定义标记。真正存下来的是秒数换算的毫秒，不会存这个哨兵。 */
    const val CUSTOM = -1L
    /** 支持到 0.1 秒：输入框允许两位小数，不能输 0.5 秒却被悄悄打回默认 2 秒。 */
    const val MIN_CUSTOM_MS = 100L
    const val MAX_CUSTOM_MS = 60000L

    val OPTIONS: List<Pair<Long, String>> = listOf(
        0L to "关闭",
        1000L to "1 秒",
        2000L to "2 秒",
        CUSTOM to "自定义",
    )
    const val DEFAULT = 2000L

    /** 预设档原样返回；自定义毫秒落在范围内也保留，越界或哨兵退回默认。 */
    fun of(ms: Long): Long = when (ms) {
        0L, 1000L, 2000L -> ms
        in MIN_CUSTOM_MS..MAX_CUSTOM_MS -> ms
        else -> DEFAULT
    }

    fun isPreset(ms: Long): Boolean = ms == 0L || ms == 1000L || ms == 2000L

    /** 毫秒转秒的显示文本：整数不带小数点，小数最多两位并去掉尾随 0。 */
    fun secondsText(ms: Long): String {
        val s = ms / 1000.0
        if (s == s.toLong().toDouble()) return s.toLong().toString()
        val whole = ms / 1000
        val frac = ((ms % 1000) + 1000) % 1000
        val fracText = frac.toString().padStart(3, '0').trimEnd('0')
        return "$whole.$fracText"
    }

    fun label(ms: Long): String =
        OPTIONS.firstOrNull { it.first != CUSTOM && it.first == ms }?.second
            ?: "${secondsText(ms)} 秒"

    fun indexOf(ms: Long): Int = OPTIONS.indexOfFirst { it.first != CUSTOM && it.first == ms }.let {
        if (it >= 0) it else OPTIONS.lastIndex
    }
}

class SettingsStore(private val context: Context) {

    private val keyBase = stringPreferencesKey("base_url")
    private val keyModel = stringPreferencesKey("model")
    private val keyApi = stringPreferencesKey("api_key")
    private val keyStyle = stringPreferencesKey("ui_style")
    private val keyMode = stringPreferencesKey("channel_mode")
    private val keyGrade = booleanPreferencesKey("auto_grade")
    private val keyRun = booleanPreferencesKey("run_code")
    private val keyTheme = stringPreferencesKey("theme_mode")
    private val keyScale = floatPreferencesKey("text_scale")
    private val keyLibrary = stringPreferencesKey("pdf_library")
    private val keyQuizLibrary = stringPreferencesKey("quiz_library")
    private val keyWrongBook = stringPreferencesKey("quiz_wrong_book")
    private val keyReadingBar = booleanPreferencesKey("reading_toggle_bar")
    private val keyStats = booleanPreferencesKey("records_stats")
    private val keyRecentRule = stringPreferencesKey("recent_rule")
    private val keyDockOrder = stringPreferencesKey("dock_order")
    private val keyDockHidden = stringSetPreferencesKey("dock_hidden")
    private val keyQuizBar = booleanPreferencesKey("quiz_bar_toggle")
    private val keyAutoNext = longPreferencesKey("quiz_auto_next_ms")
    private val keyQuizSessions = stringPreferencesKey("quiz_sessions")
    private val keyMonetSeed = stringPreferencesKey("monet_seed")
    private val keyMonetStyle = stringPreferencesKey("monet_style")

    /** 解一次密要进 Keystore，而 DataStore 每次改风格/字号都会重新发一遍，缓存住省这趟。 */
    private var sealed: String? = null
    private var plain: String = ""

    private fun reveal(stored: String): String {
        if (stored == sealed) return plain
        val opened = SecretBox.open(stored)
        sealed = stored
        plain = opened
        return opened
    }

    val flow: Flow<LlmSettings> = context.dataStore.data.map { p ->
        val base = LlmSettings()
        LlmSettings(
            baseUrl = p[keyBase] ?: base.baseUrl,
            apiKey = reveal(p[keyApi] ?: ""),
            model = p[keyModel] ?: base.model,
            mode = ChannelMode.of(p[keyMode]),
            autoGrade = p[keyGrade] ?: true,
            runCode = p[keyRun] ?: false,
        )
    }

    val styleFlow: Flow<UiStyle> = context.dataStore.data.map { p -> UiStyle.of(p[keyStyle]) }

    val themeFlow: Flow<ThemeMode> = context.dataStore.data.map { p -> ThemeMode.of(p[keyTheme]) }

    /** 应用内 Material You 的自定义种子色；没设置过为 null，用默认紫。 */
    val monetSeedFlow: Flow<Int?> = context.dataStore.data.map { p -> Monet.parseHex(p[keyMonetSeed].orEmpty()) }

    val monetStyleFlow: Flow<String> = context.dataStore.data.map { p -> Monet.normalizeStyle(p[keyMonetStyle]) }

    val scaleFlow: Flow<Float> = context.dataStore.data.map { p -> TextScale.snap(p[keyScale] ?: 1f) }

    val readingBarFlow: Flow<Boolean> = context.dataStore.data.map { p -> p[keyReadingBar] ?: false }

    val statsFlow: Flow<Boolean> = context.dataStore.data.map { p -> p[keyStats] ?: true }

    val dockFlow: Flow<Pair<List<String>, Set<String>>> = context.dataStore.data.map { p ->
        val order = DockItem.normalize(p[keyDockOrder].orEmpty().split(',').filter { it.isNotBlank() })
        // 设置页是进入本页的入口，永不隐藏；旧存档里若藏过设置，这里读时纠正回来
        val hidden = (p[keyDockHidden] ?: emptySet())
            .mapNotNull { DockItem.of(it)?.key }
            .toSet() - DockItem.SETTINGS.key
        order to hidden
    }

    val recentRuleFlow: Flow<String> =
        context.dataStore.data.map { p -> RecentLimit.of(p[keyRecentRule]).key }

    val libraryFlow: Flow<PdfLibrary> = context.dataStore.data.map { p ->
        val raw = p[keyLibrary]
        if (raw.isNullOrBlank()) PdfLibrary() else runCatching {
            Json { ignoreUnknownKeys = true }.decodeFromString<PdfLibrary>(raw)
        }.getOrDefault(PdfLibrary())
    }

    val quizLibraryFlow: Flow<QuizLibrary> = context.dataStore.data.map { p ->
        val raw = p[keyQuizLibrary]
        if (raw.isNullOrBlank()) QuizLibrary() else runCatching {
            Json { ignoreUnknownKeys = true }.decodeFromString<QuizLibrary>(raw)
        }.getOrDefault(QuizLibrary())
    }

    val wrongBookFlow: Flow<WrongBook> = context.dataStore.data.map { p ->
        val raw = p[keyWrongBook]
        if (raw.isNullOrBlank()) WrongBook() else runCatching {
            Json { ignoreUnknownKeys = true }.decodeFromString<WrongBook>(raw)
        }.getOrDefault(WrongBook())
    }

    /** 答题器顶栏是否直接放速读开关；默认显示。 */
    val quizBarFlow: Flow<Boolean> = context.dataStore.data.map { p -> p[keyQuizBar] ?: true }

    val autoNextFlow: Flow<Long> = context.dataStore.data.map { p -> AutoNext.of(p[keyAutoNext] ?: AutoNext.DEFAULT) }

    /** 没做完的刷题轮次：重启后接回进度（题号、已答、答案都在里面）。 */
    val quizSessionsFlow: Flow<List<QuizSession>> = context.dataStore.data.map { p ->
        val raw = p[keyQuizSessions]
        if (raw.isNullOrBlank()) emptyList() else runCatching {
            Json { ignoreUnknownKeys = true }.decodeFromString<List<QuizSession>>(raw)
        }.getOrDefault(emptyList())
    }

    suspend fun current(): LlmSettings = flow.first()

    suspend fun currentStyle(): UiStyle = styleFlow.first()

    suspend fun save(settings: LlmSettings) {
        // 加密走 IO：首次生成 Keystore 密钥可能要几十毫秒，别卡在界面上。
        val sealedKey = withContext(Dispatchers.IO) { SecretBox.seal(settings.apiKey.trim()) }
        context.dataStore.edit { p ->
            p[keyBase] = settings.baseUrl.trim()
            p[keyModel] = settings.model.trim()
            p[keyApi] = sealedKey
            p[keyMode] = settings.mode.key
            p[keyGrade] = settings.autoGrade
            p[keyRun] = settings.runCode
        }
    }

    suspend fun saveStyle(style: UiStyle) {
        context.dataStore.edit { p -> p[keyStyle] = style.key }
    }

    suspend fun saveTheme(mode: ThemeMode) {
        context.dataStore.edit { p -> p[keyTheme] = mode.key }
    }

    suspend fun saveMonet(seed: Int, style: String) {
        context.dataStore.edit { p ->
            p[keyMonetSeed] = Monet.hex(seed)
            p[keyMonetStyle] = Monet.normalizeStyle(style)
        }
    }

    suspend fun clearMonet() {
        context.dataStore.edit { p ->
            p.remove(keyMonetSeed)
            p.remove(keyMonetStyle)
        }
    }

    suspend fun saveScale(scale: Float) {
        context.dataStore.edit { p -> p[keyScale] = scale }
    }

    suspend fun saveReadingBar(on: Boolean) {
        context.dataStore.edit { p -> p[keyReadingBar] = on }
    }

    suspend fun saveStats(on: Boolean) {
        context.dataStore.edit { p -> p[keyStats] = on }
    }

    suspend fun saveDock(order: List<String>, hidden: Set<String>) {
        context.dataStore.edit { p ->
            p[keyDockOrder] = order.joinToString(",")
            p[keyDockHidden] = hidden
        }
    }

    suspend fun saveRecentRule(key: String) {
        val rule = RecentLimit.of(key).key
        context.dataStore.edit { p -> p[keyRecentRule] = rule }
    }

    suspend fun saveLibrary(library: PdfLibrary) {
        context.dataStore.edit { p -> p[keyLibrary] = Json.encodeToString(library) }
    }

    suspend fun saveQuizLibrary(library: QuizLibrary) {
        context.dataStore.edit { p -> p[keyQuizLibrary] = Json.encodeToString(library) }
    }

    suspend fun saveWrongBook(book: WrongBook) {
        context.dataStore.edit { p -> p[keyWrongBook] = Json.encodeToString(book) }
    }

    suspend fun saveQuizBar(on: Boolean) {
        context.dataStore.edit { p -> p[keyQuizBar] = on }
    }

    suspend fun saveAutoNext(ms: Long) {
        context.dataStore.edit { p -> p[keyAutoNext] = AutoNext.of(ms) }
    }

    suspend fun saveQuizSessions(sessions: List<QuizSession>) {
        // 做完的轮次也要留（重进同一份题库先看结算）；保留数量由调用方控制。
        context.dataStore.edit { p -> p[keyQuizSessions] = Json.encodeToString(sessions) }
    }

    private val keyUsageDay = stringPreferencesKey("usage_day")
    private val keyUsageReq = longPreferencesKey("usage_requests")
    private val keyUsageIn = longPreferencesKey("usage_prompt")
    private val keyUsageOut = longPreferencesKey("usage_completion")

    val usageFlow: Flow<DayUsage> = context.dataStore.data.map { p ->
        DayUsage(
            day = p[keyUsageDay] ?: "",
            requests = p[keyUsageReq] ?: 0L,
            prompt = p[keyUsageIn] ?: 0L,
            completion = p[keyUsageOut] ?: 0L,
        )
    }

    suspend fun saveUsage(usage: DayUsage) {
        context.dataStore.edit { p ->
            p[keyUsageDay] = usage.day
            p[keyUsageReq] = usage.requests
            p[keyUsageIn] = usage.prompt
            p[keyUsageOut] = usage.completion
        }
    }
}
