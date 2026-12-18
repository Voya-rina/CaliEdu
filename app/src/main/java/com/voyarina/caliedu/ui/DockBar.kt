package com.voyarina.caliedu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.voyarina.caliedu.data.DockItem
import kotlin.math.abs

/**
 * 底栏，和分段控件同一套样子：外框一颗胶囊，选中格的实色滑块跟着根分页的横滑进度走。
 * 只画图标，栏目名通过 contentDescription 留给读屏。
 */
@Composable
fun DockBar(
    items: List<DockItem>,
    fraction: Float,
    onSelect: (DockItem) -> Unit,
) {
    val skin = LocalSkin.current
    val miui = skin.style == UiStyle.MIUI
    val outer = RoundedCornerShape(if (skin.pillChoices) 100.dp else if (miui) 18.dp else 12.dp)
    val inner = RoundedCornerShape(if (skin.pillChoices) 100.dp else if (miui) 14.dp else 9.dp)
    val last = (items.size - 1).coerceAtLeast(0).toFloat()
    val pos = fraction.coerceIn(0f, last)

    fun iconOf(item: DockItem): ImageVector = when (item) {
        DockItem.RECORDS -> Icons.Rounded.AutoStories
        DockItem.READING -> Icons.AutoMirrored.Rounded.MenuBook
        DockItem.QUIZ -> Icons.Rounded.CheckCircle
        DockItem.SETTINGS -> Icons.Rounded.Settings
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .height(54.dp)
            .background(if (miui) skin.bg else skin.codeBg, outer)
            .then(if (miui) Modifier else Modifier.border(0.5.dp, skin.line, outer))
            .padding(4.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val segWidth = maxWidth / items.size.coerceAtLeast(1)
            Box(
                Modifier
                    .offset(x = segWidth * pos)
                    .width(segWidth)
                    .fillMaxHeight()
                    .background(skin.surface, inner)
                    .then(
                        if (miui || skin.style == UiStyle.PRINT) Modifier
                        else Modifier.border(0.5.dp, skin.line, inner)
                    )
            )
            Row(Modifier.fillMaxSize()) {
                items.forEachIndexed { index, item ->
                    val closeness = (1f - abs(pos - index)).coerceIn(0f, 1f)
                    val tint = lerp(skin.sub, skin.accentDeep, closeness)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { onSelect(item) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            iconOf(item),
                            contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(skin.ui(21f)),
                        )
                    }
                }
            }
        }
    }
}
