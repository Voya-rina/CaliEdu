package com.voyarina.caliedu.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/**
 * 一行多段的选择器，对齐 Material3 的 SegmentedButton：
 * 外框一颗胶囊，选中的那段是实色底、其余透明，中间不画分隔线。
 *
 * [fraction] 传 0..1 的小数时，滑块跟这个位置走（分页横滑时直接跟着手指），
 * 不传就按 [selected] 自己补一段过渡。
 */
@Composable
fun SegmentedRow(
    options: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    fraction: Float? = null,
    pill: Boolean = false,
    onSelect: (Int) -> Unit,
) {
    val skin = LocalSkin.current
    val miui = skin.style == UiStyle.MIUI
    val round = skin.pillChoices || pill
    val outer = RoundedCornerShape(if (round) 100.dp else if (miui) 16.dp else 10.dp)
    val inner = RoundedCornerShape(if (round) 100.dp else if (miui) 12.dp else 8.dp)
    val last = (options.size - 1).coerceAtLeast(0).toFloat()
    val target = (fraction ?: selected.toFloat()).coerceIn(0f, last)
    val pos by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(if (fraction != null) 0 else 180),
        label = "segPos",
    )

    Row(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            // MIUI 用 Miuix TabRow 的分层：轨道取页面底色，滑块取卡片色，不描边。
            .background(if (miui) skin.bg else skin.codeBg, outer)
            .then(if (miui) Modifier else Modifier.border(0.5.dp, skin.line, outer))
            .padding(3.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val segWidth = maxWidth / options.size.coerceAtLeast(1)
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
                options.forEachIndexed { index, label ->
                    val closeness = (1f - abs(pos - index)).coerceIn(0f, 1f)
                    val fg = lerp(skin.sub, skin.accentDeep, closeness)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable { onSelect(index) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            fontSize = (skin.smallSize.value * 0.95f).sp,
                            fontWeight = if (closeness > 0.5f) FontWeight.Medium else FontWeight.Normal,
                            color = fg,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
