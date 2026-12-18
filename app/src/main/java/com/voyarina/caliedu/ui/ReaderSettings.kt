package com.voyarina.caliedu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.voyarina.caliedu.data.AutoNext

/** 设置 → 阅读器与答题器：把 md 阅读器和答题器各自的开关集中在一处。 */
@Composable
fun ReaderSettingsScreen(
    scale: Float,
    readingBar: Boolean,
    quizBar: Boolean,
    autoNextMs: Long,
    onScale: (Float) -> Unit,
    onScaleCommit: () -> Unit,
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
            Spacer(Modifier.height(14.dp))
            Group("字号")
            ScaleCard(scale = scale, onChange = onScale, onCommit = onScaleCommit)

            Spacer(Modifier.height(20.dp))
            Group("md 阅读器")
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
            .border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, skin.line, shape)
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
        SegmentedRow(
            options = AutoNext.OPTIONS.map { it.second },
            selected = AutoNext.indexOf(value),
            onSelect = { onPick(AutoNext.OPTIONS[it].first) },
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
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = skin.onAccent,
                checkedTrackColor = skin.accent,
                uncheckedThumbColor = skin.sub,
                uncheckedTrackColor = skin.codeBg,
            ),
        )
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
    SegmentedRow(
        options = AutoNext.OPTIONS.map { it.second },
        selected = AutoNext.indexOf(value),
        onSelect = { onPick(AutoNext.OPTIONS[it].first) },
    )
}
