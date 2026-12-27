# CaliEdu

Android 端 AI 讲义 / 刷题伴侣。给一道题或一个代码文件，让模型拆成可逐步交互的讲义；也可以导入自己的 Markdown 讲义与 CSV 题库，离线阅读、刷题。

## 它能做什么

- **拆题讲义**：输入题目、代码或一段文本，本地先判题型（数学 / 编程 / 概念），再按对应流水线让模型拆成讲义与解题步骤，逐步呈现、可回看、可提问。
- **Markdown / PDF 阅读器**：多级目录树、代码高亮、LaTeX 渲染、QA 识别（`Q:` / `A:` 自动转成问答卡）、通读 / 单步切换、阅读进度记忆、导出。
- **CSV 题库刷题**：读取多级目录下的 CSV，支持选择 / 判断 / 填空 / 简答；答对自动跳下一题，错题自动进错题本，按间隔重复节奏（1 / 3 / 7 / 21 天）安排复习。
- **四套皮肤**：Material You / MIUI / Apple / 阅读器，深浅色切换、Monet 动态取色、全局字号调节，Dock 栏栏目顺序与显隐可自定义。

四种题型走不同流水线，不共用一套提示词：数学按推导关节拆，编程按结构块拆，概念按概念接点拆。

## 两种模型接入方式

在「设置 → 模型与批改」里选，都不强制付费：

| 方式 | 说明 |
|---|---|
| **直连** | 填 OpenAI-compatible 接口的 Key、地址与模型名，App 自己发流式请求（SSE） |
| **手动接力** | 复制提示词到任意 LLM 应用，把返回的 JSON 粘回来。不用填 Key，断网也能走内置示例 |

拆题、写讲义、批改三处共用同一条生成链路，切换接入方式不需要改任何逻辑。

## 构建与安装

**Windows 一键**：双击仓库根目录的 `build.ps1`，按菜单选构建 / 安装 / 快装 / 卸载；也可带参数运行，例如 `build.ps1 install debug`。

**命令行**：

```bash
./gradlew assembleRelease   # 构建 release 包
./gradlew assembleDebug     # 构建 debug 包
./gradlew testDebugUnitTest # 跑单元测试
```

产物在 `app/build/outputs/apk/<通道>/`。正式签名读根目录的 `key.properties`（不入库）；没有该文件时 release 会回退到 debug 签名，仅供自测，不能分发。

环境要求：JDK 17、Android SDK 36、Python 3.13（Chaquopy 用于抽取 PDF 文字层，纯 Python 的 pypdf）。最低支持 Android 12（API 31）。

## 资料放哪

应用把用户资料放在应用私有目录：

```
Android/data/com.voyarina.caliedu/files/CaliEdu/
├── 阅读/     # .md / .txt 等文本讲义
└── 答题/     # .csv 题库
```

在微信 / QQ 里收到文件后选「用 CaliEdu 打开」，或把文本 / 文件分享到 CaliEdu，会按扩展名自动复制进对应目录并重扫资料库。也可以在应用内的文件管理页导入、改名、打标签、筛选、排序和删除。

## 技术栈与目录

Kotlin 2.0 + Jetpack Compose (Material 3) + Kotlin Coroutines / Serialization，OkHttp 处理流式请求，DataStore Preferences 存设置与学习记录，Chaquopy 内嵌 Python 3.13。

```
app/src/main/java/com/voyarina/caliedu/
├── App.kt / AppViewModel.kt   应用入口与全局状态
├── core/                      题型判定、讲义解析、判题、提示词
├── data/                      本地存储、资料库、错题本、复习节奏
├── llm/                       直连客户端、手动接力、生成链路、JSON 修复
├── model/                     数据模型
├── sample/                    内置示例
└── ui/                        各功能页面与主题
app/src/main/python/           PDF 抽字与代码运行
app/src/test/                  单元测试
```

## 说明

本项目由 QuestEdu（Python 伴学 demo）演进而来，仓库只保留 Android 正式工程；旧 demo 与开发记录未纳入版本库。

## 协议

本项目依 MIT License 授权，详见 `LICENSE`；第三方依赖各自遵循其许可协议。

