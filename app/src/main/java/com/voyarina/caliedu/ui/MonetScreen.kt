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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.voyarina.caliedu.data.Monet

/**
 * Monet 取色：选种子色 + 色调风格，只改 CaliEdu 自己的 Material You 皮肤，选了立即生效并自动保存。
 */
@Composable
fun MonetScreen(
    seed: Int?,
    style: String,
    dark: Boolean,
    onPick: (Int, String) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    val skin = LocalSkin.current
    val activeSeed = seed ?: Monet.DEFAULT_SEED
    val activeStyle = Monet.normalizeStyle(style)
    var hexInput by remember(activeSeed) { mutableStateOf(Monet.hex(activeSeed)) }

    Column(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
            .padding(horizontal = 22.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        PageHeader("Monet 取色", onBack)
        Text(
            "仅作用于 CaliEdu 的 Material You 风格",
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
            PreviewCard(activeSeed, activeStyle, dark)
            Spacer(Modifier.height(20.dp))

            Group("种子色")
            Monet.PRESETS.chunked(8).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    row.forEach { rgb ->
                        val selected = rgb == activeSeed
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF000000 or rgb.toLong()), CircleShape)
                                .then(if (selected) Modifier.border(2.dp, skin.text, CircleShape) else Modifier)
                                .clickable { onPick(rgb, activeStyle) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) Text("✓", fontSize = skin.fs(13f), color = Color.White)
                        }
                    }
                }
                Spacer(Modifier.height(9.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(26.dp)
                        .background(Color(0xFF000000 or activeSeed.toLong()), CircleShape)
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .weight(1f)
                        .background(skin.surface, RoundedCornerShape(skin.radiusChoice))
                        .border(0.5.dp, skin.line, RoundedCornerShape(skin.radiusChoice))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (hexInput.isEmpty()) {
                        Text("#RRGGBB", fontFamily = skin.mono, fontSize = skin.bodySize, color = skin.sub)
                    }
                    BasicTextField(
                        value = hexInput,
                        onValueChange = { input ->
                            val clean = input.filter { it == '#' || it.isDigit() || it.lowercaseChar() in 'a'..'f' }.take(7)
                            hexInput = clean
                            Monet.parseHex(clean)?.let { onPick(it, activeStyle) }
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = skin.mono,
                            fontSize = skin.bodySize,
                            color = skin.text,
                        ),
                        cursorBrush = SolidColor(skin.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(20.dp))

            Group("色调风格")
            Monet.STYLES.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (key, label) ->
                        val selected = key == activeStyle
                        val chip = RoundedCornerShape(skin.radiusChoice)
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(chip)
                                .background(if (selected) skin.accent else skin.surface, chip)
                                .then(if (selected) Modifier else Modifier.border(0.5.dp, skin.line, chip))
                                .clickable { onPick(activeSeed, key) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                fontSize = skin.smallSize,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                color = if (selected) skin.onAccent else skin.text,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            if (seed != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "恢复默认",
                    fontSize = skin.smallSize,
                    color = skin.sub,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(skin.surface, RoundedCornerShape(skin.radiusCard))
                        .border(0.5.dp, skin.line, RoundedCornerShape(skin.radiusCard))
                        .clickable { onReset() }
                        .padding(vertical = 12.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PreviewCard(seed: Int, style: String, dark: Boolean) {
    val skin = LocalSkin.current
    val m = remember(seed, style, dark) { monetSkin(seed, style, dark) }
    val shape = RoundedCornerShape(skin.radiusCard)
    Column(
        Modifier
            .fillMaxWidth()
            .background(m.surface, shape)
            .border(0.5.dp, skin.line, shape)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(m.accent, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text("预览", fontSize = skin.fs(11f), color = m.sub)
        }
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .background(m.bg, RoundedCornerShape(skin.radiusCard))
                .padding(horizontal = 13.dp, vertical = 11.dp)
        ) {
            Text("标题文字", fontSize = skin.bodySize, fontWeight = FontWeight.Medium, color = m.text)
            Spacer(Modifier.height(4.dp))
            Text("正文说明文字", fontSize = skin.fs(12f), color = m.sub)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "按钮",
                    fontSize = skin.fs(12f),
                    fontWeight = FontWeight.Medium,
                    color = m.onAccent,
                    modifier = Modifier
                        .background(m.accent, RoundedCornerShape(100.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "标签",
                    fontSize = skin.fs(12f),
                    color = m.accentDeep,
                    modifier = Modifier
                        .background(m.accentSoft, RoundedCornerShape(100.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}
