package com.voyarina.caliedu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voyarina.caliedu.core.Subject

/**
 * 改分类。标签全部由用户自己创建，不提供预设；分类只影响整理和筛选，不动进度和错题。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CategoryPickerDialog(
    current: String,
    existing: List<String> = emptyList(),
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val skin = LocalSkin.current
    var creating by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val custom = remember(existing) {
        existing.map { it.trim() }.filter { it.isNotEmpty() && it !in Subject.ALL }.distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = skin.surface,
        shape = RoundedCornerShape(skin.radiusCard),
        title = {
            Column {
                Text("归类", fontSize = skin.fs(15.5f), fontWeight = FontWeight.Medium, color = skin.text)
                Spacer(Modifier.height(3.dp))
                Text(
                    "当前：$current",
                    fontSize = skin.fs(11f),
                    color = skin.sub,
                )
            }
        },
        text = {
            Column {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    custom.forEach { name ->
                        val active = name == current
                        TagOption(name, activeTone = active) { onPick(name) }
                    }
                    TagOption("＋ 自己创建", activeTone = creating) {
                        creating = !creating
                    }
                }
                if (creating) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(skin.codeBg, RoundedCornerShape(skin.radiusChoice))
                            .border(0.5.dp, skin.line, RoundedCornerShape(skin.radiusChoice))
                            .padding(horizontal = 10.dp, vertical = 9.dp)
                    ) {
                        if (text.isEmpty()) {
                            Text("输入标签名称", fontSize = skin.smallSize, color = skin.sub)
                        }
                        BasicTextField(
                            value = text,
                            onValueChange = { text = it.take(16) },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = skin.smallSize, color = skin.text),
                            cursorBrush = SolidColor(skin.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerButton("取消", primary = false, enabled = true, onClick = onDismiss)
                if (creating) {
                    val name = text.trim()
                    PickerButton("创建", primary = true, enabled = name.isNotEmpty(), onClick = {
                        if (name.isNotEmpty()) onPick(name)
                    })
                }
            }
        },
    )
}

@Composable
private fun TagOption(label: String, activeTone: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Text(
        label,
        fontSize = skin.fs(12f),
        color = if (activeTone) skin.onAccent else skin.text,
        modifier = Modifier
            .clip(RoundedCornerShape(100.dp))
            .background(if (activeTone) skin.accent else skin.codeBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
    )
}

@Composable
private fun PickerButton(label: String, primary: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Box(
        Modifier
            .height(skin.ui(36f))
            .clip(RoundedCornerShape(100.dp))
            .background(if (primary && enabled) skin.accent else skin.codeBg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = skin.fs(12.5f),
            fontWeight = FontWeight.Medium,
            color = if (primary && enabled) skin.onAccent else if (enabled) skin.text else skin.line,
        )
    }
}
