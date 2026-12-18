package com.voyarina.caliedu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** 根页面（记录 / 阅读 / 答题 / 设置）共用的顶栏：固定 56dp 高，标题靠左，动作靠右。 */
@Composable
fun RootBar(title: String, actions: @Composable RowScope.() -> Unit = {}) {
    val skin = LocalSkin.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(skin.bg)
            .height(56.dp)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = skin.fs(20f), fontWeight = FontWeight.Bold, color = skin.text)
        Spacer(Modifier.weight(1f))
        actions()
    }
}
