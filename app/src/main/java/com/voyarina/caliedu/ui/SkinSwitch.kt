package com.voyarina.caliedu.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color

/**
 * 开关：MIUI 走 Miuix 的胶囊开关（49×28 轨道、20 拇指），其余风格沿用 Material3 Switch。
 */
@Composable
fun SkinSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val skin = LocalSkin.current
    if (skin.style != UiStyle.MIUI) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = skin.onAccent,
                checkedTrackColor = skin.accent,
                uncheckedThumbColor = skin.sub,
                uncheckedTrackColor = skin.codeBg,
            ),
        )
        return
    }

    val trackW = skin.ui(49f)
    val trackH = skin.ui(28f)
    val thumb = skin.ui(20f)
    val inset = (trackH - thumb) / 2
    val offsetX by animateDpAsState(
        targetValue = if (checked) trackW - thumb - inset else inset,
        animationSpec = tween(150),
        label = "miuiSwitchThumb",
    )
    Box(
        modifier
            .size(trackW, trackH)
            .clip(CircleShape)
            .background(
                when {
                    !enabled -> skin.line.copy(alpha = 0.5f)
                    checked -> skin.accent
                    else -> skin.line
                }
            )
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset(x = offsetX)
                .size(thumb)
                .background(if (enabled) Color.White else Color.White.copy(alpha = 0.7f), CircleShape)
        )
    }
}
