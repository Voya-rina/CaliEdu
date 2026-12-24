package com.voyarina.caliedu.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 底部弹层顶部那条拖动把手，所有面板共用。 */
@Composable
internal fun SheetDragHandle() {
    val skin = LocalSkin.current
    Box(Modifier.padding(vertical = 10.dp)) {
        Box(
            Modifier
                .width(36.dp)
                .height(4.dp)
                .background(skin.line, CircleShape)
        )
    }
}

/**
 * 设置面板里的可折叠分区：点标题展开 / 收起，箭头跟着转。
 * 阅读器和答题器的「导出」都用这一份，免得两边样式各写各的。
 */
@Composable
internal fun CollapsibleSection(
    title: String,
    open: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val skin = LocalSkin.current
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                fontSize = skin.fs(11f),
                letterSpacing = 0.6.sp,
                color = skin.sub,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 2.dp),
            )
            val angle by animateFloatAsState(if (open) 180f else 0f, label = "sectionArrow")
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = if (open) "收起$title" else "展开$title",
                tint = skin.sub,
                modifier = Modifier
                    .size(skin.ui(16f))
                    .rotate(angle),
            )
        }
        AnimatedVisibility(visible = open) {
            Column { content() }
        }
    }
}
