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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.voyarina.caliedu.core.runner.PyRunner
import kotlinx.coroutines.launch

private data class TermLine(val code: String, val output: String, val ok: Boolean, val busy: Boolean = false)

/** Python 交互终端：一行一执行，变量和 import 留在会话里。 */
@Composable
fun TerminalScreen(onBack: () -> Unit) {
    val skin = LocalSkin.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val available = remember { PyRunner.available(context) }
    val reason = remember { if (available) "" else PyRunner.reason() }

    var lines by rememberSaveable(
        stateSaver = listSaver<List<TermLine>, List<String>>(
            save = { rows -> rows.map { listOf(it.code, it.output, it.ok.toString(), it.busy.toString()) } },
            restore = { rows -> rows.map { TermLine(it[0], it[1], it[2].toBoolean(), it[3].toBoolean()) } },
        )
    ) { mutableStateOf(listOf<TermLine>()) }
    var input by rememberSaveable { mutableStateOf("") }
    var running by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.animateScrollToItem(lines.size - 1)
    }

    val submit: () -> Unit = {
        val code = input
        if (running || code.isBlank()) {
            if (code.isBlank()) input = ""
        } else {
            input = ""
            running = true
            val index = lines.size
            lines = lines + TermLine(code, "", true, busy = true)
            scope.launch {
                val r = PyRunner.repl(context, code)
                lines = lines.toMutableList().also { it[index] = TermLine(code, r.output, r.ok) }
                running = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
            .imePadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 16.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(42.dp).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = skin.accent,
                    modifier = Modifier.size(21.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text("终端", fontSize = skin.smallSize, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, color = skin.text)
                Text(
                    if (available) "Python · 会话保留变量" else "执行器未启用",
                    fontSize = skin.fs(11.5f),
                    color = skin.sub,
                )
            }
            Box(
                Modifier
                    .size(34.dp)
                    .clickable(enabled = lines.isNotEmpty()) {
                        scope.launch { PyRunner.clearSession(context) }
                        lines = emptyList()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "清屏",
                    tint = if (lines.isNotEmpty()) skin.sub else skin.line,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (!available) {
            Text(
                reason + "。这个安装包没有把 Python 编进去，装了带引擎的版本才能用。",
                fontSize = skin.smallSize,
                color = skin.sub,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        } else if (lines.isEmpty()) {
            Text(
                "输入一行 Python，回车执行；变量会一直留着。暂不支持 input()。",
                fontSize = skin.smallSize,
                color = skin.sub,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(lines, key = { it.code + it.output }) { line ->
                Column {
                    Text(
                        ">>> ${line.code}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = skin.fs(12f),
                        color = skin.accentDeep,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        when {
                            line.busy -> "执行中…"
                            line.output.isBlank() -> if (line.ok) "（无输出）" else "（出错，无输出）"
                            else -> line.output
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = skin.fs(12f),
                        lineHeight = skin.fs(19f),
                        color = if (line.ok) skin.text else skin.wrong,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .background(skin.codeBg, RoundedCornerShape(skin.radiusCard))
                .skinBorder(skin, skin.line, RoundedCornerShape(skin.radiusCard))
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(">>>", fontFamily = FontFamily.Monospace, fontSize = skin.fs(12f), color = skin.accent)
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                value = input,
                onValueChange = { input = it },
                enabled = available && !running,
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = skin.fs(12f),
                    color = skin.text,
                ),
                cursorBrush = SolidColor(skin.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, keyboardType = KeyboardType.Text),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
            )
        }
    }
}
