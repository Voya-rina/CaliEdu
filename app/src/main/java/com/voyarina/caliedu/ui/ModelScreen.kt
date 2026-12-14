package com.voyarina.caliedu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voyarina.caliedu.data.ChannelMode
import com.voyarina.caliedu.data.LlmSettings
import com.voyarina.caliedu.llm.DayUsage
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay

private data class Preset(val name: String, val base: String, val model: String)

private val presets = listOf(
    Preset("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
    Preset("Kimi", "https://api.moonshot.cn/v1", "kimi-latest"),
    Preset("通义", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
    Preset("本机", "http://127.0.0.1:1234/v1", "local-model"),
)

/**
 * 设置页改成边改边存：停手 450ms 写一次，返回键再补一次，
 * 所以没有「保存」按钮。
 */
@Composable
fun ModelScreen(settings: LlmSettings, usage: DayUsage, onSave: (LlmSettings) -> Unit, onBack: () -> Unit) {
    val skin = LocalSkin.current
    var base by rememberSaveable { mutableStateOf(settings.baseUrl) }
    var model by rememberSaveable { mutableStateOf(settings.model) }
    // 直接把已存的 Key 填进来（密码框显示成点）。
    // 原来留空表示「不改」，于是「清除 Key」之后按返回又会把旧的写回去——
    // 用户以为清掉了，其实没有。
    var key by rememberSaveable { mutableStateOf(settings.apiKey) }
    var mode by rememberSaveable { mutableStateOf(settings.mode) }
    var grade by rememberSaveable { mutableStateOf(settings.autoGrade) }
    var runCode by rememberSaveable { mutableStateOf(settings.runCode) }

    fun snapshot() = LlmSettings(
        baseUrl = base.trim(),
        model = model.trim(),
        apiKey = key.trim(),
        mode = mode,
        autoGrade = grade,
        runCode = runCode,
    )

    LaunchedEffect(base, model, key, mode, grade, runCode) {
        val untouched = key.trim() == settings.apiKey &&
            base == settings.baseUrl &&
            model == settings.model &&
            mode == settings.mode &&
            grade == settings.autoGrade &&
            runCode == settings.runCode
        if (untouched) return@LaunchedEffect
        delay(450)
        onSave(snapshot())
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
            // 这个页面有三个输入框，没有它键盘会直接把「地址/模型/Key」压住。
            .imePadding()
            .padding(horizontal = 22.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        PageHeader("模型", onBack = {
            onSave(snapshot())
            onBack()
        })
        Text(
            "改动自动保存，不用点保存",
            fontSize = skin.fs(11.5f),
            color = skin.sub,
            modifier = Modifier.padding(start = 2.dp, top = 2.dp),
        )

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(16.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ModeCard(
                    mode = ChannelMode.DIRECT,
                    selected = mode == ChannelMode.DIRECT,
                    icon = Icons.Rounded.Cloud,
                    onClick = { mode = ChannelMode.DIRECT },
                    modifier = Modifier.weight(1f),
                )
                ModeCard(
                    mode = ChannelMode.RELAY,
                    selected = mode == ChannelMode.RELAY,
                    icon = Icons.Rounded.ContentCopy,
                    onClick = { mode = ChannelMode.RELAY },
                    modifier = Modifier.weight(1f),
                )
            }

            if (mode == ChannelMode.DIRECT) {
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { preset ->
                        Box(
                            Modifier
                                .background(skin.codeBg, RoundedCornerShape(6.dp))
                                .border(
                                    if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp,
                                    skin.line,
                                    RoundedCornerShape(6.dp),
                                )
                                .clickable {
                                    base = preset.base
                                    model = preset.model
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(preset.name, fontSize = skin.fs(12f), color = skin.accentDeep)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Field("地址", base) { base = it }
                Spacer(Modifier.height(12.dp))
                Field("模型", model) { model = it }
                Spacer(Modifier.height(12.dp))
                Field(
                    label = "Key",
                    value = key,
                    password = true,
                    placeholder = "sk-…",
                ) { key = it }

                Spacer(Modifier.height(10.dp))
                Text(
                    "Key 加密后存在这台手机上，不进云备份。",
                    fontSize = skin.fs(11.5f),
                    lineHeight = skin.fs(18f),
                    color = skin.sub,
                )
                if (key.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "清除已存的 Key",
                        fontSize = skin.fs(11.5f),
                        color = skin.wrong,
                        modifier = Modifier
                            .clickable {
                                key = ""
                                onSave(snapshot())
                            }
                            .padding(vertical = 2.dp),
                    )
                }
            } else {
                Spacer(Modifier.height(18.dp))
                RelayNotes(skin)
            }

            Spacer(Modifier.height(20.dp))
            ToggleRow(
                title = "自动批改",
                note = "开放题先本地比对，判不准时让模型复核一次",
                checked = grade,
                enabled = mode == ChannelMode.DIRECT,
                onChange = { grade = it },
            )
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                title = "本机执行 Python",
                note = "在手机上真跑一段代码对输出；只有装了引擎的安装包可用",
                checked = runCode,
                enabled = true,
                onChange = { runCode = it },
            )
            if (usage.requests > 0) {
                Spacer(Modifier.height(28.dp))
                UsageStrip(usage, skin)
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

/** 今日直连用量：usage 来自响应体，流式请求只知道次数。 */
@Composable
private fun UsageStrip(usage: DayUsage, skin: Skin) {
    val shape = RoundedCornerShape(skin.radiusCard)
    Row(
        Modifier
            .fillMaxWidth()
            .background(skin.surface, shape)
            .border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, skin.line, shape)
            .padding(15.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("今日用量", fontSize = skin.smallSize, fontWeight = FontWeight.Medium, color = skin.text)
        Text(
            "${usage.requests} 次 · 输入 ${formatTokens(usage.prompt)} · 输出 ${formatTokens(usage.completion)}",
            fontSize = skin.smallSize,
            color = skin.sub,
        )
    }
}

private fun formatTokens(n: Long): String = when {
    n >= 1_000_000 -> "%.1fM".format(n / 1_000_000.0)
    n >= 1_000 -> "%.1fk".format(n / 1_000.0)
    else -> n.toString()
}

/** 接力模式不需要任何 Key，这段把流程讲清楚就够。 */
@Composable
private fun RelayNotes(skin: Skin) {
    val shape = RoundedCornerShape(skin.radiusCard)
    Column(
        Modifier
            .fillMaxWidth()
            .background(skin.surface, shape)
            .border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, skin.line, shape)
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = skin.accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("不用填 Key，也不用联网", fontSize = skin.smallSize, fontWeight = FontWeight.Medium, color = skin.text)
        }
        listOf(
            "拆题时复制一次提示词。",
            "贴给任意模型（网页版也行），拿到 JSON。",
            "粘回来。拆题一次、写讲义一次，整节课就这两次。",
        ).forEachIndexed { index, line ->
            Row {
                Text(
                    "${index + 1}",
                    fontSize = skin.fs(11f),
                    color = skin.onAccent,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .background(skin.accent, RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
                Spacer(Modifier.width(9.dp))
                Text(line, fontSize = skin.smallSize, lineHeight = skin.fs(21f), color = skin.sub)
            }
        }
        Text(
            "地址和模型只在直连时用到，这里不需要填。",
            fontSize = skin.fs(11f),
            lineHeight = skin.fs(17f),
            color = skin.sub,
        )
    }
}

@Composable
private fun ModeCard(
    mode: ChannelMode,
    selected: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    Column(
        modifier
            .background(if (selected) skin.accentSoft else skin.surface, shape)
            .border(if (selected) 1.5.dp else 0.5.dp, if (selected) skin.accent else skin.line, shape)
            .clickable(onClick = onClick)
            .padding(13.dp)
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) skin.accent else skin.sub, modifier = Modifier.size(19.dp))
        Spacer(Modifier.height(8.dp))
        Text(
            mode.label,
            fontSize = skin.smallSize,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) skin.accentDeep else skin.text,
        )
        Text(mode.note, fontSize = skin.fs(11f), lineHeight = skin.fs(16f), color = skin.sub)
    }
}

@Composable
private fun ToggleRow(
    title: String,
    note: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val skin = LocalSkin.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = skin.smallSize, color = if (enabled) skin.text else skin.sub)
            Text(note, fontSize = skin.fs(11f), lineHeight = skin.fs(16f), color = skin.sub)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked && enabled,
            onCheckedChange = { if (enabled) onChange(it) },
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = skin.onAccent,
                checkedTrackColor = skin.accent,
                uncheckedThumbColor = skin.sub,
                uncheckedTrackColor = skin.codeBg,
            ),
        )
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    password: Boolean = false,
    placeholder: String = "",
    onChange: (String) -> Unit,
) {
    val skin = LocalSkin.current
    Column {
        Text(label, fontSize = skin.fs(11.5f), color = skin.sub)
        Spacer(Modifier.height(5.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .background(skin.codeBg, RoundedCornerShape(skin.radiusBlock))
                .border(
                    if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp,
                    skin.line,
                    RoundedCornerShape(skin.radiusBlock),
                )
                .padding(horizontal = 13.dp, vertical = 12.dp)
        ) {
            if (value.isEmpty() && placeholder.isNotEmpty()) {
                Text(placeholder, fontSize = skin.smallSize, color = skin.sub)
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(fontSize = skin.smallSize, color = skin.text),
                cursorBrush = SolidColor(skin.accent),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
