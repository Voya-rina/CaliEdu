package com.voyarina.caliedu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.voyarina.caliedu.UiState
import com.voyarina.caliedu.core.MdLesson

/**
 * 通读模式：不再一步一步卡关，把已生成的讲义按顺序连成一篇。
 * 没写的步骤留一个入口，点一下就补写——而不是整篇重来。
 */
@Composable
fun ReadingView(
    state: UiState,
    listState: LazyListState,
    onGenerate: (Int) -> Unit,
    onFocusStep: (Int) -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val skin = LocalSkin.current
    val plan = state.plan ?: return
    // 每章第一节头上印一行章名：翻到一半也知道自己在哪一章。
    val captions = remember(plan) { MdLesson.groupHeaders(plan) }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            if (plan.knowledge.isNotEmpty()) {
                Text(
                    plan.knowledge.joinToString("、"),
                    fontSize = skin.fs(11.5f),
                    color = skin.sub,
                )
                Spacer(Modifier.height(6.dp))
            }
        }

        itemsIndexed(plan.steps) { index, brief ->
            val content = state.contents[brief.n]
            // 节号方框跟目录同一套：标题自带编号就用标题的，没有才写顺序号。
            val (badge, label) = remember(brief.title, brief.n) { stepBadge(brief.title, brief.n) }
            val body = content?.blocks?.joinToString("\n\n") { it.md }.orEmpty()
            // 章名排在小节标题的上面：以前它跟着正文进来，反倒压在 7.1 这类小节标题底下
            val caption = captions[index]
            Column(Modifier.padding(top = 26.dp)) {
                if (caption != null) {
                    ChapterCaption(caption, skin, Modifier.padding(bottom = 6.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val long = badge.length > 2
                    Box(
                        Modifier
                            .height(22.dp)
                            .widthIn(min = 22.dp)
                            .background(skin.accentSoft, RoundedCornerShape(6.dp))
                            .padding(horizontal = if (long) 5.dp else 0.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            badge,
                            fontSize = skin.fs(if (long) 10.5f else 11f),
                            fontWeight = FontWeight.Bold,
                            color = skin.accent,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        label,
                        fontSize = skin.stepTitleSize * 0.85f,
                        fontWeight = skin.stepTitleWeight,
                        color = if (skin.style == UiStyle.PRINT) skin.accentDeep else skin.text,
                        modifier = Modifier.weight(1f),
                    )
                    if (content != null) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .clickable { onFocusStep(index) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = "回到这一步做题",
                                tint = skin.line,
                                modifier = Modifier.size(skin.ui(15f)),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))

                if (content == null) {
                    MissingBlock(
                        waiting = state.waitingStep == brief.n,
                        enabled = !state.offline,
                        onClick = { onGenerate(index) },
                    )
                } else {
                    // 通读模式把 deep 块也放出来——想深看的时候正好在这儿。
                    Markdown(dropDuplicateTitle(body, brief.title))
                    if (content.summary.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(skin.amberSoft, RoundedCornerShape(skin.radiusChoice))
                                .padding(horizontal = 13.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            content.summary.forEach { line ->
                                Text(line, fontSize = skin.fs(12.5f), lineHeight = skin.fs(20f), color = skin.text)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(skin.line.copy(alpha = 0.5f))
                )
                Spacer(Modifier.height(6.dp))
            }
        }

        // 底栏是浮的，它的高度已经算进 contentPadding，这里只留一口气。
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun MissingBlock(waiting: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(skin.radiusCard)
    Row(
        Modifier
            .fillMaxWidth()
            .background(skin.codeBg.copy(alpha = 0.55f), shape)
            .skinBorder(skin, skin.line, shape)
            .clickable(enabled = enabled && !waiting, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (waiting) {
            CircularProgressIndicator(
                modifier = Modifier.size(skin.ui(15f)),
                strokeWidth = 1.6.dp,
                color = skin.accent,
            )
        } else {
            Icon(
                Icons.Rounded.Refresh,
                contentDescription = null,
                tint = if (enabled) skin.accent else skin.sub,
                modifier = Modifier.size(skin.ui(15f)),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            when {
                waiting -> "正在写…"
                enabled -> "写这一步"
                else -> "示例课没有这一步的正文"
            },
            fontSize = skin.fs(12.5f),
            color = if (enabled) skin.accent else skin.sub,
        )
    }
}

/** 章首提示：排在小节标题上方，字号比节标题大一档，一眼看出层级。 */
@Composable
internal fun ChapterCaption(text: String, skin: Skin, modifier: Modifier = Modifier) {
    Text(
        text = if (skin.chromeUppercase) text.uppercase() else text,
        fontSize = skin.stepTitleSize * 0.95f,
        lineHeight = skin.stepTitleSize * 1.3f,
        fontWeight = FontWeight.Bold,
        letterSpacing = if (skin.chromeUppercase) 0.5.sp else 0.sp,
        color = skin.accentDeep,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}
