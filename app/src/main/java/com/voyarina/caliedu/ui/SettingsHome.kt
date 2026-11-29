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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.voyarina.caliedu.UiState
import com.voyarina.caliedu.data.ChannelMode
import com.voyarina.caliedu.data.RecentLimit
import com.voyarina.caliedu.data.TextScale
import com.voyarina.caliedu.data.ThemeMode

@Composable
fun SettingsHome(
    state: UiState,
    onStyle: () -> Unit,
    onModel: () -> Unit,
    onScale: (Float) -> Unit,
    onScaleCommit: () -> Unit,
    onReadingBar: (Boolean) -> Unit,
    onStats: (Boolean) -> Unit,
    onRecentRule: (String) -> Unit,
) {
    val skin = LocalSkin.current
    // 版本号从安装包读，不认 BuildConfig：包名改过一次，编译期常量会跟着变。
    val context = LocalContext.current
    val version = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
            .padding(horizontal = 22.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Text("设置", fontSize = (skin.heroSize.value * 0.72f).sp, fontWeight = FontWeight.Bold, color = skin.text)

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(22.dp))
            Group("外观")
            SettingRow(
                icon = Icons.Rounded.Palette,
                title = "风格",
                trailing = state.style.label,
                onClick = onStyle,
            )
            Spacer(Modifier.height(8.dp))
            ScaleCard(
                scale = state.textScale,
                onChange = onScale,
                onCommit = onScaleCommit,
            )
            Spacer(Modifier.height(8.dp))
            ToggleRow(
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                title = "顶栏显示通读开关",
                checked = state.readingBar,
                onToggle = onReadingBar,
            )

            Spacer(Modifier.height(20.dp))
            Group("记录")
            ToggleRow(
                icon = Icons.Rounded.Insights,
                title = "顶部统计卡",
                checked = state.statsStrip,
                onToggle = onStats,
            )
            Spacer(Modifier.height(8.dp))
            RecentRuleRow(rule = state.recentRule, onPick = onRecentRule)

            Spacer(Modifier.height(20.dp))
            Group("模型")
            SettingRow(
                icon = Icons.Rounded.Key,
                title = "模型与批改",
                trailing = buildString {
                    append(state.settings.mode.label)
                    if (state.settings.mode == ChannelMode.DIRECT) {
                        append(if (state.settings.configured) " · 已配置" else " · 未配置")
                    }
                },
                accent = state.settings.canTalk,
                onClick = onModel,
            )

            Spacer(Modifier.height(20.dp))
            Group("关于")
            SettingRow(
                icon = Icons.Rounded.Info,
                title = "版本",
                trailing = version.ifBlank { "—" },
                onClick = null,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Group(label: String) {
    val skin = LocalSkin.current
    Text(
        label,
        fontSize = skin.fs(11.5f),
        letterSpacing = 0.6.sp,
        color = skin.sub,
        modifier = Modifier.padding(start = 2.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    trailing: String,
    accent: Boolean = false,
    onClick: (() -> Unit)?,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    Row(
        Modifier
            .fillMaxWidth()
            .background(skin.surface, shape)
            .border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, skin.line, shape)
            .let { base -> if (onClick != null) base.clickable(role = Role.Button, onClick = onClick) else base }
            .padding(horizontal = 15.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = skin.accent, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(13.dp))
        Text(title, fontSize = skin.bodySize, color = skin.text, modifier = Modifier.weight(1f))
        if (accent) {
            Box(
                Modifier
                    .size(6.dp)
                    .background(skin.accent, RoundedCornerShape(3.dp))
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(trailing, fontSize = skin.fs(12.5f), color = skin.sub)
        if (onClick != null) {
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = skin.sub,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    Row(
        Modifier
            .fillMaxWidth()
            .background(skin.surface, shape)
            .border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, skin.line, shape)
            .clickable { onToggle(!checked) }
            .padding(horizontal = 15.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = skin.accent, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(13.dp))
        Text(title, fontSize = skin.bodySize, color = skin.text, modifier = Modifier.weight(1f))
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

@Composable
private fun RecentRuleRow(rule: String, onPick: (String) -> Unit) {
    val skin = LocalSkin.current
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(skin.radiusCard)
    val current = RecentLimit.of(rule)
    val density = LocalDensity.current
    // 锚点取整行右端：菜单右边缘贴着下箭头，左向展开；纵向固定在下方，不让它翻到上面。
    val position = remember(density) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val gap = with(density) { 4.dp.roundToPx() }
                val margin = with(density) { 12.dp.roundToPx() }
                val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
                val x = (anchorBounds.right - popupContentSize.width).coerceIn(0, maxX)
                val below = anchorBounds.bottom + gap
                val y = if (below + popupContentSize.height <= windowSize.height - margin) {
                    below
                } else {
                    (windowSize.height - popupContentSize.height - margin).coerceAtLeast(anchorBounds.bottom)
                }
                return IntOffset(x, y)
            }
        }
    }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .background(skin.surface, shape)
                .border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, skin.line, shape)
                .clickable(role = Role.Button) { open = !open }
                .padding(horizontal = 15.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.History, contentDescription = null, tint = skin.accent, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(13.dp))
            Text("最近", fontSize = skin.bodySize, color = skin.text, modifier = Modifier.weight(1f))
            Text(current.label, fontSize = skin.fs(12.5f), color = skin.sub)
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = if (open) "收起" else "选择显示范围",
                tint = skin.sub,
                modifier = Modifier.size(18.dp),
            )
        }
        if (open) {
            Popup(
                onDismissRequest = { open = false },
                popupPositionProvider = position,
                properties = PopupProperties(focusable = true),
            ) {
                Column(
                    Modifier
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState())
                        .background(skin.surface, shape)
                        .border(0.5.dp, skin.line, shape)
                        .padding(vertical = 2.dp),
                ) {
                    RecentLimit.OPTIONS.forEach { option ->
                        val selected = option.key == current.key
                        Row(
                            Modifier
                                .clickable {
                                    open = false
                                    if (!selected) onPick(option.key)
                                }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                option.label,
                                fontSize = skin.fs(11.5f),
                                color = if (selected) skin.accentDeep else skin.text,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 字号放在设置首页直接拖，拖完松手才写盘。刻度与阅读器共用 [TextScale]。 */
@Composable
private fun ScaleCard(scale: Float, onChange: (Float) -> Unit, onCommit: () -> Unit) {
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
                Icons.Rounded.FormatSize,
                contentDescription = null,
                tint = skin.accent,
                modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.width(13.dp))
            Text("字号", fontSize = skin.bodySize, color = skin.text, modifier = Modifier.weight(1f))
            Text(
                TextScale.label(scale),
                fontSize = skin.fs(12.5f),
                color = if (scale > 1.001f) skin.accentDeep else skin.sub,
            )
        }
        Slider(
            value = TextScale.clamp(scale),
            onValueChange = onChange,
            valueRange = TextScale.MIN..TextScale.MAX,
            steps = TextScale.STEPS,
            onValueChangeFinished = onCommit,
            colors = SliderDefaults.colors(
                thumbColor = skin.accent,
                activeTrackColor = skin.accent,
                inactiveTrackColor = skin.line,
            ),
        )
        Row {
            Text("小", fontSize = skin.fs(10.5f), color = skin.sub)
            Spacer(Modifier.weight(1f))
            Text("大", fontSize = skin.fs(10.5f), color = skin.sub)
        }
    }
}

// ---------------------------------------------------------------- 风格页

@Composable
fun StyleScreen(
    style: UiStyle,
    dark: Boolean,
    themeMode: ThemeMode,
    onPick: (UiStyle) -> Unit,
    onTheme: (ThemeMode) -> Unit,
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
        PageHeader("风格", onBack)
        Text(
            "选了立刻生效，自动保存",
            fontSize = skin.fs(11.5f),
            color = skin.sub,
            modifier = Modifier.padding(start = 2.dp, top = 2.dp),
        )

        Spacer(Modifier.height(16.dp))
        Text("深浅色", fontSize = skin.fs(11.5f), letterSpacing = 0.6.sp, color = skin.sub, modifier = Modifier.padding(start = 2.dp, bottom = 8.dp))
        SegmentedRow(
            options = listOf("跟随系统", "浅色", "深色"),
            selected = themeMode.ordinal,
            onSelect = { index -> onTheme(ThemeMode.entries[index]) },
        )

        Spacer(Modifier.height(18.dp))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            UiStyle.entries.forEach { option ->
                StyleCard(
                    option = option,
                    selected = option == style,
                    onClick = { onPick(option) },
                    skin = skin,
                    dark = dark,
                )
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun StyleCard(option: UiStyle, selected: Boolean, onClick: () -> Unit, skin: Skin, dark: Boolean) {
    // 卡片底色/文字色都取「被预览的那套皮肤」，不是当前皮肤。
    // 否则会出现外壳是 Material 的近白紫、里面的纸是纯白，两圈颜色对不上。
    val o = skinOf(option, dark)
    val shape = RoundedCornerShape(o.radiusCard)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(o.bg, shape)
            // 选中环也用这套皮肤自己的主色：否则会是「蓝环套紫卡」，两种配色打架。
            .border(if (selected) 2.dp else 1.dp, if (selected) o.accent else o.line, shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        StylePreviewPage(option, dark)
        Spacer(Modifier.height(11.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    option.label,
                    fontSize = skin.bodySize,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    color = o.text,
                )
                Text(option.note, fontSize = skin.fs(11.5f), color = o.sub)
            }
            if (selected) {
                Box(
                    Modifier
                        .size(skin.ui(18f))
                        .background(o.accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✓", fontSize = skin.fs(11f), color = o.onAccent)
                }
            }
        }
    }
}

/**
 * 缩略页：不是画几条灰线，而是用那套皮肤真渲染一小段讲义
 * （标题 + 正文 + 语法高亮代码 + 选项），跟实际学习页同源。
 */
@Composable
private fun StylePreviewPage(option: UiStyle, dark: Boolean) {
    val s = skinOf(option, dark)
    val shape = RoundedCornerShape(if (s.pillChoices) 16.dp else 8.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .height(154.dp)
            .clip(shape)
            .background(s.bg, shape)
            .border(0.5.dp, s.line, shape)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (s.sectionBar) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(12.dp)
                        .background(s.accent, RoundedCornerShape(1.dp))
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                "第 3 步 · else 后面为什么是 break",
                fontSize = s.fs(7.5f),
                fontWeight = FontWeight.Bold,
                color = if (s.style == UiStyle.PRINT) s.accentDeep else s.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "缩进层级决定这行 break 挂在哪层循环上，写错就只跳出 if。",
            fontSize = s.fs(6.5f),
            lineHeight = s.fs(9.5f),
            color = s.text.copy(alpha = 0.85f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .background(s.codeBg, RoundedCornerShape(4.dp))
                .border(if (s.codeBorder.alpha > 0f) 0.5.dp else 0.dp, s.codeBorder, RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 5.dp)
        ) {
            Text(
                text = CodeHi.highlight(
                    "for row in rows:\n    if row[0] == 0:\n        break  # 只跳 if",
                    "python",
                    s,
                ),
                fontFamily = s.mono,
                fontSize = s.fs(5.8f),
                lineHeight = s.fs(8f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OptionPill(s, "只跳出 if", true)
            OptionPill(s, "跳出整个 for", false)
        }
    }
}

@Composable
private fun OptionPill(s: Skin, label: String, correct: Boolean) {
    val shape = RoundedCornerShape(s.radiusChoice)
    val bg = when {
        correct && s.filledCorrect -> s.accent
        correct -> s.accentSoft
        else -> s.surface
    }
    val fg = when {
        correct && s.filledCorrect -> s.onAccent
        correct -> s.accentDeep
        else -> s.sub
    }
    Text(
        label,
        fontSize = s.fs(6f),
        color = fg,
        maxLines = 1,
        modifier = Modifier
            .background(bg, shape)
            .border(0.5.dp, if (correct) s.accent else s.line, shape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}
