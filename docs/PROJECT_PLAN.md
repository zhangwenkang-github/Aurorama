# Cinefin · 项目总览

> 读过 [AGENTS.md](../AGENTS.md) 后，从[当前焦点](#当前焦点)进入本会话任务。各版本发布记录见任务线表。
> 最后更新：2026-12-05　分支 `codex/v2.0.5`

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
| 播放器 | 2.0.5 聚焦视频退出后逐层回原页面及音乐播放体验 | [早期播放器记录](PLAYER_PLAN.md) · [W4 台账](V2_W4_TASKS.md) · [2.0.3 台账](V203_TASKS.md) |
| 下载/离线 | 🟢 W7 已收官（2026-11-22）：55 条 = ✅51/⚠️4/❌0；修复卡 F1b 音乐重下载删档绕过 / F2 PENDING 滞留 / F4 音乐离线冷路径 / F5 书籍通知 / F6 作者折叠 / F7 引擎空转热循环，全登记 W9 聚合（F1 引擎层与 F3 已修销项） | `docs/V2_W7_TASKS.md` · `docs/DOWNLOAD_PLAN.md` |
| 阅读器 / 音乐 / UI | 🟢 1.4.x 完成；2.0 增强分别列入 W6 / W5 / W1+W3 | `docs/V2_REQUIREMENTS.md` 各域 |
| 连接层 | 🟢 W31 完成；遗留 `fix/w31-trust-session-reuse` 分支待合并 | `docs/ARCHITECTURE.md` §5.4 |
| 投屏/同步观看 | ⛔ 投屏未开始（LATER）；SyncPlay 为 SHOULD（W4 评估） | `docs/V2_REQUIREMENTS.md` §9.5 |
| 维护/缺陷修复 → 2.0.1 | 🟢 **已发布**（2026-11-26，用户授权）：分支 `codex/v2.0.1`、tag `v2.0.1`（@`d463e64b`）、master 强推对齐 `312209a6`、GitHub Release 双 APK（发布后重下载 SHA-256 复核一致）；K60 升级 E2E：AVAILABLE+更新说明渲染 ✅ | `docs/V201_TASKS.md` |
| UI 重构/热修 → 2.0.2 | 🟢 **已发布（2026-11-27，用户四步一次性授权）**：发布点 `d7ff30a7`（分支 `codex/v2.0.2`）、tag `v2.0.2`、master 快进对齐、GitHub Release 双 APK（发布后 SHA-256 复核一致）；K60 自 2.0.1(8) 升级 E2E ✅（数据保留、四页渲染、FATAL/ANR 空、更新页「已是最新」口径正确）；顺带两小卡销项（守卫 `a437931b` / FilterChip×3 `c72c93ea`） | `docs/V202_TASKS.md` · `docs/V202_DESIGN.md` |
| 体验修复 → 2.0.3 | 🟢 **已发布（2026-11-28，用户授权）**：发布点 `0735849c`、master 先对齐后推送（`d7ff30a7..0735849c`）、tag `v2.0.3`、GitHub Release 双 APK；11 bug 全修 + QA 返修 F1–F6；**Pad 砖态终验 ✅**（死锁态 2.0.2→2.0.3 覆盖后起播成功）、K60 升级 E2E ✅ | `docs/V203_TASKS.md` · `RELEASE_NOTES_v2.0.3.md` |
| 播放与浏览修复 → 2.0.4 | 🟢 **已发布（2026-12-04）**：`v2.0.4` 指向 `29a75452`，正式包源码 `c8c4f631`，ARM64 和 universal 下载哈希均复核通过 | [验收台账](V204_TASKS.md) · [发布说明](RELEASE_NOTES_v2.0.4.md) |

## 当前焦点

**2.0.5（12）继续开发。** N02 四页抽屉与音乐主页在调试候选 `52bc4751` 完成双机主链路抽验。M03 封面与 M04 双页歌词已在调试候选 `64c13f4e` 完成 K60、Pad 同包验收，横屏大字补测 `125724ea`。本轮调试候选 `317373c1` 已集成 P01 歌单、V03 意外返回、V04 静默刷新和 V05 定位超时。连播字幕已修于 `9135dca1`，mpv 两种回调顺序及连续入队均通过。见[本轮反馈索引与证据](V205_TASKS.md#本轮反馈索引)。P02 双向复制已提交 `53bc0f55`，音乐模块 575 项通过。K60 和 Pad 分别核验同一签名候选，Pad 同时承担连播字幕和耳机实播。用户已授权完成适用门后发布。见[发布工作交接](V205_TASKS.md#发布工作交接)。[双机验收](V205_TASKS.md#m03m04-在办交接) V01 重建返回、M01 真实失联、PGS 和适用播放器门仍待收口。[产品定稿](V205_DESIGN.md) · [实施计划](V205_TASKS.md#本版追加实施计划) · [下会话提示词](V205_TASKS.md#下会话开工提示词) · [共用发布门](TEST_PLAN.md#8-播放器核心发布门2026-11-09强制r042)

**2.0.4 发布完成。** 正式双 APK 已在 GitHub 发布并重新下载复核。最终包的 K60 普通播放与 mpv 断供同位恢复已验。跨设备续播 B 仍有已知失败，后续按用户反馈接续。[发布验收](V204_TASKS.md) · [接续提示词](V204_TASKS.md#下会话开工提示词) · [发布说明](RELEASE_NOTES_v2.0.4.md)。

发布后维护的 G1 与 Q1 已分别合入 `720746a4` 和 `6b8a805b`。旧维护 R1 的切内核恢复只在确证与本版故障相关时纳入，交接见 `git show 720746a4:docs/PROJECT_PLAN.md`。基础视觉规范见 [2.0.2 设计](V202_DESIGN.md)和[颜色与图标清单](design/COLOR_ICON_INVENTORY.md)。
