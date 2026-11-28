# Cinefin · 项目总览

> 读过 [AGENTS.md](../AGENTS.md) 后，从[当前焦点](#当前焦点)进入本会话任务。各版本发布记录见任务线表。
> 最后更新：2026-11-29　分支 `codex/governance-maintenance`

## 1. 项目是什么

Cinefin = 基于 **Findroid**（GPL-3.0）改造的**自用 Jellyfin 客户端**：平板优先、深色影院风，功能对齐官方客户端，另有手势体系与字幕/音轨语言智能识别。

| 项 | 值 |
|----|----|
| 包名 | `applicationId` = `io.github.zhangwenkang.aurorama`（debug `.debug`）；Kotlin 包名 `com.zhangwenkang.cinefin` |
| SDK | compileSdk 37 / targetSdk 36 / minSdk 28 |
| 版本矩阵 | AGP 9.4.1 / Kotlin 2.4.20 / Gradle 9.7.1 / Compose 1.12.1 / Media3 1.11.1 |
| 播放内核 | ExoPlayer（硬解）+ FFmpeg 软解 + libmpv（二级兜底） |
| 许可证 | 对外分发必须 GPL-3.0 开源 |

## 2. 模块地图

| 模块 | 职责 |
|------|------|
| `app/phone` | 手机/平板主应用（TV 端 `app/tv` 冻结） |
| `core` | 设计系统、通用工具、下载与图片 Worker（W1 起拆分 `core/designsystem`） |
| `data` | Jellyfin API、Room、仓库（在线/离线）、认证、下载 |
| `player/core` · `player/local` | 播放抽象与内核（ExoPlayer/FFmpeg/mpv） |
| `modes/film` · `modes/book` · `modes/music` | 影视 / 阅读器 / 音乐业务页 |
| `settings` / `setup` | 偏好设置 / 首连向导、登录 |

## 3. 任务线状态（每线一句话 + 文档指针）

| 线 | 状态 | 文档 |
|----|------|------|
| 1.4.1 | 🟢 **已发布**（2026-11-18）：master=`76f5350b`、tag `v1.4.1`、GitHub Release 双 APK | 发布目录 `releases/1.4.1-signed-r34-2026-11-17/` |
| 2.0.0 | 🟢 **已发布**（2026-11-24，用户当场授权）：分支 `codex/v2-integration`=`312209a6`、tag `v2.0.0`、GitHub Release 双 APK（发布后下载资产 SHA-256 复核一致）；T9 R1–R12 全绿（回归证据 `F:\Develop\code_data\qa\w9-t9\`）；2.0.1 候选已裁定（首修 P1=搜索音乐结果导航，余 LATER 见裁定登记） | `docs/V2_REQUIREMENTS.md` · `V2_DESIGN.md` · `V2_W9_TASKS.md` |
| 播放器 | 2.0.3 切内核死锁修复已发布；后续恢复逻辑维护见[当前焦点](#当前焦点) R1 | [早期播放器记录](PLAYER_PLAN.md) · [W4 台账](V2_W4_TASKS.md) · [2.0.3 台账](V203_TASKS.md) |
| 下载/离线 | 🟢 W7 已收官（2026-11-22）：55 条 = ✅51/⚠️4/❌0；修复卡 F1b 音乐重下载删档绕过 / F2 PENDING 滞留 / F4 音乐离线冷路径 / F5 书籍通知 / F6 作者折叠 / F7 引擎空转热循环，全登记 W9 聚合（F1 引擎层与 F3 已修销项） | `docs/V2_W7_TASKS.md` · `docs/DOWNLOAD_PLAN.md` |
| 阅读器 / 音乐 / UI | 🟢 1.4.x 完成；2.0 增强分别列入 W6 / W5 / W1+W3 | `docs/V2_REQUIREMENTS.md` 各域 |
| 连接层 | 🟢 W31 完成；遗留 `fix/w31-trust-session-reuse` 分支待合并 | `docs/ARCHITECTURE.md` §5.4 |
| 投屏/同步观看 | ⛔ 投屏未开始（LATER）；SyncPlay 为 SHOULD（W4 评估） | `docs/V2_REQUIREMENTS.md` §9.5 |
| 维护/缺陷修复 → 2.0.1 | 🟢 **已发布**（2026-11-26，用户授权）：分支 `codex/v2.0.1`、tag `v2.0.1`（@`d463e64b`）、master 强推对齐 `312209a6`、GitHub Release 双 APK（发布后重下载 SHA-256 复核一致）；K60 升级 E2E：AVAILABLE+更新说明渲染 ✅ | `docs/V201_TASKS.md` |
| UI 重构/热修 → 2.0.2 | 🟢 **已发布（2026-11-27，用户四步一次性授权）**：发布点 `d7ff30a7`（分支 `codex/v2.0.2`）、tag `v2.0.2`、master 快进对齐、GitHub Release 双 APK（发布后 SHA-256 复核一致）；K60 自 2.0.1(8) 升级 E2E ✅（数据保留、四页渲染、FATAL/ANR 空、更新页「已是最新」口径正确）；顺带两小卡销项（守卫 `a437931b` / FilterChip×3 `c72c93ea`） | `docs/V202_TASKS.md` · `docs/V202_DESIGN.md` |
| 体验修复 → 2.0.3 | 🟢 **已发布（2026-11-28，用户授权）**：发布点 `0735849c`、master 先对齐后推送（`d7ff30a7..0735849c`）、tag `v2.0.3`、GitHub Release 双 APK；11 bug 全修 + QA 返修 F1–F6；**Pad 砖态终验 ✅**（死锁态 2.0.2→2.0.3 覆盖后起播成功）、K60 升级 E2E ✅ | `docs/V203_TASKS.md` · `RELEASE_NOTES_v2.0.3.md` |

## 当前焦点

**发布后维护** · 本节兼作 G1、Q1、R1 活动台账。维护分支从 `codex/v2.0.3` 的发布后文档提交 `0b3b0974` 分出。`v2.0.3` 发布点为 `0735849c`；发布验收与观察项见 [2.0.3 台账](V203_TASKS.md)，当时的环境记录见 `git show 0b3b0974:docs/PROJECT_PLAN.md`。

| 卡 / 目标 | 边界 | 验收 |
|---|---|---|
| G1 · 已完成 · 统一维护入口 | 协作约定、本节和旧播放器计划顶部 | 两处入口均指向本节；七段提示词使用当任负责人角色，历史台账链接可达。 |
| Q1 · 已完成 · 补齐 CI 单测模块 | [现有单测作业](../.github/workflows/test.yaml)，提交 `6b8a805b` | 本地重跑并核对 JUnit XML：setup 的 ServerAddressesViewModelTest、UsersViewModelTest 各 2 例；settings 的 ImageCacheSizeTest 3 例、ReaderThemeCustomColorsTest 6 例。13 例全部通过。 |
| R1 · 待开工 · 收拢切内核失败恢复 | `PlayerActivity.requestBackendSwitch` 失败分支与对应 ViewModel | 沿用现有恢复测试，核对交接中三路结果与状态语义，并在真机或真实 fixture 上取得一次实际播放结果。 |

设计定稿见 [2.0.2 设计](V202_DESIGN.md)和[颜色与图标清单](design/COLOR_ICON_INVENTORY.md)。

### 下会话开工提示词

```
1. 角色与工作区：你是当任主负责人，实现优先派 DeepSeek。工作区 F:\Develop\codex_work\project\Aurorama（分支 codex/governance-maintenance）。
2. 开工读序：AGENTS.md → docs/PROJECT_PLAN.md 当前焦点 → 本节活动台账 R1 → 当前宿主 Engramory 索引。
3. 现状：HEAD 以 git log 为准。G1、Q1 已本地提交，2.0.3 已发布；本会话只领 R1。
4. 本会话任务：R1 仅收拢 PlayerActivity.requestBackendSwitch 失败恢复。把切换前条目与位置快照传给 ViewModel 统一处置，Activity 只管画面与提示。保留继续旧内核、原地重解析、显示错误卡三路结果，以及熔断、队列、来源和会话语义。
5. 设计分权：以 docs/V202_DESIGN.md 和 docs/design/COLOR_ICON_INVENTORY.md 为准，DeepSeek 按定稿执行。
6. 门禁与纪律：见 AGENTS.md 质量门与红线。复用 BackendSwitchRecoveryTest 等现有恢复测试，在真机或真实 fixture 上验证一次切换失败后的实际播放结果。
7. 交接：按 AGENTS.md 收口并更新下会话提示词。
```
