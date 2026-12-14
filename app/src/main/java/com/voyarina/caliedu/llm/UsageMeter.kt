package com.voyarina.caliedu.llm

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/** 当日用量：次数、输入、输出。持久化归 SettingsStore，这里只管加和清。 */
data class DayUsage(
    val day: String = "",
    val requests: Long = 0,
    val prompt: Long = 0,
    val completion: Long = 0,
) {
    val total: Long get() = prompt + completion
}

/**
 * 进程内累计的 token 用量。直连模型的 usage 字段在这里汇总；
 * 接力模式没有网络请求，不计。跨进程的存档由 AppViewModel 往 DataStore 写。
 */
object UsageMeter {

    private val _today = MutableStateFlow(DayUsage())
    val today: StateFlow<DayUsage> = _today.asStateFlow()

    /** 启动时把 DataStore 里存档灌进来；只认今天的，过期存档直接作废。 */
    fun init(saved: DayUsage) {
        if (_today.value.day.isNotEmpty()) return
        _today.value = if (saved.day == todayKey()) saved else DayUsage(day = todayKey())
    }

    fun add(promptTokens: Long, completionTokens: Long) {
        val key = todayKey()
        _today.value = if (_today.value.day == key) {
            _today.value.copy(requests = _today.value.requests + 1, prompt = _today.value.prompt + promptTokens, completion = _today.value.completion + completionTokens)
        } else {
            DayUsage(day = key, requests = 1, prompt = promptTokens, completion = completionTokens)
        }
    }

    private fun todayKey(): String = LocalDate.now().toString()
}
