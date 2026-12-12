# Aurorama 2.0.7 与 Windows 10 首版计划

## 当前状态

**2026-12-12 · Android 2.0.7（14）本地签名候选 `7959dc34`，K60 已验，授权内的开发与验收已完成，未发布。** [本轮验收](F:/Develop/code_data/qa/aurorama-v207/music-switch-20261212/ACCEPTANCE.md) · [ARM64](F:/Develop/code_data/qa/aurorama-v207/music-switch-20261212/7959dc34/Aurorama-2.0.7-7959dc34-arm64-v8a.apk) · [通用包](F:/Develop/code_data/qa/aurorama-v207/music-switch-20261212/7959dc34/Aurorama-2.0.7-7959dc34-universal.apk) · [发布说明草稿](RELEASE_NOTES_v2.0.7.md) · [接续提示词](#android-开发)

| 候选 | 已验与待验 |
|---|---|
| `a74151d9` 音乐热切 | K60 在线 → 离线 → 在线 PID 1064，离线 01 实播至 12.590 秒，请求 74 → 74，切回在线 02 恢复歌词、起播、暂停、继续、周期进度和停止。[同进程](F:/Develop/code_data/qa/aurorama-v207/music-switch-20261212/a74151d9/k60/checks-onA.json) · [离线冷启后回在线](F:/Develop/code_data/qa/aurorama-v207/music-switch-20261212/a74151d9/k60/checks-offCold.json)。另见冷启点播前一次 UserData，路径模板未记录正文，未证实收藏变化。 |
| `7959dc34` 补同步 | [K60 离线 01](F:/Develop/code_data/qa/aurorama-v207/music-switch-20261212/7959dc34/k60/checks-offSync.json) 点播、暂停、继续及停播后冷启，PID 8073 → 10867，请求数 47 → 47。主动选择测试服时只读账号，登录后[仅补传一次](F:/Develop/code_data/qa/aurorama-v207/music-switch-20261212/7959dc34/k60/sync-verified.json)，同源 01 为 14.552 秒，收藏和已播均为 false。[在线 02](F:/Develop/code_data/qa/aurorama-v207/music-switch-20261212/7959dc34/k60/checks-onSync.json) 歌词、音频、起停和进度恢复，停止 14.805 秒。 |
| 检查 | 两轮 Debug、签名 Release、JNI、全仓 ktfmtCheck 和 Graphify 已完成。首轮[数据、播放器、音乐、手机 2,798 项](F:/Develop/code_data/qa/aurorama-v207/music-switch-20261212/a74151d9/junit-summary.json)，后续[核心、手机 1,350 项](F:/Develop/code_data/qa/aurorama-v207/music-switch-20261212/7959dc34/junit-summary.json)，零失败、零跳过。K60 [机内 SHA-256](F:/Develop/code_data/qa/aurorama-v207/music-switch-20261212/7959dc34/k60/candidate.json) 与新 ARM64 一致，[原账号首页](F:/Develop/code_data/qa/aurorama-v207/music-switch-20261212/7959dc34/k60/cleanup-ui.json)及[运行时清理](F:/Develop/code_data/qa/aurorama-v207/music-switch-20261212/7959dc34/k60/fixture/cleanup-runtime.json)已核对，已释放。通用包仅核对产物。本轮未操作 Pad。 |
| 前序 | `d5467906` 修正家庭录像页码范围，`4b26f15e` 恢复横屏歌曲菜单滚动，K60 已验。共用检查 PC-01 至 PC-12 依[分候选记录](F:/Develop/code_data/qa/aurorama-v207/final-20261212/ACCEPTANCE.md)复用，PC-10 热切换见本轮。A6 日用反馈前不主动采样，Pad 慢流延期。 |

### 上一轮本地候选 7fc68a86

**2026-12-12 · Android 2.0.7（14）本地签名候选 `7fc68a86`，未发布。** [本轮修前与修后](F:/Develop/code_data/qa/aurorama-v207/followup-20261212/ACCEPTANCE.md) · [ARM64 安装包](F:/Develop/code_data/qa/aurorama-v207/followup-20261212/7fc68a86/Aurorama-2.0.7-7fc68a86-arm64-v8a.apk) · [签名及哈希](F:/Develop/code_data/qa/aurorama-v207/followup-20261212/7fc68a86/signed-apk.json) · [接续提示词](#android-开发)。本轮未安装到设备，未合并、推送、打标签或建立 Release。

| 本轮范围 | 结果与限制 |
|---|---|
| 视频 `5b856ba1` | A6 具体库 93 项刷新只到 90 项时，尾部目标卡修前消失，修后离场、返回待补和补齐均为 y=162 px。真实 Compose 和 Paging 夹具覆盖前补、手势、二次返回及缩库。复用最多 500 项的旧画面，超出范围沿用已有恢复。未将日用跳动全部归因为此。家庭录像回前台保留下拉与翻页，503 留旧卡，服务器确认空页才清除。 |
| 书籍 `ef738d0c` | 在线阅读、书封、角标与批量下载核对来源。指定任务、仅 ID 及冷恢复旧回执均防误删异源成品。同 ID 仍共用一个路径，冲突时保留旧书并阻止第二份整书下载。历史记录自洽却实际错标时无法反推归属。明确离线仍可打开无凭据旧书。 |
| 音乐 `7fc68a86` | 普通点播与恢复主队列、待播均核对来源。当前曲目不明时保留原盘记录，不起播。明确离线可按清单指定的本机源无账号播放。混合队列离线省略在线项时保留完整快照，离线新增进度仅在当前会话有效。 |
| 候选检查 | Debug、签名 Release、mpv JNI、全仓 ktfmtCheck 和本地十模块 4,086 项单测通过，零跳过。 [构建与测试](F:/Develop/code_data/qa/aurorama-v207/followup-20261212/gates-7fc68a86/gradle.log) · [JUnit 汇总](F:/Develop/code_data/qa/aurorama-v207/followup-20261212/7fc68a86/junit-summary.json) · [重点用例](F:/Develop/code_data/qa/aurorama-v207/followup-20261212/7fc68a86/targeted.json) · [Graphify](F:/Develop/code_data/qa/aurorama-v207/followup-20261212/graphify-7fc68a86.log)。2.0.6 云端失败的同名用例在本版本机通过，未复跑旧工作流，旧下载断言细节仍不可得。[同名用例对照](F:/Develop/code_data/qa/aurorama-v207/followup-20261212/7fc68a86/ci-seven.json)。 |

本轮没有设备操作。上轮 K60 同位恢复证据属于 `7a6b0735`。Pad 慢流归因继续延期，未做长时内存和功耗量测。

### 上一轮质量修复

**2026-12-12 · Android 2.0.7（14）本地签名候选 `7a6b0735`。** 已按[原位清单](F:/Develop/code_data/qa/aurorama-v207/review-20261212/checkpoint/wip.json)核对 9 份在途文件并分批收口。[逐项首差与修后结果](F:/Develop/code_data/qa/aurorama-v207/review-20261212/resume/ACCEPTANCE.md) · [签名 APK](F:/Develop/code_data/qa/aurorama-v207/review-20261212/resume/7a6b0735/Aurorama-2.0.7-7a6b0735-arm64-v8a.apk) · [签名和哈希](F:/Develop/code_data/qa/aurorama-v207/review-20261212/resume/7a6b0735/signed-apk.json) · [接续提示词](#android-开发)。未获发布授权，未合并、推送、打标签或建 Release。

| 范围 | 本轮结论 |
|---|---|
| P0 直放恢复 `b829c5ce` | 普通 Exo 直放起播后，应用为两次自动重开设置 3 秒最小调度间隔，沿用两次预算。同源同位重开，旧错误不能把新定位判失败。暂停、退出、换源、换核回滚和新定位均有[虚拟时钟回归](F:/Develop/code_data/qa/aurorama-v207/review-20261212/resume/review-targeted/TEST-com.zhangwenkang.cinefin.player.local.presentation.PlayerNetworkRecoveryTest.xml)。 |
| P0 下载 `4ef02d20` | 旧轮不能误删重试新代和第 65 项，旧解析不能借用新一代提交媒体源。保留原有超时、失败和恢复语义。历史 2.0.6 云端失败缺断言明细，未归为同一原因。 |
| P1 来源隔离 | `dbab4e1a` 恢复及起播前核对音乐主队列与待播项，来源可证的旧混合队列保留 12 秒位置。`2d4e5786` 书封核对本地下载来源并更换缓存键。`7a6b0735` 隔离跨账号同书下载及残片，阻止[成品归属被重写](F:/Develop/code_data/qa/aurorama-v207/review-20261212/audit/book-upstream.md)。历史已误标成品不自动迁移，来源不明的本地音乐队列不自动恢复。 |
| P1/P2 刷新与资源 | `0e8d6ba6` 书架成功空页清理旧卡，挂起、返回和失败保留。`11a30b22` 视频同库刷新重建实时分页，回前台保留在途的家庭录像翻页。[v2.0.6 差异与后台任务审查](F:/Develop/code_data/qa/aurorama-v207/review-20261212/audit/REVIEW.md)未定位其他本版播放器释放回归，未测长时间堆占用和功耗。 |
| K60 直放 | [机内哈希](F:/Develop/code_data/qa/aurorama-v207/review-20261212/resume/k60/candidate.json)与签名包一致。[两轮 S1:E1](F:/Develop/code_data/qa/aurorama-v207/review-20261212/resume/k60/recovery-metrics.json)均同集同位。首次 416 后再断供 1.505 秒，自动从 18.491 播到 21.496、24.492 秒。持续断供出现原失败卡，恢复供流后单点重试从 18.458 播到 21.469、24.467 秒。三次宿主 HTTP 请求间距为 2998.159–3002.339 ms，含请求传输时间差，应用调度边界由虚拟时钟验证。 |
| 候选门禁 | [Debug 与签名 Release](F:/Develop/code_data/qa/aurorama-v207/review-20261212/resume/build-7a6b0735.log)、[全仓 ktfmtCheck 和五模块合跑](F:/Develop/code_data/qa/aurorama-v207/review-20261212/resume/gates-7a6b0735.log)通过。[3,311 项，零跳过](F:/Develop/code_data/qa/aurorama-v207/review-20261212/resume/7a6b0735/junit-summary.json)，数据 565、音乐 584、核心 542、播放器 821、手机 799。[知识图更新](F:/Develop/code_data/qa/aurorama-v207/review-20261212/resume/graphify-7a6b0735.log)完成，沿用原 5 个解析警告。 |

K60 已停播并返回原账号首页，保留新包。原服务器列表和首页脱敏 UI 与入场一致，[进程、监听及 ADB 映射已清理](F:/Develop/code_data/qa/aurorama-v207/review-20261212/resume/k60/cleanup-runtime.json)。A6 等日用反馈，Pad 慢流归因继续延期。上次验收保留在下方。本轮未操作 Pad。

### 上一轮本地签名验证

**Android 2.0.7（14）· 分支 `codex/v2.0.7` · 签名源码 `87643b49` · 测试修订 `97a97253`。** 本轮只用 K60，机内 ARM64 SHA-256 与[签名清单](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/87643b49/signed-apk.json)一致。[本地签名 APK](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/87643b49/Aurorama-2.0.7-87643b49-arm64-v8a.apk) 已覆盖安装。K60 已停播并回原账号首页，[临时服务器、监听与 ADB 映射均已清理](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/k60/87643b49-round1/cleanup.json)。Pad 交其他会话使用，未操作，双机音乐验收沿用 `86f59240`。尚无本版发布授权，不合并、不推送、不打标签、不建 Release。

### 断流续播与网格测试 · 2026-12-12

| 范围 | 结论与证据 |
|---|---|
| Exo 重开位置 `87643b49` | 已起播的 Exo 清空轨道时，同条目、同片源且旧会话键匹配才保留最后确认位置。旧轨道请求仍失效。修前单测第二次未发定位，修后两次重开及手动重试均定位到第 2 项 18.477 秒，换源不继承。[原因与红绿测试](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/player/README.md) |
| K60 自动恢复 | 同一 S1:E1 直放，截断 206 正文，首次无 Range 重开延迟 1 秒后回 416 并恢复供流。`86f59240` 两次缓冲位置 18.499 → 14.482 秒，`87643b49` 为 18.441 → 18.441 秒，自动实播 18.445 → 21.447 → 24.442 秒。[修前](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/k60/86f59240-round1/K60-RECOVERY.md) · [修后](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/k60/87643b49-round1/K60-RECOVERY.md) · [同条件位置对照](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/compare.json) |
| K60 持续断供 | 两次自动重开均收到 416，保留原失败卡。供流恢复后只点一次重试，同集从失败位置 17.521 秒继续到 20.521、23.518、26.524 秒。[断供与恢复记录](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/k60/87643b49-manual/K60-RECOVERY.md) · [点击与推进](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/k60/87643b49-manual/manual-retry-media.txt)。实测依据 HTTP、MediaSession 和集号。历史 Pad N01 慢流归因仍延期。 |
| 网格合跑 `97a97253` | 原批量下载弹框测试仅记录回调，后续网格首屏分页卡在 Loading。测试宿主在确认和取消后移除弹框并断言消失。未改网格、产品逻辑及超时。原顺序 11/11，手机模块合跑 790/790，六项网格全过。[前后对照](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/grid/SUMMARY.md) · [全量统计](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/97a97253/phone.json)。A6 日用跳动仍等反馈。 |
| 构建与检查 | `87643b49` [Debug、签名 Release](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/87643b49/build.log)、[播放器 812/812](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/87643b49/player.json) 通过。`97a97253` 只改手机测试，[全仓格式与手机单测](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/97a97253/phone-validation.log)通过。两模块均无跳过。[知识图已更新](F:/Develop/code_data/qa/aurorama-v207/recovery-20261212/graphify-update.log)，5 个未改文件仍有解析警告。 |

**定稿与边界。** 用户确认手机和 Pad 竖屏修订对照图。歌曲页曲名、歌手与专辑、封面居中，双语按居中设置逐行对齐，轻点预览进入独立歌词页。两页共用「⋮ → 歌词显示设置 → 桌面显示」。手滑立即暂停跟随，拖回当前句中部停稳约 300 ms 后恢复，露出边缘、播放自行推进和主动关闭均不恢复。转屏保留同曲、队列、播放状态、页签及浏览位置。用户随后明确批准直接改动独立歌词页，横竖屏均隐藏进度条及已播、总时长，腾出的高度给歌词，保留播放按钮。歌曲页含横屏右栏不变。

**审阅图。** [K60 竖屏](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/review/k60-review-centered-title.png) · [Pad 竖屏](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/review/pad-review-centered-title.png) · [双机歌词页菜单](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/review/lyrics-menu.png) · [校验清单](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/review/manifest.json)。以本机修订实拍图和用户后续明确改动为准。旧工作台生图任务 83a0f290ba904716989b89729ec887fd 和 b91f8d5470e24540a2cf6346654373b6 无可取件结果，待核账，未重复提交。

### 音乐与视频验收 · 2026-12-12

| 候选、设备 | 已验结果与边界 |
|---|---|
| 音乐返修 `9398b193`，K60、Pad 竖屏 | 从 `93e5a21e` 原位覆盖，两机 APK 均匹配 [签名清单](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/implementation/signed-apk.json)。同曲《aLIEz》逐机对图，曲名、歌手加专辑及封面中心距屏幕中线至多 0.5 px，双语逐行居中。轻点预览、共用菜单与桌面显示入口通过，未改权限。[对图、转屏与手势证据](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/verification-9398b193/ACCEPTANCE.md) |
| `9398b193`，双机横屏及双向自然旋转 | 两机歌曲页右栏、独立歌词页均能手滑暂停并反向拖回恢复。右栏关闭跟随或自行推进时视口保持。竖转横独立页跟随、暂停，K60 49,027 ms、Pad 0 ms。手动浏览后横转竖，K60 80,007 ms 仍暂停，Pad 播放 97,601 → 114,279 → 119,936 ms。两机均留在原曲、原单曲队列与浏览位置附近。真机观察停稳后结果，300 ms 未逐帧测量。[机器复核](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/verification-9398b193/verified.json) |
| `9398b193`，测试 | 既有 [修前 5 项失败](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/implementation/before-93e5a21e)、[修后 13 项](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/implementation/targeted) 和音乐 578 项结果沿用。手机 786 项合跑的六个超时精确单跑 6/6 通过。与 A6 修前合跑同方法、同首屏等待行，视频路径未随音乐改动，合跑根因未定，未宣称全量通过。[定向 XML 与归因](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/verification-9398b193/grid/SUMMARY.md) |
| 视频恢复 `9476b4c0`，K60 | Exo 对当前内核的同一异常去重，允许 3 秒内新的致命网络错误继续使用原有两次预算，保留 mpv 防抖与待定位请求。修前间隔 1 秒的两个错误仅重开一次，修后定向 4/4、播放器 810/810、构建和全仓格式通过。[红测](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/verification-9398b193/playback-fix/red-junit.xml) · [绿测](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/verification-9398b193/playback-fix/green-junit.xml) · [模块统计](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/playback-9476b4c0/player-tests.json) · [签名包清单](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/playback-9476b4c0/signed-apk.json) |
| `9476b4c0`，K60 本机视频夹具 | 同片、非零位置断供，HTTP 416 后修前两次重新开流间隔约 21 秒，修后约 32 ms。持续断供时两次机会用尽会出错，旧包在长断供解除后还能等到下一轮自动重开，新包已显示失败卡，需要单点重试，14.435 → 17.442 → 20.439 秒。若首次重开被拒后即恢复供流，新包约 25 ms 后再开成功，自动从 14.451 播到 35.617 秒。修前后均可能从 18 秒附近回退约 4 秒。[K60 实播对照](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/verification-9398b193/video-fixture/K60-VIDEO-RECOVERY.md) 签名包未提供逐次 fatal 回调，以上为 HTTP 请求时序。上一版 Pad N01 的慢流定位在正文供给或读取阶段，缺边缘或服务端日志，未断言同因或已根治。[历史排查](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/verification-9398b193/playback-investigation.md) |
| 歌词页 `86f59240`，手机与 Pad 横竖屏 | 四种尺寸方向和大字双语共五项，修前 5 项均检出进度条，修后 5/5 通过。断言无进度控件、无时间、歌词向下扩展、播放按钮不移位且可操作，切回歌曲页恢复进度。只运行新增或更新过的用例。[修前](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/lyrics-timeline/before.xml) · [修后](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/lyrics-timeline/after.xml) |

**歌词验收包 `86f59240`。** K60 与 Pad 机内 ARM64 均为 `e7a620e07e2f787ab2aeacd8963ecfaf26dedc4dcb5eba96cbbf77e24af7d404`。两机竖屏实播、暂停与目检通过，独立歌词页无进度及时间，播放按钮位置与歌曲页完全一致。横屏已在两台真机复核。两机回原账号首页，末次读取均为横屏，K60 已停播，Pad 暂停在 67.080 秒。本次未改系统设置。仅用真机验收，长期设备和子代理规则见 [AGENTS.md](../AGENTS.md)。[签名 APK](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/lyrics-timeline/Aurorama-2.0.7-86f59240-arm64-v8a.apk) · [签名清单](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/lyrics-timeline/signed-apk.json) · [最终真机记录](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/lyrics-timeline/ACCEPTANCE.md) · [Debug、Release、格式及定向测试](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/lyrics-timeline/validate.log) · [知识图更新](F:/Develop/code_data/qa/aurorama-v207/music-review-20261212/lyrics-timeline/graphify-update.log)

**候选交付记录。** 早期候选 `93e5a21e` 的 A3–A5 按七张获批实拍定稿实施，K60 与 Pad 均已安装候选并返回原账号。A3 每页 12 条，A4 三类具体库搜索只读当前库，A5 已移除已确认的顶栏控件。A6 诊断随包交付，等日用反馈后取日志。下表沿用 A1/A2 原候选证据。[晨验收候选的签名 APK 和内部证据](F:/Develop/code_data/qa/aurorama-v207/A3-A5-20261212/revision-2/93e5a21e/ACCEPTANCE.md) · [定稿原图和 SHA-256](F:/Develop/code_data/qa/aurorama-v207/A3-A5-20261212/revision-2/approved/manifest.json) · [2.0.7 版本续](#207-版本续)

| 项目 | 已验证行为 | 修前与修后证据 |
|---|---|---|
| A1 横屏歌词 | `a0931a59` 将独立页的歌词正文直接嵌入歌曲页右栏。手机与 Pad 保留左侧封面和曲目信息、独立歌词页及共用设置。双机实播验证上下与斜向滑动、点句跳播、后续时间推进、语言/双语、字号、行距、对齐与手动跟随。 | [既有定稿](F:/Develop/code_data/qa/aurorama-v206/M05-20261210/approved) · [修前双尺寸](F:/Develop/code_data/qa/aurorama-v207/A1/before-8f1e2198/phone-pad-red.xml) · [双尺寸通过](F:/Develop/code_data/qa/aurorama-v207/A1/green/phone-pad-first.xml) · [K60 点句](F:/Develop/code_data/qa/aurorama-v207/device/k/A1-seek-advance.json) · [Pad 独立页设置](F:/Develop/code_data/qa/aurorama-v207/device/p/A1-independent-chips.json) |
| A1 旋转 | K60 在搜索起播后旋转曾回到开头。`97fad3a8` 修正重建时的重复路由起播。双机横 → 竖 → 横后仍是同曲、同队列且暂停，K60 保持 95,796 ms，Pad 保持 95,932 ms，恢复播放后时间继续推进。 | [修前](F:/Develop/code_data/qa/aurorama-v207/device/k/A1-rotation-after.json) · [K60](F:/Develop/code_data/qa/aurorama-v207/device/k/97fad3a8-rotation-landscape-again.json) · [Pad](F:/Develop/code_data/qa/aurorama-v207/device/p/97fad3a8-rotation-landscape-again.json) |
| A2 四页缓存 | `ad8675a1` 在首入时读本账号、本服的磁盘快照，再拉取新数据。`e83634cd` 修正书封缓存与刷新失败保留。K60 阻塞请求期间四页均显示上次内容，503 后保留，分别放行后在原进程、原页更新。Pad 已实际抽查四页冷启及阻塞响应。同服第二账号及第二台测试服使用同一组条目 ID 验证身份隔离。 | [音乐修前](F:/Develop/code_data/qa/aurorama-v207/A2/before-a0931a59/music-red.xml) · [首页刷新](F:/Develop/code_data/qa/aurorama-v207/device/k/live-首页-updated.json) · [视频刷新](F:/Develop/code_data/qa/aurorama-v207/device/k/live-视频-updated.json) · [音乐刷新](F:/Develop/code_data/qa/aurorama-v207/device/k/live-音乐-updated.json) · [书架刷新](F:/Develop/code_data/qa/aurorama-v207/device/k/live-书架-updated.json) |
| K60 视频闪退 | `e83634cd` 对重叠库生成同一电影的重复列表键，K60 两次进入视频即闪退。`37e2fea4` 按原始分页位置去重并切换缓存/实时列表，原测试数据只呈现一张电影卡。 | [原始异常](F:/Develop/code_data/qa/aurorama-v207/device/k/e83634cd-duplicate-key.txt) · [原机复测](F:/Develop/code_data/qa/aurorama-v207/device/k/37e2fea4-overlap-video-stable.json) |
| A2 迷你播放器 | Pad 切换测试身份后仍显示上个账号的《aLIEz》。`b0bff97d` 在建队列时保存服务器和账号，恢复及显示前核对归属，旧快照按媒体来源校验；迁移保留原记录。 | [Pad 修前](F:/Develop/code_data/qa/aurorama-v207/device/p/97fad3a8-pad-held-音乐.json) · [身份契约](../modes/music/src/test/java/com/zhangwenkang/cinefin/music/data/MusicQueueRestoreReparseTest.kt) |

A1/A2 签名候选 b0bff97d 的 SHA-256 为 `738353da82669964aea7a348625cc52d00365b565160d4e9328ff8b262d2fab3`。双机覆盖及机内哈希一致，签名 Release、Libre Debug、全仓格式、1463 项相关测试通过。Pad 切账号时旧曲名与封面消失，返回原账号后可恢复队列。K60 的队列恢复偏好原为关闭。两机已停播、回原账号首页并恢复原方向。[签名 APK](F:/Develop/code_data/qa/aurorama-v207/b0bff97d/Aurorama-2.0.7-b0bff97d-arm64-v8a.apk) · [分项验收、修前/后与末态](F:/Develop/code_data/qa/aurorama-v207/b0bff97d/ACCEPTANCE.md)

覆盖边界：四页 503 及原位更新逐项在 K60 取证；Pad 核对四页阻塞读取、第二账号首次无缓存及放行后原首页更新。沿用上版图，无独立手机横屏逐像素基准。未清除应用数据、未覆盖逐帧录屏及全量云端回归。

基线为已发布的 `v2.0.6`（`979fac0f`，版本号 13）。本工作树从发布后文档提交 `0a8e9ced` 分出，该提交相对发布标签只更新了项目总览和 2.0.6 台账。历史已知项为云端 7 项单测失败、Pad 偶发慢播归因延期。[上一版台账](V206_TASKS.md#当前状态) · [项目总览](PROJECT_PLAN.md#当前焦点)

## 下一会话提示词

### Android 开发

```text
1. 角色与工作区：你是 Android 2.0.7 接续主负责人，按用户新增反馈或发布授权处理。仅在 F:\Develop\codex_data\work_tree\v2.0.7\Aurorama（codex/v2.0.7）工作，桌面默认主树不适用。所有仓库命令显式 workdir，先核对 git status 和 git log，不建新树。
2. 开工读序：该树 AGENTS.md → docs/PROJECT_PLAN.md 当前焦点 → docs/V207_PLAN.md 当前状态 → 共享 Engramory 索引。按 Graphify 规则查代码。
3. 现状：Android 2.0.7（14）源码 7959dc34，后续仅文档。K60 已覆盖并验过离线冷启不上传、回在线同源进度仅补传一次，在线起停正常。已恢复原账号首页、清场并释放。见 F:\Develop\code_data\qa\aurorama-v207\music-switch-20261212\ACCEPTANCE.md。
4. 首步：按用户新指示接续。收到 A6 日用反馈时按设备与时段查两份轮转日志。若获发布授权，先核对授权范围、分支差异、签名清单及 docs/RELEASE_NOTES_v2.0.7.md，按 AGENTS.md 先对齐 master，再按授权发布。无需复跑已通过项。
5. 边界：沿用定稿，不改 UI。保留无账号本机点播、混合队列保护、跨来源隔离、Exo 同源同位两次预算和 3 秒间隔。A1–A5 已执行，A6 短页已修，收到日用反馈前禁止主动采样。只做 Android。
6. 门禁：见 AGENTS.md。禁止创建、重试或续派 GPT 子代理，不自行开开关。DeepSeek 派发前查实时开关。Gradle 串行，按候选复用通过项。只用 K60 8e875894，锁在 F:\Develop\codex_work\.planning\cinefin-expansion\device-lock.md。Pad 属其他会话，慢流延期。不用模拟器，不清数据、卸载、降级或改系统设置。生产只读。仅在用户明确授权的范围内合并、推送、打标签或建 Release。
7. 收口：按 AGENTS.md 更新验收记录、活动台账和焦点。若使用设备，清理本次夹具、下载和映射，核对原账号与停播状态并释放。
```

### Windows 产品图

```text
1. 角色与工作区：你是 Aurorama Windows 产品设计负责人。计划原件在 F:\Develop\codex_data\work_tree\v2.0.7\Aurorama\docs\V207_PLAN.md。Windows 工作树约定为 F:\Develop\codex_data\work_tree\win10-desktop\Aurorama，分支 codex/win10-desktop。
2. 开工读序：AGENTS.md → docs/PROJECT_PLAN.md → V207_PLAN.md → 共享 Engramory 索引。Windows 工作树不存在时从包含该计划的文档提交建立，已存在则先核对分支和进度。
3. 现状：目标 Win10 22H2 x64，首版是可覆盖升级的独立安装包。范围为 Android 2.0.6 已交付功能及 2.0.7 两项改动。WinUI 3 原生风格，视频采用 libmpv 单内核并预留扩展。
4. 首步：对照安卓实际路由、嵌套页、菜单、手势及设置建立逐操作清单，经本机 gpt_platform_api 工作台生成首页、视频播放器、音乐双栏、阅读器四张风格图。
5. 设计：每图本地逐张目检，保存原图并登记路径，请用户先审风格。随后按清单分批绘制全部页面、鼠标操作、快捷键、菜单与状态。只有全套产品图获用户明确批准，才进入 Windows 技术样机与开发。
6. 验收：每个操作都有桌面入口和图号。核对常规窗口、半屏及显示缩放；应用内按场景改键，后台响应系统媒体键。生产服务器只读。
7. 交接：在 Windows 工作树登记功能矩阵、各批定稿路径、审批状态和未覆盖项，留下下一会话首步。本会话交付设计资料。
```

## Android 任务与验收

### A1 横屏音乐

手机和 Pad 横屏打开全屏音乐播放器的“歌曲”页，左栏放封面、歌名与歌手，右栏直接显示完整歌词。窄横屏优先收小封面，留足歌词阅读与控件点击空间。进度条和播放控件两栏共用，独立“歌词”页签继续可达。竖屏沿用已交付布局。

| 操作 | 验收结果 |
|---|---|
| 滚动、跟随和跳播 | 右栏可上下滑动。手动浏览遵循独立页的暂停与继续跟随规则；纵向、斜向浏览均要验证误切页。点有时间戳的行，保持双栏并跳到该句，有真实时间推进。纯文本可滚动阅读。 |
| 多语言与外观 | 当前行及有逐字时间轴的歌词按现有方式高亮。可在双栏直接打开显示设置，切换语言、原文或双语、字号、行距、对齐；切到独立页时两处设置一致。 |
| 设备与状态 | 手机和 Pad 用同一首带翻译和时间轴的曲目对照独立页；另查无歌词、长歌名、暂停、切歌和旋转。验证同曲位置与队列连续，歌词和播放键无遮挡。 |

实现从现有“歌曲”页的预览分支入手，接入独立页使用的歌词正文、状态和跳播回调。更新原本要求横屏手机保持紧凑布局的测试。定稿对图和实播操作分别留证。[全屏音乐页](../modes/music/src/main/java/com/zhangwenkang/cinefin/music/presentation/MusicNowPlayingUnified.kt) · [歌词与设置](../modes/music/src/main/java/com/zhangwenkang/cinefin/music/presentation/MusicLyricsPage.kt)

### A2 四个主页面的启动缓存

首页、视频、音乐、书架在每次启动后**各自在首次进入时**读取当前范围的上次内容并静默刷新。读取磁盘时先保留页面外框；有缓存时首个内容画面直接呈现卡片，避免短暂切入黑色骨架。仅在确认该页无可用缓存时允许骨架。

| 场景 | 验收结果 |
|---|---|
| 同账号冷启及首次切页 | 卡片、标题、顺序和本地可用封面先显示，缺失封面逐张补齐；未进入页的页面刷新延至首次进入。 |
| 刷新成功、失败和空结果 | 有变化的条目原位更新，保留滚动、分类和筛选。离线或超时继续显示旧内容。服务器成功确认内容已清空时改为真实空态。 |
| 身份与范围变化 | 按服务器、账号、页、库及影响结果的查询条件隔离。旧请求晚到不能覆盖新范围。换账号、换服时不得闪现另一身份的标题或封面。 |
| 升级与无缓存 | 优先复用 2.0.6 仍可核对身份的缓存。首次安装、缓存损坏、主动清理或未访问的页按无缓存流程加载，成功后建立快照。 |

首页复用已有内容合并；视频补进程结束后的首屏恢复；音乐复用按服务器、账号、音乐库隔离的磁盘快照；书架检查直接进入 Loading 的路径。验收先浏览四页建立缓存，结束进程再冷启，在延迟响应下记录首帧和请求时序。更新一项标题或进度检查原位刷新，再验离线、真实空库与跨账号。使用独立测试服务做受控数据变更。[音乐库快照](../modes/music/src/main/java/com/zhangwenkang/cinefin/music/data/MusicLibrarySnapshotCache.kt)

两张卡收口通过构建、全仓 ktfmtCheck 和相关模块单测。主要功能在 K60、Pad 或真实协议夹具上留证，候选版本与 SHA 写入状态块。发布遵循项目授权与分支对齐要求。

### 2.0.7 版本续

| 任务 | 已确认的范围 | 验收 |
|---|---|---|
| A3 家庭视频库翻页 | Jellyfin「家庭视频和照片」类型的具体媒体库按独立页浏览视频。底部显示「上一页／当前页与总页数／下一页」，点页码可跳转。照片沿用现有展示范围。 | 同库验证上一页、下一页、跳页、首末页。播放返回后恢复原页和位置。 |
| A4 分媒体库搜索 | 视频、音乐、图书的具体媒体库，按当前库搜索。首页和各总览页沿用原搜索范围。 | 使用同类型的两个库放入同名条目，只呈现当前库中的结果。验证三个媒体域、无结果和退出搜索后的来源库。 |
| A5 移除顶栏按钮 | 视频总览移除整个「全部库」选择控件，通过侧栏和现有库卡进库。各具体媒体库去掉「返回默认」，包括音乐库和图书库，保留系统返回。 | 手机和 Pad 核对视频总览与三个媒体域的具体库。验证库卡、侧栏和系统返回。 |
| A6 播放返回后列表跳动 | 播放完后回到具体媒体库的节目列表（海报墙），列表偶尔自行向下滑动。用户要求暂缓主动取样，先在正式包记录位置，日用发生后检查日志。 | 核对调试和 Release 构建包含记录代码、轮转上限、滚动回归。收到日用反馈后依据播放前、页面恢复、分页变化、手动拖动及程序滚动请求定位首差。 |

**效果图。** 用户认可翻页控件排列及去掉「返回默认」的方向，要求基于设备实拍局部修改。首批整屏生成稿撤回。新稿以装有原签名候选 `b0bff97d` 的 K60、Pad 实拍画面为底图，保留原有导航、工具、卡片布局和配色。取图使用虚构媒体的本机测试夹具。用户授权后已提交七笔。工作台取回五张 PNG，01 视频总览及 03 家庭录像翻页保留原 ID 待核账。专用项目分钟用量显示六笔，额外一笔尚未匹配原任务。五张已取件的工作台本地估算合计 0.329390 美元，两笔待核账继续预留 0.406456 美元。审阅稿以原始截图合成，逐像素验证改动区域以外与实拍一致。用户明确批准全部七张。原对照图及无损手机、Pad 独立 PNG 已按状态保存，位置及 SHA-256 见[定稿清单](F:/Develop/code_data/qa/aurorama-v207/A3-A5-20261212/revision-2/approved/manifest.json)。[查看七张对照稿](F:/Develop/code_data/qa/aurorama-v207/A3-A5-20261212/revision-2/review/index.html)。已按上述定稿实施并对照实拍。[验收证据](F:/Develop/code_data/qa/aurorama-v207/A3-A5-20261212/revision-2/93e5a21e/ACCEPTANCE.md) · [设备实拍底图](F:/Develop/code_data/qa/aurorama-v207/A3-A5-20261212/revision-2/baselines) · [工作台预览任务](F:/Develop/code_data/qa/aurorama-v207/A3-A5-20261212/revision-2/edit-previews.json)

**海报墙诊断。** 正式包使用 `Android/data/io.github.zhangwenkang.aurorama/files/diagnostics/` 下的 `video-grid-scroll.log` 和 `video-grid-scroll.previous.log`，各 256 KiB，后台写入。记录时间、匿名锚点、索引、偏移、加载状态、手动拖动及恢复请求。用户报告设备和大概发生时间后，使用 ADB 读取两个文件。短页触发的跳动已由本地夹具复现并修复，其他日用触发条件仍待对应诊断。

早期诊断代码通过 Libre Debug 构建、Libre Release Kotlin 编译和全仓 `ktfmtCheck`。手机端单测合跑 781 项时，六项 `VideoGridReturnJvmTest` 曾呈现旧版已记录的 Compose 超时。该组与新增轮转测试、位置记忆、缓存画面测试单独执行，共 21 项通过。[分组验证](F:/Develop/code_data/qa/aurorama-v207/A6/scroll-journal-focused.log) · [Release 编译](F:/Develop/code_data/qa/aurorama-v207/A6/scroll-journal-release.log) · [旧版超时记录](V205_TASKS.md) 合跑超时已在 `97a97253` 修复，见[当前状态](#当前状态)。

## Windows 范围、复用与架构

**目标环境**为本机 Windows 10 Pro 22H2 x64，Build 19045，RTX 3060 Laptop。已查到 WebView2 运行时，规划时 `dotnet --list-sdks` 未列出 SDK。技术会话先核对能在该环境工作的 .NET、Windows SDK 与构建组件。可安装 OpenAI 提供的 [winui-app 技能](https://github.com/openai/skills/blob/main/skills/.curated/winui-app/SKILL.md)，按 Win10 兼容性选用步骤。

**同一仓库维护两个原生客户端。** Windows 使用 C#、WinUI 3 和 MVVM。界面按桌面鼠标和键盘习惯重新设计，业务实现以已发布的 Android 行为和真实协议为准。若改用 Kotlin 与 Compose Desktop，可共享更多纯 Kotlin 源码，但现有模块还须拆分 Android 依赖，桌面系统功能仍需适配。已选 WinUI 路线优先满足用户确定的 Windows 原生风格。[WinUI 3](https://learn.microsoft.com/en-us/windows/apps/winui/winui3/) · [Compose Desktop](https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html)

| 已有成果 | Windows 实施边界 |
|---|---|
| 播放引擎、字幕及选轨经验 | 沿用同一上游 libmpv，随安装包携带固定版本 Windows x64 二进制。重新实现窗口渲染、事件和资源释放，替代 Android JNI 与 Surface 绑定。[当前绑定](../player/mpv-binding/src/main/cpp/render.cpp) |
| Jellyfin 协议及修复记录 | 复用鉴权、播放协商、进度写回、缓存隔离和 Range 续传的协议形状与测试数据。把脱敏请求、响应和预期结果整理成两端都能使用的样例。 |
| 歌词、字幕、队列和恢复规则 | 将已验证的 Kotlin 逻辑移植到 C#。用相同样例验证双语分组、点句落点、队列推进、字幕时序及同位恢复；两端共享预期结果。[双语样例](../modes/music/src/test/java/com/zhangwenkang/cinefin/music/data/lyrics/LyricsSamplesTest.kt) |
| 资源、阅读与本地数据 | 可取用适用的品牌资源、字幕文件、网页样式及阅读资源。Windows 对接 WebView2、原生文件访问、SQLite 迁移与凭据存储。验证 EPUB／TXT 分页和定位、PDF 按页读及 CBZ 按需解图。 |

| 分层 | 负责内容 |
|---|---|
| 桌面界面 | WinUI 页面、窗口、对话框、焦点、菜单和改键界面。鼠标、键盘、菜单与系统媒体键调用相同业务动作。 |
| 应用与业务 | 各功能的浏览、缓存刷新、账号作用域、阅读进度和下载状态。播放会话持有条目、集数、队列、位置、播放状态、音轨、主次字幕及延迟。 |
| 平台与数据 | Jellyfin 通信、SQLite、文件、凭据、播放器、阅读宿主、系统媒体控制、托盘和更新。界面通过统一播放器接口打开、暂停、定位、选轨和关闭。 |

**首版视频采用 libmpv 单内核。** 明确延期的是自动与手动跨内核切换。先验证内核重建后同片同位恢复，以及音轨、双字幕和延迟保留。若常用片源有可复现问题，并证明候选第二内核在同机同片上解决，再接入第二实现。技术样机至少验证直放、HLS、4K HEVC 10-bit、多音轨、ASS、定位后 PGS、外挂双字幕、本地离线文件与实际硬解／软解。在线转码依服务器能力与权限；记录位图副字幕重叠等真实边界。[mpv 手册](https://mpv.io/manual/stable/) · [Jellyfin 格式说明](https://jellyfin.org/docs/general/clients/codec-support/)

## Windows 产品图与桌面操作

第一批用首页、视频播放器、音乐双栏和阅读器确定原生桌面风格。风格批准后按下表出齐全图，逐张目检并保存本地。依据正式版实际路由、嵌套页、设置项、菜单和手势逐行登记 **安卓入口、Windows 鼠标入口、快捷键或焦点路径、图号、验收用例**。共享同一布局的操作可引用同一张图，菜单展开、设置变更和确认结果等可见变化补状态图。全套图明确获批后才开始 Windows 编码，包括技术样机。

| 图组 | 页面与操作 |
|---|---|
| 连接与账号 | 欢迎、服务器选择与地址增删、证书信任、用户选择、登录、凭据失效重登、切服及离线入口。 |
| 窗口与浏览 | 四个主页、桌面导航、媒体库及临时库、搜索与分类、收藏、集合、本地库、筛选排序、多选、右键菜单、返回后恢复位置。 |
| 影视与播放 | 电影、剧集、季、单集、人物详情；选集、队列、窗口／全屏／小窗、进度预览、章节、倍速、音轨、主次字幕、缩放、亮度与音量、缓冲、失败恢复和片尾。 |
| 音乐 | 建议、歌曲、专辑、艺术家、歌单及详情；迷你栏、双栏、整页歌词、多语言与双语、跟随、歌词导入编辑、悬浮歌词、队列排序、音效、输出信息及睡眠定时。 |
| 书架与阅读 | 导入、书籍详情、EPUB／TXT、PDF、CBZ，按格式覆盖翻页、滚动、双页、缩放、目录、搜索、书签、高亮、笔记、朗读和恢复进度。 |
| 下载、本地与管理 | 目录选择与扫描、失效文件、单项／批量下载、续传、失败与重试、层级列表、离线打开及删除确认；按账号权限覆盖服务器控制台、元数据管理。 |
| 设置与系统 | 已交付的客户端设置、主题、字幕与音轨语言、缓存、改键、托盘、更新、关于；覆盖离线、空内容、缓存、权限不足和可恢复错误。 |

- 长按菜单对应右键及可见的“更多”按钮；拖动可排序，菜单也可移动条目；支持 Ctrl／Shift 多选。
- 视频横滑对应进度条点击和拖动，快进快退有可点击按钮，双击画面切全屏。临时倍速提供可按住的按钮。音量、画面亮度、缩放提供鼠标控件。
- 歌词用滚轮浏览，单击带时间轴的行直接定位，语言与跟随在双栏内可达。阅读支持鼠标翻页、拖选文字和右键批注。
- 自定义快捷键按应用、视频、音乐、阅读分配作用范围；支持录入、清除、恢复默认和冲突提示。菜单显示实际绑定，文本框保留编辑按键。应用失焦后只响应系统媒体键。
- 默认最小化继续播放，点关闭完整退出。设置可选关闭到托盘，托盘菜单提供完全退出。设计检查常规窗口、半屏及放大显示；验收分别用纯鼠标和纯键盘走完播放、阅读、改键。

## 估算、交付与发布

| 阶段 | 人日 | 完成依据 |
|---|---:|---|
| Android 两项改动 | **4–8** | A1 手机与 Pad 实播和对图，A2 四页冷启、时序及身份隔离 |
| Windows 功能盘点与产品图 | 8–14 | 从发布版逐项映射，分批定稿，全套图获批 |
| Win10 技术验证 | 4–8 | 登录→播放及定位→双字幕→重建续播→退出并核对服务端进度；另验阅读重启、系统媒体键和安装升级 |
| 账号、窗口、缓存、媒体浏览 | 10–17 | 桌面导航、登录切服、四页缓存、搜索及详情 |
| 视频单内核 | 10–18 | 真实供流、字幕、队列、小窗与恢复 |
| 音乐 | 8–15 | 播放、曲库、完整歌词操作、音效及后台控制 |
| 阅读 | 10–18 | 各格式、阅读定位、排版、批注及朗读 |
| 下载、本地库、管理与设置 | 8–14 | 中断续传、离线打开、管理员功能、改键及持久化 |
| Windows 整体验收与升级 | 7–11 | 功能清单逐项验收，与定稿同状态对照，覆盖安装保留数据 |
| **Windows 合计** | **65–115** | 约 13–23 个单人工作周 |

以一名熟悉媒体客户端的工程师估算。实际排期在 Win10 样机完成后更新，重点观察复杂字幕、阅读批注和下载恢复。生图费用用工作台首批实付金额估算剩余图组；代码签名证书如需付费单列。两端独立排期。

Windows 交付 GitHub Releases 可下载的独立安装包。验证普通用户安装、平台正确识别更新、覆盖升级，以及账号、改键、下载索引和阅读记录保留。设备验收范围为 Win10 x64。Android 与 Windows 的发布操作均以用户当次授权为准。
