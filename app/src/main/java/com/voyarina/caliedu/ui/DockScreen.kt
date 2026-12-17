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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voyarina.caliedu.data.DockItem

/** 设置 › Dock 栏：调栏目顺序与显隐，改动即时生效并保存。 */
@Composable
fun DockScreen(
    order: List<String>,
    hidden: Set<String>,
    onMove: (String, Int) -> Unit,
    onVisible: (String, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val skin = LocalSkin.current
    val items = DockItem.normalize(order)
    Column(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
            .padding(horizontal = 22.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        PageHeader("Dock 栏", onBack)
        Text(
            "箭头调整顺序，开关控制显不显示；底栏至少留一项",
            fontSize = skin.fs(11.5f),
            color = skin.sub,
            modifier = Modifier.padding(start = 2.dp, top = 2.dp),
        )
        Spacer(Modifier.height(18.dp))
        Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            items.forEachIndexed { index, key ->
                val item = DockItem.of(key) ?: return@forEachIndexed
                DockConfigRow(
                    item = item,
                    visible = key !in hidden,
                    canUp = index > 0,
                    canDown = index < items.lastIndex,
                    onUp = { onMove(key, -1) },
                    onDown = { onMove(key, 1) },
                    onVisible = { onVisible(key, it) },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "阅读、答题是资料页的两个独立栏目，都可以单独摆位置或隐藏。",
            fontSize = skin.fs(11.5f),
            lineHeight = skin.fs(18f),
            color = skin.sub,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun DockConfigRow(
    item: DockItem,
    visible: Boolean,
    canUp: Boolean,
    canDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onVisible: (Boolean) -> Unit,
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    val icon: ImageVector = when (item) {
        DockItem.RECORDS -> Icons.Rounded.AutoStories
        DockItem.READING -> Icons.AutoMirrored.Rounded.MenuBook
        DockItem.QUIZ -> Icons.Rounded.CheckCircle
        DockItem.SETTINGS -> Icons.Rounded.Settings
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(skin.surface, shape)
            .border(if (skin.borderWidth > 0.dp) skin.borderWidth else 0.5.dp, skin.line, shape)
            .padding(start = 15.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (visible) skin.accent else skin.sub, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(13.dp))
        Text(item.label, fontSize = skin.bodySize, color = if (visible) skin.text else skin.sub, modifier = Modifier.weight(1f))
        DockArrow(Icons.Rounded.KeyboardArrowUp, "上移", canUp, onUp)
        DockArrow(Icons.Rounded.KeyboardArrowDown, "下移", canDown, onDown)
        Spacer(Modifier.width(4.dp))
        Switch(
            checked = visible,
            onCheckedChange = onVisible,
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
private fun DockArrow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) skin.sub else skin.line,
            modifier = Modifier.size(19.dp),
        )
    }
}
