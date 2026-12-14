package com.voyarina.caliedu.model
import androidx.compose.runtime.Immutable

import kotlinx.serialization.Serializable

@Serializable
@Immutable
data class LessonPlan(
    val title: String = "",
    val kind: String = "general",
    val oneLine: String = "",
    /** 分类标签：学科 / 章节级，两三个，用来在记录页筛选。knowledge 是具体知识点。 */
    val tags: List<String> = emptyList(),
    val knowledge: List<String> = emptyList(),
    val steps: List<StepBrief> = emptyList(),
    val needsRun: Boolean = false,
    /**
     * 目录树。扁平存放，靠 [OutlineNode.depth] 表示缩进层级：
     * 压成一层之后再往上垒，序列化和滚动列表都不用递归。
     *
     * 只有讲义有树（`## 第 1 章` 下面挂 `### 1.1`……）；模型生成的课程是平铺的，
     * 这里为空，目录照旧一条线列下来。
     */
    val outline: List<OutlineNode> = emptyList(),
)

/**
 * 目录里的一行。
 *
 * [step] 从 0 起，指点了之后落到第几节正文上；[group] 为真表示它是分组（章 / 部分），
 * 自己不是一节，点它跳到它底下第一节。分组也带 step，否则目录里点「第 1 章」会没反应。
 */
@Serializable
@Immutable
data class OutlineNode(
    val title: String = "",
    val depth: Int = 0,
    val step: Int = 0,
    val group: Boolean = false,
)

@Serializable
@Immutable
data class StepBrief(
    val n: Int = 0,
    val title: String = "",
    val stage: String = "",
    val goal: String = "",
    val judgeKind: String = "choice",
)

@Serializable
@Immutable
data class StepContent(
    val n: Int = 0,
    val blocks: List<Block> = emptyList(),
    val question: Question = Question(),
    val hints: List<String> = emptyList(),
    val onCorrect: String = "",
    val summary: List<String> = emptyList(),
)

@Serializable
@Immutable
data class Block(
    val depth: String = "core",
    val md: String = "",
)

@Serializable
@Immutable
data class Question(
    val prompt: String = "",
    val kind: String = "choice",
    val choices: List<Choice> = emptyList(),
    val answer: String = "",
    val expect: String = "",
    val rubric: List<String> = emptyList(),
)

@Serializable
@Immutable
data class Choice(
    val label: String = "",
    val value: String = "",
)
