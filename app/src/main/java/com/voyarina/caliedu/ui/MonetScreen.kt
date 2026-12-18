package com.voyarina.caliedu.ui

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
 * 「自定义颜色」进色环页取色，应用后回到这里。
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
    var wheelOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = wheelOpen) { wheelOpen = false }

    AnimatedContent(
        targetState = wheelOpen,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally(tween(280)) { it / 5 } + fadeIn(tween(200)))
                    .togetherWith(slideOutHorizontally(tween(280)) { -it / 10 } + fadeOut(tween(140)))
            } else {
                (slideInHorizontally(tween(280)) { -it / 10 } + fadeIn(tween(200)))
                    .togetherWith(slideOutHorizontally(tween(280)) { it / 5 } + fadeOut(tween(140)))
            }
        },
        label = "monetPage",
    ) { open ->
        if (open) {
            ColorWheelScreen(
                initial = activeSeed,
                onApply = {
                    onPick(it, activeStyle)
                    wheelOpen = false
                },
                onBack = { wheelOpen = false },
            )
        } else {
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
                                        .size(36.dp)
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
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "自定义颜色 >",
                            fontSize = skin.smallSize,
                            fontWeight = FontWeight.Medium,
                            color = skin.accentDeep,
                            modifier = Modifier
                                .clip(RoundedCornerShape(skin.radiusChoice))
                                .clickable { wheelOpen = true }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                        )
                    }
                    Spacer(Modifier.height(20.dp))

                    Group("色调风格")
                    Monet.STYLES.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (key, label) ->
                                VariantTile(
                                    label = label,
                                    seed = activeSeed,
                                    variantKey = key,
                                    dark = dark,
                                    selected = key == activeStyle,
                                    onClick = { onPick(activeSeed, key) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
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
    }
}

@Composable
private fun PreviewCard(seed: Int, style: String, dark: Boolean) {
    val skin = LocalSkin.current
    val m = remember(seed, style, dark) { monetSkin(seed, style, dark) }
    val scheme = remember(seed, style, dark) { MonetScheme(seed, MonetVariant.of(style), dark) }
    val shape = RoundedCornerShape(skin.radiusCard)
    Column(
        Modifier
            .fillMaxWidth()
            .background(m.surface, shape)
            .border(0.5.dp, skin.line, shape)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SwatchDot(Color(scheme.accent))
            SwatchDot(Color(scheme.secondaryColor))
            SwatchDot(Color(scheme.tertiaryColor))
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

/** 变体卡片：整块用该 variant 算出来的配色画，点选即切换。 */
@Composable
private fun VariantTile(
    label: String,
    seed: Int,
    variantKey: String,
    dark: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val skin = LocalSkin.current
    val scheme = remember(seed, variantKey, dark) {
        MonetScheme(seed, MonetVariant.of(variantKey), dark)
    }
    val shape = RoundedCornerShape(skin.radiusChoice)
    val accent = Color(scheme.accent)
    Column(
        modifier
            .clip(shape)
            .background(Color(scheme.bg), shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) accent else Color(scheme.line), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SwatchDot(accent)
            SwatchDot(Color(scheme.secondaryColor))
            SwatchDot(Color(scheme.tertiaryColor))
            Spacer(Modifier.weight(1f))
            if (selected) {
                Box(
                    Modifier
                        .size(16.dp)
                        .background(accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✓", fontSize = skin.fs(9f), color = Color(scheme.onAccent))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            fontSize = skin.smallSize,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = Color(scheme.text),
        )
    }
}

/** 13dp 的调色板色点，自带 4dp 右间距。 */
@Composable
private fun SwatchDot(color: Color) {
    Box(
        Modifier
            .padding(end = 4.dp)
            .size(13.dp)
            .background(color, CircleShape)
    )
}
