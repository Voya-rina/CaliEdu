package com.voyarina.caliedu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.voyarina.caliedu.data.AutoNext
import kotlin.math.roundToLong

/** 设置 → 阅读器与答题器：把 md 阅读器和答题器各自的开关集中在一处。 */
@Composable
fun ReaderSettingsScreen(
    readingBar: Boolean,
    quizBar: Boolean,
    autoNextMs: Long,
    onReadingBar: (Boolean) -> Unit,
    onQuizBar: (Boolean) -> Unit,
    onAutoNext: (Long) -> Unit,
    onBack: () -> Unit,
) {
    val skin = LocalSkin.current
    Column(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
            .padding(horizontal = 22.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        PageHeader("阅读器与答题器", onBack)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(20.dp))
            Group("阅读器")
            ToggleRow(
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                title = "顶栏显示通读开关",
                checked = readingBar,
                onToggle = onReadingBar,
            )

            Spacer(Modifier.height(20.dp))
            Group("答题器")
            ToggleRow(
                icon = Icons.Rounded.ViewAgenda,
                title = "顶栏显示速读开关",
                checked = quizBar,
                onToggle = onQuizBar,
            )
            Spacer(Modifier.height(8.dp))
            AutoNextCard(value = autoNextMs, onPick = onAutoNext)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun AutoNextCard(value: Long, onPick: (Long) -> Unit) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    Column(
        Modifier
            .fillMaxWidth()
            .background(skin.surface, shape)
            .then(if (skin.style == UiStyle.MIUI) Modifier else Modifier.border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, skin.line, shape))
            .padding(horizontal = 15.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Timer,
                contentDescription = null,
                tint = skin.accent,
                modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(13.dp))
            Text("答对后自动跳转", fontSize = skin.bodySize, color = skin.text, modifier = Modifier.weight(1f))
            Text(AutoNext.label(value), fontSize = skin.fs(12.5f), color = skin.sub)
        }
        Spacer(Modifier.height(10.dp))
        AutoNextPicker(value = value, onPick = onPick)
    }
}

/**
 * 「答对后自动跳转」的档位：预设之外开一个输入框让用户填秒数。
 * 两处设置面板共用同一套，免得自定义逻辑各写一遍。
 */
@Composable
internal fun AutoNextPicker(value: Long, onPick: (Long) -> Unit) {
    val skin = LocalSkin.current
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }

    SegmentedRow(
        options = AutoNext.OPTIONS.map { it.second },
        selected = AutoNext.indexOf(value),
        pill = true,
        onSelect = { index ->
            val ms = AutoNext.OPTIONS[index].first
            if (ms == AutoNext.CUSTOM) {
                draft = if (AutoNext.isPreset(value)) "" else AutoNext.secondsText(value)
                hint = null
                editing = true
            } else {
                onPick(ms)
            }
        },
    )

    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            containerColor = skin.surface,
            shape = RoundedCornerShape(skin.radiusCard),
            title = {
                Text("自定义跳转时间", fontSize = skin.fs(15.5f), fontWeight = FontWeight.Medium, color = skin.text)
            },
            text = {
                Column {
                    Text("输入秒数（0.1–60），最多两位小数", fontSize = skin.fs(12f), color = skin.sub)
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(skin.codeBg, RoundedCornerShape(skin.radiusChoice))
                            .border(0.5.dp, skin.line, RoundedCornerShape(skin.radiusChoice))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicTextField(
                                value = draft,
                                onValueChange = { input ->
                                    draft = sanitizeDecimal(input)
                                    hint = null
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                textStyle = TextStyle(fontSize = skin.bodySize, color = skin.text),
                                modifier = Modifier.weight(1f),
                            )
                            Text("秒", fontSize = skin.smallSize, color = skin.sub)
                        }
                    }
                    hint?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, fontSize = skin.fs(11.5f), color = skin.wrong)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val seconds = draft.toDoubleOrNull()
                    val ms = seconds?.let { (it * 1000.0).roundToLong() }
                    when {
                        ms == null || ms <= 0L -> hint = "请输入 0.1–60 之间的秒数"
                        ms !in AutoNext.MIN_CUSTOM_MS..AutoNext.MAX_CUSTOM_MS -> hint = "时间要在 0.1–60 秒之间"
                        else -> {
                            onPick(ms)
                            editing = false
                        }
                    }
                }) { Text("确定", color = skin.accentDeep) }
            },
            dismissButton = {
                TextButton(onClick = { editing = false }) { Text("取消", color = skin.sub) }
            },
        )
    }
}

/** 底部面板里的开关行，和设置页的 ToggleRow 同一套配色。 */
@Composable
internal fun SheetToggleRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    val skin = LocalSkin.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onToggle(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = skin.smallSize, color = skin.text, modifier = Modifier.weight(1f))
        SkinSwitch(checked = checked, onCheckedChange = onToggle)
    }
}

/** 底部面板里的「答对后自动跳转」：一行标题 + 一排时长档位。 */
@Composable
internal fun SheetAutoNextRow(value: Long, onPick: (Long) -> Unit) {
    val skin = LocalSkin.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("答对后自动跳转", fontSize = skin.smallSize, color = skin.text, modifier = Modifier.weight(1f))
        Text(AutoNext.label(value), fontSize = skin.fs(12f), color = skin.accentDeep)
    }
    Spacer(Modifier.height(8.dp))
    AutoNextPicker(value = value, onPick = onPick)
}

/** 只留数字和一个小数点，小数最多两位。 */
private fun sanitizeDecimal(input: String): String {
    var dot = false
    var decimals = 0
    val out = StringBuilder()
    for (ch in input) {
        when {
            ch.isDigit() -> {
                if (dot && decimals >= 2) continue
                out.append(ch)
                if (dot) decimals++
            }
            ch == '.' && !dot -> {
                dot = true
                out.append(ch)
            }
        }
    }
    return out.toString()
}
