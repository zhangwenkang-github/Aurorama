# Aurorama 2.0.4 实施与验收

> **状态（2026-12-01）**。[生产服 E2 剧集详情修复](#生产服-e2-剧集详情修复)已通过 K60 双服验收，代码 `be707819`。旧快照升级、再次冷启动、从详情实播均已验证。缓冲排查已按用户意见收口；其他卡沿用原验收记录，发布另行授权。

## 下会话开工提示词

```
1. 角色与工作区：你是当任主负责人，使用 F:\Develop\code_data\work_tree\Aurorama\v2.0.4\Aurorama（codex/v2.0.4）。实现优先派 DeepSeek。
2. 开工读序：AGENTS.md → docs/PROJECT_PLAN.md 当前焦点 → docs/V204_TASKS.md 顶部 → 共享 Engramory 索引。
3. 现状：HEAD 以 git log 为准。E2 详情修复 be707819 已过两服 K60 实播和生产服再次冷启动；证据在 F:\Develop\code_data\qa\v204-e2-detail-1201。
4. 本会话任务：按用户新指定的卡开工。若接手 2.0.4 发布评估，首步核对本台账「发布条件」及 A/B/C 历史计数，并对齐候选包与设备版本。
5. 设计分权：沿用对应卡的定稿。E2 详情及本轮播放缓冲均已收口。
6. 门禁与纪律：见 AGENTS.md。K60 为 be707819，测试服 HTTPS/443、Exo、480p · 720 kbps。Pad 安装包为 42683409，沿用测试服、mpv/自动；两机均已停播。
7. 交接：按 AGENTS.md 更新台账。推送、打标签和发布均须获得本次授权。
```

### 生产服 E2 剧集详情修复

**修前复现（K60）**。从测试服切到生产服 HTTPS/443 后，沿《冰海战记》第一季 →「2. 剑」打开详情。旧包 `c4225165` 在本轮首次读取时显示《剑》。保留数据冷启动诊断包后，点同一行及“重试”均进入错误页，堆栈为 `JellyfinRepositoryImpl.getEpisode` 抛出“该条目不是可播放的剧集”。保持同一账号、服务器和集数，等缓存到期后回源，详情重新显示《剑》；再次冷启动又失败。

| 生产服同一 E2 | 列表条目 | 详情实时 GET | 旧版磁盘详情 |
|---|---|---|---|
| 条目 ID 指纹 | `d2d86213` | 请求与返回均为 `d2d86213` | 请求与内容均为 `d2d86213` |
| 类型 / 集数 | Episode，S1E2 | Episode，S1E2 | Episode，S1E2 |
| SeriesId / SeasonId 指纹 | `ed1c5c58 / cf9efe4e` | `ed1c5c58 / cf9efe4e` | `ed1c5c58 / null` |
| PlayAccess / 媒体源数 | 未返回 / 1 | Full / 1 | 未保留 / 未保留 |

**根因**。磁盘快照字段白名单漏掉 `SeasonId`，单集详情从快照恢复时无法构造带季归属的剧集。列表与播放队列按季请求，有真实季 ID 和媒体源，所以 E1 的“下一集”仍可播放 E2。实时详情和旧快照均有 4 个章节，且 `ParentId` 与真实季 ID 恰巧相同。诊断取自 App 原有请求，见 `F:\Develop\code_data\qa\v204-e2-detail-1201\shape.txt`、`refresh-shape.txt` 和 `device.jsonl`。

**修复与回归**。代码提交 `be707819`。快照保留 `SeasonId`、`SeasonName` 和 `PlayAccess`；旧详情快照缺少剧集或季归属时，仓库用当前服务器、当前用户和同一个条目 ID 前台回源，再写入完整归属。回归用例以 S1E2 的脱敏协议形状写入旧快照并冷开两次。交接版两例均在 `getEpisode` 抛出原异常，修后每例仅请求一次，保留 Full 和 None 两种权限。另有非剧集带季 ID 的反例，仍显示原错误。媒体源和播放地址继续由原有快照过滤规则处理。

**代码门禁**。全仓 `ktfmtCheck`、`:data:testDebugUnitTest`（543 项，失败、错误、跳过均为 0）、`:app:phone:assembleLibreRelease`、JNI 契约（8 个回调、41 个直接方法）通过。Graphify 已增量更新。K60 同签覆盖安装后，设备 APK 与本地 ARM64 正式包 SHA-256 一致，前缀为 `4dbb9bbdc23a`。正式包的 3 个 DEX 均已排除临时诊断标签。

**K60 真机验收**。保留原账号和旧快照覆盖安装。两服均在设置页确认 HTTPS/443 和同一账号，从《冰海战记》第一季点“2. 剑”，详情显示“冰海战记 - 第 2 集”和《剑》，再点“播放媒体”。下表中的每个时间点均同时采到标题 `S1:E2 - 剑`、媒体会话 PLAYING 和同集元数据。

| 服务器 | 播放器界面进度 | 复核 |
|---|---|---|
| 生产服 | 20:16 → 20:24 | 停播后冷启动，从第一季再次打开 E2 详情成功 |
| 测试服 | 00:01 → 00:20 | 确认 Exo、480p · 720 kbps 后停播 |

15:25 检查两机均无 App 媒体会话。Pad 本轮只读核对，已装包匹配归档 `42683409`。逐点记录与哈希见本轮 QA 目录的 `device.jsonl`、`handover.json`；修前红灯见 `red.xml`，修后见 `green-episodes.xml`、`data-tests.json` 和 `gates.txt`。

### K60 两服 E2 实播

2026-12-01，K60 正式 ARM64 包哈希匹配 `c4225165`。同一账号、Exo、设置「480p · 720 kbps」，两服分别确认 HTTPS/443。两次均在《冰海战记》S1:E2《剑》的 24:26 进度条点击 18:26。首个有效 UI 取同集标题、计时和媒体会话 PLAYING 同时出现的首次采样。全程未见播放器错误卡。

| 服务器 | 定位与首个有效 UI | 后续实播 |
|---|---|---|
| 测试服 | 14:07:45 点击，会话缓冲位置 1106.392 秒；14:07:55 首次采到 PLAYING、18:29 | 14:07:58 为 18:32，14:08:03 为 18:37，两点均在播放 |
| 生产服 | 14:14:15 点击；14:14:20 首次采到 PLAYING、18:26，会话位置 1106.403 秒 | 14:14:52 在 18:33 采到 PLAYING。前 15 次采样中 13 次为 BUFFERING，14:15:04 仅到 18:36。随后自动恢复，14:16:31、14:17:03 在 PLAYING 下分别为 19:19、19:50 |

**转码与请求证据**。测试服 13:49 回读 `HardwareAccelerationType=none`、`EnableHardwareEncoding=true`。同轮 E2 的 FFmpeg 日志从 18:25.104、第 368 片开始输出 HLS，编码器为 `libx264`，输出 960×540，命令无硬件设备初始化。K60 服务端会话的转码信息为 H.264/AAC、TS、592 kbps，音视频均重新编码；同一会话的 `PlayMethod` 字段却写为 `DirectPlay`。生产服 App 的“播放信息”列出源媒体 HEVC/FLAC、1920×1080，当前流 H.264/AAC、960×540、592 kbps。两端设备日志均采到各自服务器的播放协商与进度请求。本轮缺少 App 逐片 GET 的 HTTP 状态和耗时，生产服缓冲原因未经实测归因。用户按两机网络环境接受本轮播放表现。上轮 200 响应来自独立测试会话。

**入口与判定**。测试服从 E2 详情直接播放。生产服从第一季“2. 剑”进入详情报“该条目不是可播放的剧集”，重试仍复现；返回剧集播放 E1 后单击“下一集”，标题、队列索引 1/48 和实播均确认 E2。历史 QSV 设备初始化失败能解释测试服当时的 HLS 分片 500。Pad 原 MKV 慢读另见下文。此次没有稳定供流下 UI 误确认的证据，自然切核计数维持原值。

**设备与证据**。Pad `42683409` 本轮仅核对设置，14:01 确认测试服、mpv/自动、停播。K60 于 14:18 恢复测试服、Exo/480p · 720 kbps，14:19 确认进程已退出且无媒体会话。两机均确认同一账号、HTTPS/443。脱敏证据根目录 `F:\Develop\code_data\qa\v204-k60-e2-dual`，逐点 UI 见 `test-lead.jsonl`、`prod-lead.jsonl` 及 `k60-play.jsonl`；服务端取流见 `test-ffmpeg-readback.json`、`test-live-sessions.jsonl`，生产服当前流见 `prod-play-info.json`。

### 四路取流与播放器重构评估

Pad 43af8627，安装包归档 `42683409`，两组均为同一 libmpv、E2 原片、HEVC/FLAC 主轨、精确定位、MediaCodec 和 gpu-next/Android。四个 256 KiB Range 按原偏移有序交付。实测代理类的五项 JVM 契约通过，包括乱序、预读上限、取消换源、短读和响应范围校验。以下时间从本轮 seek 计，输入与输出以 MediaCodec 的目标 PTS 1106.022 秒对齐。末列为夹具中的实测播放时间。

| 组 / 轮 | 目标正文到达 | demux 末端（秒） | 目标输入 / 输出（秒） | 显示首帧 / restart（秒） | 后续推进（秒） |
|---|---|---:|---|---|---|
| 首组 1 | 90 秒实收 1,572,864 B | 1103.185 | 未到 / 未到 | 未见 | 无 |
| 首组 2 | 39.337 秒越过目标 | 1117.783 | 39.358 / 40.001 | 40.008 / 40.109 | 1108.024 → 1111.027 |
| 首组 3 | 57.097 秒越过目标，代理出口哈希匹配 | 1106.439 | 57.150 / 79.330 | 79.337 / 79.368 | 等待约 35 秒，仍为 1106.022 |
| 复核 1 | 90 秒实收 3,145,728 B | 1104.854 | 未到 / 未到 | 未见 | 无 |
| 复核 2 | 未打开目标偏移 | 0.597 | 未到 / 未到 | 片头 EOF，未见目标帧 | 回到 0.083 |
| 复核 3 | 73.960 秒越过目标，送入 mpv 的 4,205,727 B 哈希匹配 | 1111.808 | 73.978 / 86.139 | 86.143 / 86.159 | 1108.024 → 1111.027 |

首组 2 在离目标块末尾还有 11,423 B 时重新连接，按连接计算的哈希未覆盖完整目标段。复核组在 AVIO 层跨 HTTP 重连计算摘要。复核 2 的回调一度读到 `time-pos=1106`，同轮目标偏移、目标 PTS 和后续时钟均证明定位未完成。这个反例来自原生夹具，尚未在 App 上观测到相应的错误 UI。两组均未达到连续三轮门槛，保留现有正式源码与自然验收计数。

首组 2 在 seek 后 42.351 秒、45.375 秒采到两点推进，复核 3 分别在 92.180 秒、119.028 秒采到。复核 3 的原始日志同时留有完整正文哈希、目标帧和 `NETWORK_COMPLETED`。宿主解析器在处理交错日志行时退出，该轮 adb 退出码未单独保存。

**重构裁决建议**。2.0.4 保留双内核和现有界面，结束四路并发参数试错。同字节本地输入 1.553 秒就能恢复，重写内核、队列或控件不会补齐缺失的原片字节。值得收窄的是切核续播的确认规则：`PlayerViewModel.captureEngineSwitchSnapshot` 持有用户目标，`PlayerHolder.switchBackendInPlace` 迁移条目，`MPVPlayer` 处理当前源的 seek、restart 与 READY。若在稳定供流下再现错误确认，先用现有建队 fixture 固定“片头 EOF 或旧源回调不得确认目标”的契约，再将这几处的确认规则收敛到一个位置。保留音轨、字幕、队列和回滚原有验收。

**下一步与证据**。测试服 720 kbps 的 E2 HLS 清单中，1105.104–1108.107 秒的分片 HTTP 200，实收 180,856 B，解出 960×540 首帧。该位置的 App 实播已在上方[两服对照](#k60-两服-e2-实播)完成。QA 根目录 `F:\Develop\code_data\qa\v204-pad-seek-1106`，详见 `transport/parallel-reviewed.json`、`transport/parallel-measured-contract.json`、`transport/parallel/runs/20261201-131223/`、`transport/parallel/runs/20261201-131723/` 和 `server-audit/software-target-1106.json`。复核汇总从原始记录提取时间戳，也处理了原生与 Java 输出偶尔拼在同一行的情况。

**设备交接**。13:25 设置页与媒体会话分别核对两机，均为同一测试账号、测试服 HTTPS/443 且停播。Pad 为 mpv/自动，K60 为 Exo/480p · 720 kbps。末态见 `transport/parallel/settings/20261201-132406/events.jsonl`。

### Pad 原片供流对照

2026-12-01，Pad 43af8627，安装包匹配源码 `42683409`。测试服 HTTPS/443 的 E2《剑》MKV 从偏移 1048115784 起，读到第一个覆盖 1106 秒的视频块需要 4,205,727 字节。原片头、索引及目标窗口按原始文件偏移预取并校验。A、B 使用 APK 中同一 libmpv 与 FFmpeg、相同主视频/音轨、精确 seek、MediaCodec 和 GPU 输出。计数夹具在 Pad 记录底层 AVIO 实收正文，同轮按 seek 时刻对齐解码日志。B 从本地服务按 3 MiB/s 上限供原片字节，未接入 App 的外部字幕和 UI。

| 同轮观测 | A · 原测试服 HTTPS | B · 预备原片字节 |
|---|---|---|
| 目标 Range 实收 | 5 秒 261,756 B，30 秒 441,980 B，60 秒 802,428 B（19.1%） | 1.353 秒越过目标块末尾，实收 4,216,907 B |
| 主 demux 与硬解 | 缓存末端 1102.435 秒，报告 underrun。输入最高 1102.435 秒，输出最高 1102.101 秒 | 缓存末端已到 1110.613 秒。目标 PTS 1106.022 秒分别于 +1.356 秒输入、+1.517 秒输出 |
| seek 后首帧与 restart | 60 秒内均未观察到 | +1.523 秒显示首帧，+1.553 秒 restart，位置 1106.022 秒 |

直接由 mpv 打开原 HTTPS 的独立轮也等了 180 秒，缓存末端 1103.561 秒，仍无目标首帧。本卡定位到原 HTTPS 的目标字节交付过慢；现有测量尚无法把剩余时延细分到服务端读取、链路或客户端读请求节奏。继续保留非零续播与 READY 判定。

**取流试验**。FFmpeg 串行 256 KiB、复用连接，在计数夹具中一次于 6.945 秒 restart。通过正式 `loadfile` 文件选项复测，本地服务确实收到了 256 KiB 范围请求，1.674 秒 restart；原 HTTPS 的两轮分别观察 65 秒、55 秒，缓存均停在 1101.851 秒，均未见目标帧。对应局部修改仅归档于 QA 的 `fix/serial-range-trial.patch`，未安装或采纳。另用 Pad 的 Android HTTP 客户端四路并发、每段 256 KiB，23.631 秒收齐连续 4,205,727 字节，拼接 SHA-256 与相同范围的原片一致。此次验证了取回和拼接。后续播放复测见[四路取流与播放器重构评估](#四路取流与播放器重构评估)。

**服务器与不同片源**。测试服 Jellyfin 配置 QSV 且启用 HEVC 10-bit 硬解。第二集既有记录和本轮第三集《战鬼》在 720 kbps 下均为两级 HLS 清单 200、首片 500。E3 的 FFmpeg 日志显示创建 VAAPI/iHD 设备失败，退出码 187；同一 E3 中部 64 KiB 原片 Range 返回 206。此前 E2 临时软件转码产出可解码 960×540 分片，生产服 E2 的 576P 已实播 00:45 → 01:26。本轮未在生产服重测同偏移。此配置影响 HLS 转码，Pad 上述 A/B 均读取原 MKV。当时临时试验结束后已恢复 QSV。

**测试服软件转码复验（13:10）**。按本次授权，把独立测试服编码配置的 `HardwareAccelerationType` 从 `qsv` 改为 `none`。完整配置回读仅此一项有变化，两集测试后再次回读为 `none`。同一 720 kbps 协商下，E2《剑》和 E3《战鬼》的主清单、变体、首片均为 HTTP 200，首片分别实收 220,336 B、215,636 B，均解出 960×540 视频帧。两次临时转码和 QA 登录均已关闭（204）。可复核 `server-audit/software-persistent.json`。Pad 的 1106 秒试验读取原 MKV，另行验收。

**真机与交接**。Pad 仍使用 `42683409`，从 E2 详情用 Exo/自动起播，89 秒观察窗内 UI 从 18:26 推进至 19:46，无自然错误卡。未新增切核样本，累计一过两失。K60 `c4225165` 本轮停播，自然 0/3，历史受控恢复 1 次。两机均已核对同一测试账号、HTTPS/443，Pad 于 13:04 恢复 mpv/自动并停播，K60 为 Exo/480p · 720 kbps。见 `transport/natural/20261201-125834/` 与 `transport/k60-124856/`。

**复核入口**。QA 根目录 `F:\Develop\code_data\qa\v204-pad-seek-1106`。`transport/comparison.json`、`transport/meter/runs/` 保存完整时序，`transport/android-http/source-check.json` 验证原片对照哈希，`server-audit/audit-current.json` 保存测试服复核。早期原生夹具曾让临时认证头进入设备日志，后续夹具已过滤。归档文本经扫描未见相应认证形式，测试服复查该原生 QA 会话和设备记录均为 0。

## 2026-12-01 非零续播首帧

测试服 E2 原片，Pad，源码 `c4225165`。以切前 789000 ms 对齐同轮 `native-r2.json` 和 `pad-play.jsonl`。下表为北京时间。

| 时间 | 原生事件与 UI |
|---|---|
| 09:24:38.449 | Exo 错误卡单击改 mpv，E2，索引 1/48，切前 13:09。 |
| 09:24:43.025–43.030 | 第一次打开先出视频帧并完成 restart。09:24:46.176 采到 PLAYING、00:01。 |
| 09:24:49.088–49.106 | 发出 seek 789 秒并开始精确定位。09:24:52.634 至 09:25:08.756，界面多次显示 BUFFERING、13:09。本次打开未采到 seek 后首帧。 |
| 09:25:16.371–16.375 | 第二次打开也先出帧并完成 restart。09:25:20.797 界面仍为 BUFFERING、00:00。 |
| 09:25:21.104–23.990 | 再次 seek 789 秒，23.973 首帧，23.990 完成 restart。09:25:24.815 采到 PLAYING、13:09，之后 13:14、13:21。 |

原生日志给出了 seek 和出帧顺序。原记录未采集每帧 PTS，也没有 Kotlin `initialSeekTo` 调用时间戳；该调用与原生 seek 的对应依据为同版代码与目标值。媒体会话的 mpv 位置为 -1，目标落点由 seek 后首帧与随后界面推进共同支持。

源码 `42683409` 在当前文件加载完成时发起一次续播 seek。若 restart 先到，则由该回调发起。每个 restart 在进入 Kotlin 回调时采集 `time-pos`。只有当前源已收到 seek 事件，且该次 restart 的实测位置落在目标 2 秒内，才发布已确认位置、READY 和首帧。等待中改跳 0 会替换旧目标。

- JVM 夹具从正式建队、prepare 和 START_FILE 进入。旧实现对片头 restart 提前 READY。复核时还复现了排队回调读到更新的时钟、显式改跳 0 后接受旧目标。修正后，789 秒、794 秒、801 秒按序发布；零位、重试换代和改跳 0 也通过。两轮行为红测分别见 `player-local-initial-restart-red.xml`、`review-red.xml`，定稿会话规则 105 项见 `review-green.xml`。
- 原生夹具为 801 秒、每秒一帧的本地 MKV。K60 离线运行 APK 中的 libmpv。暂停时在两次 restart 分别取解码帧像素，0 秒读得 RGB(18,38,231)，789 秒为 RGB(236,17,11)，分别匹配原片两处预制颜色，随后时钟实际到达 790 和 791 秒。该构建的 `video-pts` 属性未返回值。该夹具使用内存视频帧，未测设备屏幕合成。
- 新源码全仓 `ktfmtCheck`、正式构建和 JNI 契约（8 回调、41 方法）通过。JUnit XML 为 player/local 721、player/core 112、app/phone 657，共 1490 项，失败、错误、跳过均为 0。graphify 已增量更新，沿用既有解析提示。归档双包已验签与复算哈希，清单位于 `F:\Develop\code_data\release-assets\2.0.4\42683409\manifest.json`。

本轮证据位于 `F:\Develop\code_data\qa\v204-b-initial-restart`。在 `native-fixture` 目录运行 `pwsh -File probe.ps1 -Apk <ARM64候选APK绝对路径> -VideoOutput null` 可复核解码帧。DeepSeek 完成初轮实现与取证后遇服务端 HTTP 402，负责人接手回调竞态、像素验证及最终门禁。

K60 的 720 kbps 供流预检于 09:50 复查。测试服原配置下，这一集的主清单、变体均返回 200，首个 TS 返回 500，未解出视频。预检使用独立 QA 会话并已退出。未新增 K60 自然切核样本。

**Pad 新包自然切核**。已核对 universal 与归档 `42683409` 的包哈希。`pad/runs/20261201-102859` 的自然卡为 E2、1013984 ms、队列索引 0/40，未点击。交接时的 `round-from-detail.py`（PID 29936）在 E2 详情报错后退出，仅写入测试服与 Exo/自动设置。现场为 MainActivity，无媒体会话。重新进入第一季、刷新列表并点「2. 剑」标题后出现正常详情，随后从「播放媒体」起播。详情错误的根因尚未确认。

| 北京时间 | 本次续接观测 |
|---|---|
| 10:42:37.296–37.638 | 测试服 HTTPS/443、Exo/自动，错误卡标题和媒体会话均为 S1:E2《剑》，切前 1013984 ms，队列索引 1/41。单击一次「改用 mpv 内核」。 |
| 10:42:41.411 | 首次切后 UI 采样，当前位置为「—」，右侧总时长为 00:00，会话为 PAUSED。 |
| 10:42:44.823–44.927 | mpv 先在片头出帧，首次 restart 报 0 秒。44.914 发出 1013.984 秒 seek，44.927 开始精确定位。 |
| 10:42:46.085 | 当前位置仍为「—」，总时长已为 24:26，会话为 BUFFERING。 |
| 10:42:47.365–47.373 | seek 后首帧已显示，随后 restart 报 1014.013 秒，距目标 29 ms。该值来自 restart 日志，未采集单帧 PTS。 |
| 10:42:50.291 → 10:42:57.323 → 10:43:04.998 | 首个有效 UI 播放时间 16:55，随后为 17:02、17:09。三次均为 PLAYING、E2，最后一次观察到 18:23。mpv 系统位置为 -1。 |

这是新包首轮通过记录。旧包 `c4225165` 的 3/3 与首次新包未点卡分别保留。证据在上述 QA 根目录的 `pad/runs/20261201-103059/continuation/`，查看 `pad-play.jsonl`、`native-timeline.json`、`native-restarts.json` 和 `final.json`。10:44:22 返回退出播放器，10:44:56 核实 Pad 为测试服 HTTPS/443、mpv/自动、无进程或媒体会话。

DeepSeek 已恢复可用，独立复核 K60 设置。10:48:08 的 `k60-final-check.json` 记录测试服 HTTPS/443、同一测试账号、ExoPlayer、480p · 720 kbps。核对期间未起播或改偏好。正常返回桌面后以 force-stop 结束残留缓存进程，最终无 App 进程或媒体会话。K60 自然 0/3、历史受控恢复 1 次。

### Pad 新包 1106 秒两轮复测

Pad 安装包与 `42683409` universal 归档哈希一致。两轮各自从停播状态、测试服 HTTPS/443、Exo/自动和 E2《剑》正常详情的「播放媒体」入场。自然卡上 UI 与媒体会话同为 E2，切前均为 1106000 ms、索引 1/48，各单击一次「改用 mpv 内核」。第二次入场遇到详情读取错误，重入系列和第一季后取得正常详情。

| 新包轮次 | 单击时刻 | 片头首帧 / restart @ 0 | 目标 seek / 精确 seek | 切后观察结果 |
|---|---|---|---|---|
| 第 2 轮（round-01） | 11:12:25.570 | 11:12:30.057 / 30.064 | 11:12:30.116 / 30.130，1106 秒 | 68.362 秒内采样 20 次，当前位置均为「—」，末次 11:13:33.581 仍为 BUFFERING。 |
| 第 3 轮（round-02） | 11:23:56.030 | 11:24:01.098 / 01.101 | 11:24:01.164 / 01.176，1106 秒 | 71.565 秒内采样 20 次，当前位置均为「—」，末次 11:25:07.243 仍为 BUFFERING。 |

两轮的 20 次采样各有 1 次 PAUSED、19 次 BUFFERING。总时长由 00:00 变为 24:26。两轮均未观察到目标 seek 后首帧、目标 restart、首个有效 UI 时间或两个后续推进点。第三轮在 11:25:07.595 结束观察，退出期间于 07.956 再次记录到 1106 秒 seek。两轮都返回 E2 详情并停播；目前无法判定停顿发生在供流还是解码。

新包三轮累计 1 过、2 失，连续三次门禁未过。脱敏证据目录为 `F:\Develop\code_data\qa\v204-b-initial-restart\pad\runs\20261201-followup-110156`。每轮的 `events.jsonl` 记录入场、单击与退出，`native-device-review.json` 保留设备日志时刻，`pad-play.jsonl` 可复核每次 UI 和媒体会话。安装包核对见 `preflight-verified/preflight-summary.json`。

11:28 复核两机均在同一测试账号、测试服 HTTPS/443，均无 App 进程和媒体会话。Pad 为 mpv/自动，K60 为 ExoPlayer/480p · 720 kbps。K60 本卡全程停播，自然切核仍为 0/3，历史受控恢复 1 次。末态见证据目录的 `final.json` 及 `final-state-verified/events.jsonl`。

### Pad 1106 秒供流与解码取证

两次失败和一次通过都先在片头 restart，再对切前位置发起精确 seek。通过轮的首个字幕 `lavf` 回扫到 0 后还记录了第二对字幕 seek，随后显示目标首帧。两轮失败也都出现第一对回扫。Pad 原始日志标明 `refresh track 0 (sub)`。主视频由 `mkv` 执行 seek。三轮按设备时钟对齐，UI 以实际 POSITION 文案和播放态为准。归档 `network.jsonl` 只有请求分类和时刻，缺少响应头和正文计数。

| Pad 目标 | 主视频和硬解实测 | seek 后结果 |
|---|---|---|
| 1013.984 秒 | 10:42:44.927 开始精确 seek，2.438 秒后显示首帧 | restart 位于 1014.013 秒，UI 依次 16:55、17:02、17:09 |
| 1106 秒，第 2 轮 | 11:12:30.119 跳到字节 1048115784，32.358 主 MKV 完成 seek。33.008 硬解输入 PTS 1101.851 秒。长间隔告警中最高 PTS 为 1102.727 秒，最长间隔 12.985 秒 | 后续完整统计窗有解码输出和丢帧，渲染计数为 0。未见目标首帧或 restart |
| 1106 秒，第 3 轮 | 11:24:01.175 跳到同一字节，03.676 主 MKV 完成 seek。04.193 硬解输入 PTS 1101.851 秒。长间隔告警中最高 PTS 为 1102.435 秒，最长间隔 14.513 秒 | 同样有输出和丢帧，后续统计窗渲染计数为 0。未见目标首帧或 restart |

两轮 seek 后均有两次 AImageReader 等帧超时。MediaCodec 的 PTS 只在长输入间隔告警时打印，不能据此还原所有输入帧。首个硬解统计窗跨过片头，含一次 Render。原始日志按 PID、设备时刻和组件脱敏保存在 `F:\Develop\code_data\qa\v204-pad-seek-1106\device` 的 `pad-history-filtered.json`、`pad-history-codec.json`。

**同源对照**。测试服 HTTPS/443，S1:E2《剑》，条目和原片指纹均为 `e19389b16c`。MKV 总长 1,399,777,483 字节。先按视频 cue 找到起始 cluster，再逐个解析完整 cluster 和视频块。下表的所需字节从该 cluster 开始顺序计至首个到达或越过目标 PTS 的视频块末尾，含交错的其他轨道。

| 目标 | 前一关键帧 → 目标帧 | 到目标块末尾的字节数 | Pad 单次开放 Range（限时 45 秒） | 同一 Pad 离线硬解 |
|---|---|---:|---|---|
| 1013.984 秒 | 1012.845 → 1014.013 秒 | 1,877,135 | 从 966816517 起，HTTP 206，实收 900,728 字节。7 个完整视频块，最高 PTS 1013.221 秒 | 281 ms 输出 1014.013 秒帧 |
| 1106 秒 | 1101.851 → 1106.022 秒 | 4,205,727 | 从 1048115784 起，HTTP 206，实收 867,960 字节。12 个完整视频块，最高 PTS 1102.435 秒 | 718 ms 输出 1106.022 秒帧 |

两份开放 Range 的 `Content-Range` 均从请求偏移到 1399777482，分母均为 1399777483。正文在 Pad 本机计数、计算 SHA-256，与电脑独立重取的同长度范围逐份匹配。1106 秒请求的 45 秒样本只覆盖目标块所需字节的 20.6%，最高完整包 PTS 恰与第 3 轮长间隔告警的最高 PTS 一致。另一处偏移也复现了慢传。该对照来自稍后的独立 QA 请求，缺少两次原 App 请求逐秒实收字节，仍无法把瓶颈分配到服务器、传输路径或 mpv 的读取节奏。

电脑分段取得两处完整原片窗口，逐段校验 206、范围和正文长度，将原 HEVC 包直接转封装。Pad 核对片段哈希后，使用与故障现场相同的组件 `OMX.qcom.video.decoder.hevc` 连续解码至目标。两处均得到 1920×1080、3,110,400 字节的输出缓冲区，SHA-256 前缀分别为 `a9f66853cf67` 和 `765922359532`。计时从硬解启动后开始，PTS 按片段首个同步样本映回原片。电脑 FFmpeg 独立得到相同的两处帧时间，RGB24 像素摘要见 `device/pc-offline-rgb.json`。这个对照覆盖了硬件解码，App 的 mpv、Surface、字幕及真实 UI 仍须在线验收。

独立电脑 FFmpeg 在线复核从同一偏移拿到 HTTP 206。该请求共向解码器转发 6,029,312 字节，该轮解出 4 帧。1106.022 秒帧的 RGB24 全帧哈希与上述离线转封装路径一致。较早一次电脑在线取帧超时，不同请求的端到端交付速度有波动。

证据根目录为 `F:\Develop\code_data\qa\v204-pad-seek-1106`。在 `device` 中查看 `pad-verified-*.json`（Pad 本机计数）、`frontier.json`（正文哈希与包 PTS）、`bounded/clips.json`（连续 cluster 与目标块）、`pad-offline.json`（硬解输出与耗时）、`remote-rgb-crosscheck.json`（电脑在线取帧复核）。运行 `python clip_probe.py --bounded` 和 `python decode_pad.py` 可复查片段与硬解。早期 `pad-range-*.json` 在 adb 转发后计数，未通过哈希复核，已剔除。两机 App 均停播，沿用 11:28 已核对的测试服与内核、码率。自然验收次数无变化。

本项目使用 mpv 0.41.0。上游精确 seek 从前一关键帧解码到目标，期间允许丢弃目标前帧。播放器在首帧送往视频输出并等待显示后才记首帧，初始加载也能触发 restart。这解释了为什么片头 restart、目标前丢帧及 UI 显示总时长均不能单独验收。整套播放器重写暂缓，保留双内核和现有真机门槛。[精确 seek](https://github.com/mpv-player/mpv/blob/41f6a645068483470267271e1d09966ca3b9f413/DOCS/man/options.rst#L295-L328) · [显示首帧](https://github.com/mpv-player/mpv/blob/41f6a645068483470267271e1d09966ca3b9f413/player/video.c#L1178-L1193) · [轨道刷新](https://github.com/mpv-player/mpv/blob/41f6a645068483470267271e1d09966ca3b9f413/demux/demux.c#L3684-L3714)。

## 2026-12-01 测试服原片自然错误卡

旧 Pad 的 `30a50fb2` 失败样本来自测试服 HTTPS/443、《冰海战记》S1:E2《剑》、自动不限码率，Exo 切前位置 793452 ms。改 mpv 后仍在 E2，计时却从 00:11 走到 00:33。旧样本缺实际传输记录。本轮沿用同一地址和码率，`c4225165` 入场前两机包哈希匹配且均停播。该集单一 MKV 的静态流返回 HTTP 206，4 MiB 样本解出 1920×1080 首帧。Pad 实播日志中同一条目和媒体源指纹均为 `e19389b16c`，路径为 HTTPS 静态流。测试服保持原 QSV 配置。

| Pad 切前位置 | 错误卡单击后的 E2 实播位置 | 恢复期间所见 |
|---|---|---|
| 289000 ms | 04:49 → 04:55 → 05:02 | 首次采到 PLAYING 时为 00:01，随后 mpv 执行 289 秒 seek。 |
| 789000 ms | 13:09 → 13:14 → 13:21 | 比旧失败点早 4.452 秒。先见 00:01，13:09 一度缓冲。第二次打开原片并 seek 后在 13:09 进入 PLAYING。 |
| 817000 ms | 13:37 → 13:45 → 13:51 | 先见 PLAYING / 00:00，随后 mpv 执行 817 秒 seek。 |

三轮均从单集详情点「播放媒体」，Exo 错误卡上 E2 队列索引均为 1/48，各点一次改 mpv。切后同集、最终恢复切前位置并持续推进，Pad 连续 3/3。三轮原生时序均有首帧先于目标 seek，控制条短暂显示片头时间。mpv 系统位置为 -1，落点以 UI 计时与原生 seek 交叉核对。第一轮后的手动拖动在观察窗内持续缓冲，退出时服务端保存 789000 ms，拖动后恢复实播仍待验。

K60 在 Pad 停播后进入同一测试服、同一账号的 E2 详情。Exo/自动以 909000 ms 起播，UI 15:11 → 15:45 → 16:32，会话稳定到索引 1/48。播放信息为 MKV、7.6 Mbps，协商条目指纹与 Pad 一致。约 90 秒窗口内未见错误卡，单击 0 次；本轮只计一次普通实播。

源码核对：[PlayerHolder.switchBackendInPlace](../player/local/src/main/java/com/zhangwenkang/cinefin/player/local/presentation/PlayerHolder.kt) 在建队时传入切前位置。[MPVPlayer](../player/local/src/main/java/com/zhangwenkang/cinefin/player/local/mpv/MPVPlayer.kt) 处理首次 `PLAYBACK_RESTART` 时先发布该次位置，再置 ready 并消费 `initialSeekTo`。下一步用 789 秒样本对齐首次 restart、目标 seek、目标位置首帧和 UI 发布顺序。

本轮逐点记录及脱敏日志在 `F:\Develop\code_data\qa\v204-b-natural-1201\result.md`。普通实播见[生产服续播记录](#2026-12-01-pad-与-k60-生产服非零续播)，K60 单次受控切核见[转码对照](#2026-12-01-k60-非零续播与转码对照)。

09:40 交接复核，两机无 App 进程及媒体会话，均选测试服 HTTPS。Pad 为 mpv/自动，K60 为 Exo/480p · 720 kbps，原 HTTP 地址保留。源码与两机 APK 均匹配既有 `c4225165` 验证版本，沿用慢 HLS 夹具、1486 项单测、格式、正式构建及 JNI 契约。

## 2026-12-01 Pad 与 K60 生产服非零续播

- **供流与账号**。用户确认只有生产服配置了硬解码。测试服当前编码选项仍为 QSV；08:21 同集两级清单返回 200，首片返回 500。上轮「恢复 QSV」指配置值复原。本轮两服编码配置均未改。两机正式包哈希匹配 `c4225165`；App 设置页核实同一生产服账号。Pad 的 E2《剑》HLS 主清单、变体与分片均见于生产服播放日志，576P 实播 00:45 → 01:26。
- **Pad（先测）**。Exo / 720 kbps 两次分别从 87000、167303 ms 续播。首轮 UI 01:33 → 02:36。次轮在 03:44 拖动，随后 PLAYING、250571 ms，UI 04:09 → 04:17 → 04:57。K60 退出后又以 Exo / 原始画质从 164679 ms 续播，UI 1080P、02:47 → 03:03 → 03:58。三轮均为 E2，未出现切核卡。
- **K60（与 Pad 错开）**。Exo / 720 kbps 前两轮起点均为 0。首轮间歇缓冲，实际推进到 00:13；第二轮拖动后实播 02:26 → 02:40。正常退出再入，媒体会话确认 E2、163843 ms，队列稳定为索引 1/48，UI 02:43 → 02:50 → 03:50。未出现切核卡。
- **计数与证据**。本轮普通实播 Pad 4 轮（含 1 轮 mpv 建点），K60 3 轮（含 2 轮零位）。错误卡单击 0 次，受控恢复新增 0。双机同环境非零错误卡切核各 0/3；上轮 K60 的 275000 ms 受控恢复单列 1 次。QA 目录 `F:\Develop\code_data\qa\v204-b-pad-1201` 下的 `result.md`、`preflight.txt`、`pad-play.jsonl`、`k60-play.jsonl` 可复核。K60 第二轮 UI 采样曾中断，拖动后的两个推进点已另取证。
- **末态与门禁**。两机均回到测试服同一账号，08:51 无 App 进程或媒体会话。Pad 为 mpv / 自动；K60 为 Exo / 480p · 720 kbps，App 重连后选中测试服 HTTPS，原 HTTP 地址保留，临时生产地址已从 K60 移除。源码与包未变，沿用已过的 1486 项单测、格式、正式构建、JNI 契约和慢 HLS 夹具。A/C/E 的遗留见下文。

## 任务

| 卡 | 目标与边界 | 验收 |
|---|---|---|
| A | 播放结束或退出后原位返回视频聚合、媒体库、剧集详情、季集列表。保留筛选和排序，就地更新进度与已看状态。 | 同一节目和行内偏移保持。返回后无整页骨架或回顶，已加载页前后可继续滚动。 |
| B | 跳转确认、拖动后恢复与实际进度。核查 ExoPlayer 和 mpv 的直放、HLS、暂停跳转、连续拖动、网络恢复和真正片尾。 | 最近一次跳转生效，播放或暂停状态保持。成功后真实位置和界面一致。故障停止转圈，可原地重试。 |
| C | 同一影片、片源、内核、字幕轨的主次能力稳定。核查有字幕实轨、连续拖动后选轨和切换失败。 | 解析期间可见识别状态。相同轨道稳定可选，失败时仍能播并保留先前轨道。 |
| D | 影视列表评分和更多菜单放图外。Pad 横屏详情动作统一移到海报下方。 | 明暗海报评分清晰，菜单权限和交互正常，横屏动作不遮头图。 |
| E | 走查手机和平板的音乐、阅读、下载和设置。 | 复现并处理高影响缺陷，其余记录入口。 |

## 修复前基线

- K60，2.0.3，测试服。视频聚合页可见《魔法使的新娘》《冰海战记》时打开《冰海战记》并起播，退出播放器再返回。列表先仅显示顶栏，稳定后首行变成《被狙击的学园》《乔西的虎与鱼》。
- K60，2.0.3，测试服。ExoPlayer 播放《乔西的虎与鱼》达到 `PLAYING`，位置 `4,750,079 ms`。拖到约 `3,620,116 ms` 后超过 25 秒仍为 `BUFFERING`，后续采样仍在约 1:00:20。
- Pad，2.0.3，横屏 2560×1600。《乔西的虎与鱼》详情动作条叠在背景图下沿，播放按钮中心约在 `(680,779)`，底板延伸到人物前景。候选版对照同片详情。

## 候选与本轮结果

- 工作树 `F:\Develop\code_data\work_tree\Aurorama\v2.0.4\Aurorama`，分支 `codex/v2.0.4`。主要提交 `e0e37309`（列表）、`450f348a`（界面）、`cb0c949c`（播放器）、`f83520e0`（独立媒体项兼容）。签名包来自 `f83520e0`，随后只调整了列表恢复文件的链式调用换行。
- `F:\Develop\code_data\release-assets\2.0.4\f83520e0\` 下有 ARM64 和 universal。ARM64 两机同包，82,870,377 字节，SHA-256 `C1F4118AA78E6FA3D2B8F40FE55CF1F0C317EA32DA637C471F1E612F555088E3`。universal 为 177,468,163 字节，SHA-256 `E76B63924A65A530CADDB899B12EB73352E10A1B605F109FBC3B0088368DA9E3`。两份签名均与 2.0.3 证书一致。
- `:data` 537、`:modes:film` 233、`:player:core` 112、`:player:local` 702、`:app:phone` 657，合计 2241 项，0 失败。正式构建、JNI 发布契约（8 个回调、41 个直接方法）和最后一次全仓 `ktfmtCheck` 各自通过。graphify AST 已更新。
- A（前次）· K60 视频聚合页，《魔法使的新娘》《冰海战记》在第二行可见。第一次实际播放到 2879 ms，退出播放器再退详情，两条卡片坐标逐像素相同，旧首项未出现。第 2、3 次也原位，但本次取证到的是 `BUFFERING`，两次只计作返回位置检查。Pad 从动漫库打开《冰海战记》，返回锚点坐标 `[2064,724][2198,814]` 一致，取证时为 `BUFFERING`。
- A（本次）· K60 / ExoPlayer，从视频聚合页打开《冰海战记》S1:E2《剑》。采到 `PLAYING` 及实播位置推进到 3451 ms，退出前停在 9100 ms 的缓冲点。退播放器及详情后，《魔法使的新娘》`[42,1739][279,1844]`、《冰海战记》`[556,1739][714,1844]` 与入场前一致，旧首项未出现。两次实播原位证据分属不同轮次，期间有仅缓冲的回合。另测《AURA ～魔龙院光牙最后的战斗～》时，位置与缓冲均停在 4,477,000 ms，退回锚点一致，仅计返回位置检查。
- A（本次）· Pad / mpv，动漫库内连续三次打开《冰海战记》S1:E2《剑》，每次都实际播放，并两级返回到同一节目行。《冰海战记》锚点三次均为 `[2064,724][2198,814]`，同排另外三项的坐标也一致。第 1 次播放器计时从 00:20 走到 00:34。第 2、3 次系统会话为播放中，分别以间隔 6 秒和 4 秒的画面采样确认视频帧变化。第 3 次控制条显示 00:25 / 24:26。剧集详情、季集列表及排序筛选等剩余分支待验。
- B · 已覆盖 READY 与超时同拍、HLS 重建期间暂停、旧会话陈旧回调等单测。旧版真机的拖动卡顿见上一节。候选版同片真实跳转和“进度假到片尾”尚未结案。
- B（本次疑点）· Pad mpv 同集第 2 回合，控制条两次显示 00:00 / 24:26。同回合稍后的系统会话为播放中，画面采样确认帧在变化。第 1、3 回合采到了正进度。复验时对齐视频帧、控制条时间和 mpv 位置采样，确认 00:00 持续多久，再做实际拖动与恢复复测。两机均观察到首播或播放间歇缓冲，现有证据无法定位到测试服、网络、内核或界面。
- C · 已覆盖 mpv 真实结构的 `track-list`、稳定字幕源身份、主字幕切换失败保留原轨等单测。旧版同片字幕能力跳变及候选版双机实轨仍待现场验收。
- D · Pad 横屏《乔西的虎与鱼》实测通过。播放键中心由头图内的 `(680,779)` 移到背景下方 `(140,995)`，下载、收藏、更多在同一独立区域。已按项目要求检查并删除基线和候选截图。K60 视频聚合卡的标题、评分和更多都在图外。Pad 其他详情形态仍需抽查。
- E · 旧版 Pad 已走查音乐、书架、下载、客户端设置入口。候选版各入口、实际操作与高影响问题待继续走查。

## 续验结果

- A · K60 在首轮候选上验证了动漫库、剧集详情和季集列表的三层锚点。Pad 季集 E2 行 [403,1386][2515,1431]、剧集季卡 [72,1306][206,1396] 退出后也保持。季集第二行、第一季卡和动漫库两条节目坐标均逐像素一致。本轮仅缓冲，沿用既有实播次数，新增结果只计返回位置检查。
- B · Pad / mpv，《冰海战记》S1:E2《剑》。播放中拖动从 01:27 跳到 06:38，随后到 06:39。暂停前后约为 09:23 / 09:24，暂停拖动后稳定于 10:24。两次快速连拖最后停在 04:57，仍为暂停，主动恢复后到 05:03。K60 / ExoPlayer，《乔西的虎与鱼》本轮未起播，约 40 秒后出现视频源加载失败和重试入口，未计为拖动复验。
- C · Pad / mpv 同集正常推进时，两条外部 ASS 轨经过数分钟仍为「识别中」，尝试选主轨后仍显示未分配。确认普通 mpv JNI 命令丢弃原生返回码，失败回调无法清理待识别轨。K60 / ExoPlayer 在另一样本看到真实简繁 ASS 轨，切繁体时保留简体主轨，未验证新轨渲染。
- 切内核 · K60《冰海战记》E2，ExoPlayer 续播 329000 ms 加载失败。错误卡点一次「改用 mpv 内核」后，标题、系统媒体会话和队列都变 E1，时间 00:00。mpv 建队先把所选条目放在原生位置 0，后续插入前置条目才对齐正式索引。沿用重映射保护挡掉建队期间的中间索引，新增 0→1→2 的回调回归。原维护 R1 的实例失败恢复代码本轮没有合入。
- D · K60《乔西的虎与鱼》评分 8.3 在图外，更多菜单可打开「编辑元数据」，仅查看菜单。Pad 横屏剧集、季和单集的操作条与已验电影一致，播放等动作在背景区域下方。
- E · 双机音乐歌曲表载入 349 首，K60《#Lov3》起播并推进到 2786 ms。下载空态及设置入口可达。《Anda's Game》和《attention_is_all_you_need》在首轮候选上分别观察到长时间转圈。代码已定位整本下载中间进度未透传、共享任务取消及通知异常可让阅读等待停滞。已补中间进度、共享取消、页面取消及通知抛错的回归用例。此前真机证据仍需区分远端响应、下载和逐页读取。

## 返修验证和接续

- 格式化提交 `d41f0a58` 仅涉及 ReaderRepositoryImpl.kt、BookDownloadNotificationTest.kt、ReaderBookDownloadProgressTest.kt。DeepSeek 在写 Gradle 问题报告时遇到沙箱拒绝，主会话复跑格式化成功并接手续跑门禁。初轮只失败一项 data 单测。DeepSeek 确认协程栈恢复会复制异常，提交 `ed2e275b` 将断言改为在原因链中核对原始取消异常，保留可重试 IOException 类型与文案断言。
- `ed2e275b` 门禁全绿。JUnit XML 为 data 541、player:local 705、app:phone 657，合计 1903 项，0 失败、0 错误、0 跳过；后两组在首次门禁实际执行，重跑命中 UP-TO-DATE。全仓 `ktfmtCheck`、`:app:phone:assembleLibreRelease`、`:app:phone:verifyMpvJniReleaseContract -Paurorama.universalApk=true` 均通过，保留 8 个回调和 41 个直接方法。graphify AST 已更新。日志位于 `$env:TEMP\aurorama-v204-rework-gates.log` 和 `$env:TEMP\aurorama-v204-rework-gates-rerun.log`。
- 新版 2.0.4（11）双包归档于 `F:\Develop\code_data\release-assets\2.0.4\ed2e275b\`。两份 APK 均为单签名者、v2 验证通过、证书 SHA-256 为 `e449c4aadde191a789fe72ca8f7ec5471547c21446ddc04e4b7b8b23cee155ff`，归档副本哈希复算一致。候选与首轮 APK 的 DEX 及 JNI 所在的 libplayer.so 内容均有变化。
  - ARM64，82,870,377 字节，仅 `arm64-v8a`，SHA-256 `47E8336F592C27DC27C8BBE902147A948B1BF5FC3914069CF8CF2001F19E84AA`。
  - universal，177,468,163 字节，`arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64`，SHA-256 `665E6BDB8BE4B245332508B62BD71EE3DAC693740378B22703B2D5CDDE308B9C`。
- K60 已覆盖安装 ARM64，Pad 已覆盖安装 universal。设备内 APK SHA-256 各自匹配。两机验收错开同片播放，完成后均退出播放器。真机证据 `F:\Develop\code_data\qa\v204-rework-ed2e275b\bc.md`。
- B · K60《冰海战记》S1:E2《剑》。ExoPlayer 从零位起播出现真实加载失败。点错误卡「改用 mpv 内核」后，标题、媒体会话和当前队列仍为《剑》，时间由 00:01 推进到 00:08。同集保留与实播恢复通过一次。329000 ms 的非零续播点及连续三次验收待复现。
- C · Pad mpv 同集。两条外部 ASS 结束识别，分别分配为主 `zh` 和次 `zh-Hant`，分配后实播从 01:27 到 01:40。第一条显示 `Sardinian`，与语言标记 `zh` 不一致。主次分配及持续播放通过一次，字幕渲染、失败保留原轨及连续三次仍待取证。
- 后续优先 B/C 缺证。A 的筛选与排序、E 的两本长转圈样本、B 的其余内核/播放方式矩阵继续按本台账验收。
- 后续走查按 [AGENTS.md 异常反馈](../AGENTS.md#异常反馈) 记录重复提示。优先从播放器加载、字幕选择与阅读下载的可恢复失败入手，核查有限自动重试、重试耗尽后的就地反馈及异常弹窗关闭入口。

## 本轮真机续验

- 2026-11-29，K60 ARM64 与 Pad universal 的设备内 APK SHA-256 分别复算匹配 `ed2e275b`。双机开工时播放器设置为 mpv。K60 测试后确认恢复 mpv 和自动串流码率。
- B · K60 / mpv 在《冰海战记》S1:E2《剑》落到 05:27，随后实际推进到 05:36。中间一次定位超时显示「播放器未确认本次定位，请重试」，点单次重试离开失败卡。退出后切 ExoPlayer，按正常入口续播。真实媒体会话为《剑》，`position=336000`、队列当前项 1，之后出现「无法加载视频源，请重试。」点一次「改用 mpv 内核」后，标题、媒体会话和队列均变到 E1，时间 00:00，观察约 20 秒未恢复 E2。非零位同集同位失败一次，既有零位实播通过仍计一次。已退出播放器后交接 Pad。代码初查发现 mpv 建队期间的尾部追加可清掉临时索引保护，签名包过滤日志未证实现场发生了这个交错。首个红测用非零 E2 建队、尾部 append 与临时索引 0 交错，核对 E2 身份和续播位置。定位记录见 `F:\Develop\code_data\qa\v204-rework-ed2e275b\b-switch-diagnosis.md`。证据见 `F:\Develop\code_data\qa\v204-rework-ed2e275b\k60-followup.md`。
- A · K60 选电影库后滚动进入《AURA ～魔龙院光牙最后的战斗～》，mpv 实际时间 00:24 → 00:40。退出播放器和详情后，电影库 16 项筛选仍在，《被狙击的学园》`[42,344][279,449]`、《乔西的虎与鱼》`[556,344][793,449]`、《AURA》`[42,1331][398,1436]`、《告白实行委员会》`[556,1331][912,1436]`与入场前一致。另测《乔西的虎与鱼》同一锚点归位，因只采到短暂时间与随后缓冲，仅计位置。排序和多页滚动待验。
- B · K60 将串流码率临时设为 480p / 720 kbps，重开《AURA》后播放信息显示 HLS（`master.m3u8`），当前流 592 kbps。ExoPlayer 会话停在 0 ms，先出现同一张可重试错误卡，点一次重试后再次出现，最终为 `ERROR/Source error`。这条 HLS 起播失败，HLS 拖动、网络恢复和真正片尾未获通过样本，临时偏好已恢复。另一次自动码率的 mpv 实播中暂停，定位到 05:35、06:02，媒体会话仍为 PAUSED，主动恢复后为 PLAYING、06:08。证据见 `F:\Develop\code_data\qa\v204-rework-ed2e275b\k60-a-hls.md`。
- C · Pad / mpv 同集第二轮，UI 时间 06:11 → 06:36，UI 树出现繁中台词，证明有可读字幕输出。同一轮面板确认两条外挂 ASS 分别在主 `zh` 与次 `zh-Hant`，面板打开时 UI 仍有实播台词。主轨仍误标 `Sardinian`。双轨分配与实播累计两轮，台词输出本轮确认。两轨分别出字、真实切轨失败保留原轨及第三轮尚缺。证据见 `F:\Develop\code_data\qa\v204-rework-ed2e275b\pad-c.md`。Pad 已退出播放器。
- E · Pad `Anda's Game` 从加载环进入漫画正文。冷开 `attention_is_all_you_need` 后连续约 2 分 36 秒只有转圈，无正文、进度或重试入口。下载页另有一条书籍 `Connection reset`，停于 2.09 / 2.11 MB，点一次该条重试后完成并占用 2.11 MB，未核实条目与长转圈样本对应关系。音乐菜单、下载及设置各核对入口。证据见 `F:\Develop\code_data\qa\v204-rework-ed2e275b\pad-e.md`。
- E · Pad 19:38:34 记录 `ReaderActivity` 退出超时，19:38:44 记录 `ReaderTtsService` 执行超时，随后出现系统 ANR 弹窗。超时早于打开第二本书。抓栈时主线程已回到消息循环，具体阻塞调用待追，相关 TTS 文件与 `v2.0.3` 一致。先在正文明示出现后做不启用听书的退出对照，再按需加入主动 TTS 启停。证据见 `F:\Develop\code_data\qa\v204-rework-ed2e275b\pad-reader-anr.md`。

## 2026-11-30 交错修复与续验

- B · `30a50fb2` 修复 `commitPlaylistState` 对 pending remap 的覆盖：同源尾部追加保留已有待对齐状态，真正换源清除；目标原生索引确认后正常跨集仍可推进 epoch。fixture 以 E2@336000 建队、START_FILE、restart 锚定、临时 0、append、再次 0、目标 1、正常 2 复现。旧逻辑红测 E1/index=0/position=null，修复后 E2/336000/epoch 与 initialSeekTo 均保留，正常 E3 转移通过。首版代理夹具在 prepare 前种位置，不用于非零位置验收；主会话修正后重新取得旧逻辑红测与修复绿测。
- B · 门禁：player:local 706、player:core 112、app:phone 657，共1475项，失败/错误/跳过均0；全仓 ktfmtCheck、assembleLibreRelease、JNI契约通过（8 callbacks / 41 direct methods）。graphify update完成，有既有解析器语法与社区命名警告。证据 `F:\Develop\code_data\qa\v204-b-switch-fix\result.md`；有效红测 `red-corrected.xml`、绿测 `green-playback-session.xml`、门禁 `gates-rerun.log`。DeepSeek发生SSE idle timeout后由主会话接手；未改派同模型代理。
- 双包 · `F:\Develop\code_data\release-assets\2.0.4\30a50fb2\manifest.json`。ARM64 SHA-256 `FD49FA7043D152A58FD714EC0FE1FE8A273232AC10DF9B121E8A8851DB7FFDE2`；universal `589150269BFD389FDA551AD8CD808F414C148E7B11030BBC23B4A4E58F5950C5`。大小分别82,870,377和177,468,163字节；ABI与旧候选一致。两包单签名者/v2校验通过，证书与旧候选一致。K60已覆盖ARM64且设备内哈希匹配，Pad暂仍旧包。fixture只能证明该交错足以导致症状，未声称捕获了旧K60实例的原生时间线。
- C · Pad/旧包 E2 新增 UI18:45→18:58 实播；tc/zh-Hant与zh双轨互换组合可见台词，zh仍错标Sardinian。切换均未报错，未覆盖失败保留原轨。稍后09:13暂停，恢复短暂BUFFERING后仍暂停，媒体键PLAY后也未取得推进；不能计连续三次通过，尚未证实与切字幕的因果关系。证据 `F:\Develop\code_data\qa\v204-pad-followup\result.md` 与 evidence 中 e2 XML。
- E · Anda首屏黑，翻下一页后DeepSeek确认漫画正文；不能仅据首屏空白判下载失败。正文后不启用听书正常退出，另两次开/退也无ANR（后两次未重新视觉核验正文，不计三次正文退出）。退出时ReaderTtsService分别约20/24/25ms内启动后销毁，旧超时根因仍未定。第二本23:56:27→23:59:23约2分56秒无正文/进度/重试，网络VALIDATED；“离线暂存”仅为进度同步状态，不证明设备断网。详见Pad result.md及日志。两张正文判断截图已删。
- A/B · K60原代理SSE超时，主会话停止其进程并接管。旧包电影临时聚合页16项，没有排序入口；AURA返回锚点一致，但控制条时间样本含跳变，暂不新增连续实播通过次数。证据保留 `F:\Develop\code_data\qa\v204-k60-matrix\`。主会话新包复验：Pad停止后K60正常入口以ExoPlayer续播E2，媒体会话position=553000/active item=1，之后PLAYING position=600172，UI10:14→10:28→11:42。错误卡未出现，不计错误卡切mpv成功；播放页设置面板未成功打开，也不计手动切核通过。新包实播退出后，动漫库冰海战记 [556,1419][714,1524] 与相邻三项坐标均保持。虽然滚动多屏，未取到后续网络分页证据（pageSize30默认initial load可覆盖90/93），多页分页与排序仍未通过。证据 `F:\Develop\code_data\qa\v204-b-switch-fix\k60-result.md`。
- 收尾 · 两机已退出并停止应用，K60媒体会话NONE，Pad无活动媒体会话；K60恢复mpv/自动码率，Pad仍旧包/mpv。无push、tag、Release。记忆无需新增：本轮状态与根因已落源码/台账，check与doctor通过（22行/1.7KB；已有长笔记提示未改）。

## 2026-11-30 新包续验与阅读定位

- **交接与构建** · 用户要求停止续验、写好文档和提示词后交接，未继续试验。源码 `b886d6fa`，工作区 `F:\Develop\code_data\work_tree\Aurorama\v2.0.4\Aurorama`，分支 `codex/v2.0.4`。新包归档 `F:\Develop\code_data\release-assets\2.0.4\b886d6fa\manifest.json`。K60 ARM64 SHA-256 `70c001ad323fdb295a4888d69255fcec622a8263d077134fbb6b42edcab05c22`；Pad universal `de5272c6af629f4a22c46455c3ef9da27fdd848ec447f62ae8b7c66cf6ec239d`；设备内哈希匹配，v2/单签名者/原证书/ABI均通过。正式包DEX无临时ReaderDiag1130，临时源码已恢复。
- **B 旧包真实失败与修复** · 两机先统一30a50fb2。Pad正常UI的E2@793452ms缓冲后出现真实错误卡，只点一次「改用mpv」；标题保住E2，但UI00:11→00:33，非零位置仍丢失。代码和有效红测定位到快照只取确认位置：Exo未READY时不能确认，待播放位置未进入快照，PlayerHolder把TIME_UNSET夹成0。`b886d6fa`新增internal `backendSwitchPosition`，优先显式位置、引擎确认，再取有当前条目的Exo缓冲/原生错误待播放位置，最后会话确认；不把意图当UI确认位置，mpv仍用自身锚定口径。未截取旧Pad运行时snapshot字段，旧实例的该字段值是结合状态/代码/红测推断，不能当原生抓包结论。
- **B 门禁证据** · `F:\Develop\code_data\qa\v204-b-device-1130\result.md`。有效红测 `snapshot-red.log/xml` 是11项中3项行为断言失败；绿测 `snapshot-green-rerun.log` / `snapshot-green.xml` 为13项全过，含额外IDLE边界。首轮 `snapshot-green.log` 为Kotlin可空返回编译失败，不作绿测。完整 `snapshot-gates.log` 通过714+112+657=1483项单测（失败/错误/跳过0）、全仓ktfmtCheck、assembleLibreRelease、JNI契约8回调/41方法。graphify AST更新完成，仍有既有解析器和社区命名警告。旧START_FILE/restart/尾部追加fixture未改、未单独重做。
- **B 真机口径** · K60在30a50fb2上两轮Exo E2实播：733019→754046ms、761613→785223ms，均队列项1，无错误卡；不能迁移为b886d6fa的切核通过。新包Pad第一轮零位缓冲，UI设05:34但媒体会话仍0，不计非零通过。随后mpv正常入口E2 UI05:37→05:55，退出后改Exo续播，采到PLAYING 357293ms；实际跳转后PLAYING 798208ms、active item1、UI13:18，无错误卡。新包错误卡非零同集同位仍缺，双机连续三次及其余直放/HLS/暂停跳转/真正片尾矩阵未收官。最后一次取证01:34；之后无观察窗口不能计真正片尾或额外推进次数。
- **A 新疑点** · 新包 `pad-prep-target.xml` 入场冰海战记`[2064,1200][2198,1290]`；mpv实播后返回动漫库，`20261130-013107-fixed-pad-prep-settings-return.xml` 同坐标附近变星之梦，header1-93/93。期间经过季2→系列→接下来E2，需先隔离为纯E2往返，并对齐分页载入前后，不能直接归因为本次位置补丁。控件1-93不替代真实后续HTTP分页证据，排序仍待验。
- **B/C 旧暂停证据复核** · `F:\Develop\code_data\qa\v204-pause-audit-1130\result.md`：09:13前存在显式seek，恢复后的取样前多次点击(1280,780)/(1280,800)落在播放/暂停按钮内。媒体键PLAY后10秒BUFFERING确实未取得推进，但最终PAUSED受取证tap影响，不能认定字幕交换自动暂停。后续用空白点唤控件、不复点中心键，单独对齐pause/seek事件。C真实失败保轨及连续次数仍缺。
- **E 跨层时间线** · `F:\Develop\code_data\qa\v204-reader-timeline-1130\report.md` / `reader-stages.log`。旧正式包无Timber调试树，SDK item GET只有开始记录。临时正式签名诊断包实测attention：01:09:18.823打开，.825命中2215244字节本地文件（无新下载）；UserData .828→19.180，item GET 19.180→19.445；19.450开始文档解析，19.456识别PDF，19.870完成15页，19.871 UI Ready（约1048ms）。UI随后显示第14/15页。未作正文视觉核验，不计正文退出次数；旧长加载本轮未复现、根因未定，不据此修下载/PDF/TTS。诊断源码/包已撤出正式候选，Pad最终是b886d6fa。
- **执行异常与设备收尾** · 读取证代理发生SSE idle timeout后保留 `v204-reader-timeline-1130-agent.log`，停止进程由主会话接手；B代理交付K60证据后转Pad阶段3分钟无新执行，主会话停止并接管，未声称其本轮已报SSE。未反复重派。07:06两机force-stop且媒体会话不再列出App；两机mpv/自动码率。所有截图均未使用。无push/tag/Release；共享记忆无新增（事实已在源码/台账/QA），检查结果见收口报告。

## 2026-11-30 迟到完成回调返修

- **真实失败与边界** · QA `F:\Develop\code_data\qa\v204-resume-1130\result.md`。开工复算两机b886d6fa；Pad Exo/自动码率正常UI E2@114272ms自然错误卡，单击改mpv后标题/媒体会话成E1，不能把01:54当mpv确认位置。独立诊断包复现两代loadfile(E2)各47条建队命令，PROP0→PROP1清pending→新START_FILE→PROP0逻辑提交E1→FILE_LOADED→restart0/114281ms；未采原生path，不能断言真实播放E1文件。诊断源码及包均已撤出最终候选。
- **返修与纠正** · 中间48150f40通过1484项门禁但Pad同入口仍错映射E1；只防drainInFlight不足，不能计修复通过。生产recoveryScheduler与loadfile共用commandHandler，250ms检查可能等耗时命令返回后才执行；早先“已执行drain后才完成”只是一个夹具交错，非原生时刻证据。最终9084c433保留该守卫，并在成功完成时失效旧deadline generation、重挂START_FILE观察窗口；250ms数值与有界重试不变，复用现有机制。
- **有效红绿和门禁** · drain-red-final.xml为1项/1行为失败，drain-green-final.xml为99项绿；续修deadline-red.xml为1项/1行为失败（loadfile成功/建队后旧期限仍发stop），deadline-green.xml为100项绿，均含START_FILE/restart/114272ms锚定及正常E3转移。deadline-gates.log BUILD SUCCESSFUL in 4m50s，全仓ktfmtCheck、player:local716+player:core112+app:phone657=1485项（失败/错误/跳过0）、assembleLibreRelease和JNI8/41均过。图谱再次AST更新，既有解析/无符号/社区命名提示仍在。
- **最终双包** · `F:\Develop\code_data\release-assets\2.0.4\9084c433\manifest.json`。ARM64 SHA d4162c0b8696db1cecf767c87e9f8344e3be820618a351f0932afd487ebdaea4；universal a4c3bec38cfd3b39e3be39c7d562fbe9314d6a42599388ce879e338b0d1b4be4。签名v2/单签名者/原证书、ABI、归档复算及DEX无诊断标记均过；K60/Pad已覆盖各自包并复核设备内哈希（9084-device-hashes.json）。
- **新包真机仍失败** · Pad第一轮Exo正常非零实播123203→144220ms/active item1，UI02:41→02:58、有字幕台词，无错误卡，不计切核。08:12:47正常退出再播E2，08:13:58为BUFFERING275742ms/active item1，随后真实错误卡；08:14:16仅点一次改mpv，08:14:25媒体会话已E1，08:14:55 UI E1/04:35/28:26。9084c433仍不通过，门禁/夹具不能替代该失败。K60本轮只升级和偏好核对，未起播；双机连续三次尚缺。两机随后核对mpv/自动码率并force-stop，final-device-state.json证明无App会话。
- **下轮架构取证** · 先补最新9084的命令/期限动作理由、action/native/playlist-entry ID及脱敏源身份映射；旧native-diagnostic.log来自b886加日志，不能充作新包时间线。现有完成回调在accepted后即发布follow-ups，而START可能尚未被MpvSourceEventGate接纳。扩现有pre-arm production seam到E2非零三项队列，观察被拦首代与重挂替代代的建队发布，锚定START/restart/正常跨集；是否绑定到已归属START/FILE_LOADED须据新红测和现场裁定，此项仍是假设。
- **A限定证据** · 本轮b886d6fa首轮E2实播5867→14875ms后，库内冰海战记[2064,728][2198,818]及同排三项逐像素保持，只新增一次。SDK日志真实发出startIndex0/limit90及startIndex90/limit30请求，未采响应，不能算分页完成。后续混有早期滑动/旧坐标误入其他节目的一轮不作回归裁决。A93项锚点、C失败保轨、E旧长加载/正文等原缺口均未销项。

## 2026-11-30 START归属发布返修

- **工作区与实现** · `F:\Develop\code_data\work_tree\Aurorama\v2.0.4\Aurorama`，分支`codex/v2.0.4`，源码提交`8d3e2a6c`。最终仅改MPVPlayer.kt及PlaybackSessionRulesTest.kt。follow-ups从accepted完成回调移到已归属START/FILE_LOADED后单次发布；归属前索引在入口捕获并拒绝；每次replace重设映射保护。250ms值未改，TTS未改。DeepSeek独立CLI实际provider=deepseek/model=deepseek-flash，产出测试；主会话终止代理后接手，未发生本轮SSE、未交付最终root-cause.md。日志`deepseek-agent.log`。
- **9084原生证据范围** · QA根目录`F:\Develop\code_data\qa\v204-start-1130`。`native-timeline.log`来自9084仅加日志包，不是8d3修复包。Pad正常mpv新会话E2@123671ms：首代entry1/native1 START deliver=0，accepted仍未归属；完成后250ms排空，第二代entry2/native2归属START；FILE_LOADED后restart先0，再123.707秒/nativePos1。起初单项队列followups=0，后续真实追加为48项；本条不是错误卡切核47条重复建队现场。旧b886重复建队现场仍为旧证据。临时诊断源码和安装包已撤出最终候选。
- **红绿与门禁** · `red-final.xml`以最终确定性production seam对照9084源码，1项/1行为失败，包含两代提前建队、owned START后临时0误提交E1、275742ms位置丢失；走完START/restart和E3转移后汇总裁定。`green-session-final.xml`101项零失败。`gates.log`4m28s成功，`test-summary.json`：player/local717+player/core112+app/phone657=1486，失败/错误/跳过0；全仓ktfmtCheck、assembleLibreRelease、JNI8callbacks/41methods通过。graphify更新26831节点/81772边，既有5文件解析、57文件无符号及社区命名提示保留。
- **正式双包与安装** · `F:\Develop\code_data\release-assets\2.0.4\8d3e2a6c\manifest.json`。ARM64 SHA256 `611652844ce59cfc2807b8e8496c3db2452039f28b603ceb17ae32851f2cc8b7`；universal `4563cb8e9e5a64082eaa9335cb96098f801d4e642ab4a29db204e62e88256231`。签名v2/单签名者/原证书、ABI、归档复算通过，DEX/native无新诊断标记；`fixed-device-hashes.json`证明两机安装匹配。无push/tag/Release。
- **修复包K60 HLS错误卡** · 12:52:38 Exo/480p720kbps正常E2续播219000ms；12:53:43真实错误卡，12:53:49会话ERROR/Source error、48项、E2/index1。约12:54:32仅点一次改mpv；12:54:37及12:54:56标题/会话仍E2，但PAUSED→BUFFERING、position=-1，未确认同位恢复或实播，不计完整通过。随后退出。低码率入口由正常App设置选择，未人为破坏服务。
- **修复包K60自动码率** · 恢复自动并选Exo。12:59:53零位正常起播，13:00:33曾有错误卡；工具点前按钮已消失，未执行切核，Exo自然恢复25927→39391ms。正常手势定位134535ms后实播至215506ms。重进E2详情，13:04:19非零232508ms续播，有限观察10轮无切核按钮，13:05:36会话PLAYING304457ms、E2/index1、48项，`k60-last-instant-switch.log`。这些不计错误卡切核通过。动漫临时集合曾切列表/标题升序，随后新路由回到网格；未作A验收。
- **设备与停止现场** · Pad在修复包上未起播，偏好最后核对为mpv/自动；K60最后由本会话设置为Exo/自动。用户额度收口时已无观察脚本或DeepSeek进程。23:44:54停止前K60会话为ERROR/Source error、position0、metadata空、队列0；13:05至23:44之间没有连续取证，不能据末态推断发生原因。23:44:55两机force-stop后无App媒体会话，见`*-handoff-stopped.txt`。两机仍8d3正式包，无诊断包。
- **未验证事实** · 8d3在Pad的真实播放/错误卡切核未验；K60完整非零同集同位切核尚无通过证据；双机连续三次和A/C/E原缺口未销。9084及更早包的失败/通过次数不计入8d3。无本轮正文视觉验收，无截图。共享记忆未写入：状态及证据已在仓库和QA；check/doctor通过22行/1.7KB，既有长笔记提示保留。

## 发布条件

- A、B、C 各需旧版任一真机的故障证据，或可重放的真实协议及回调数据。候选版在 Pad 和 K60 对核心复现路径各连续三次通过。
- 通过构建、格式检查、相关模块单测和 JNI 发布契约。候选为 2.0.4（11），校验证书、ABI 和 SHA-256。
- 走查与证据按 [AGENTS.md](../AGENTS.md) 执行。旧版记录见 [2.0.3 台账](V203_TASKS.md)。上传与发布按 [发布计划](RELEASE_PLAN.md) 执行。

## 2026-12-01 mpv 初始化与慢 HLS

- **Pad 启动崩溃**。8d3e2a6c 正式包从《冰海战记》E2 详情点播放，00:13:34 原生线程 SIGABRT。系统 exit-info 为 APP CRASH(NATIVE)。R8 映射把最先抛出的 monitor-enter 空指针定位到 MPVPlayer.kt:630 的 synchronized(initialCommands)。旧构造字节码先 addObserver（1005），后写 initialCommands（1522）；新构造先写锁（1156）和 surfaceHolder（1336），再注册观察者（1348）。音频焦点注册一并延后。
- **K60 慢 HLS**。旧 8d3 正式包 Exo / 480p·720kbps 的 E2 零位自然错误卡，日志见 SocketTimeoutException。单击改用 mpv 后媒体会话 BUFFERING/-1；16.022 秒内计 65 次 HTTP 读取主动中断和 65 次结束，另一窗口 156 行打开清单日志均为同一主机/路径指纹。已主动停播。不同统计窗口不能拼作同一请求计数。
- **JNI 修复与对照**。c4225165 将新建条目的 loadfile replace 改为命令前排空旧事件，将新事件留在 libmpv 队列，待 Java 取得 entry ID 并完成归属登记再交付。复播既有索引仍用命令后屏障，250ms 参数未变。QA 的 probe.ps1、MPVLib.java、probe.jar 使用 APK 原生库和设备回环 HTTP；接收请求后扣住清单，检验 FILE_LOADED 前的同 entry、新 generation START。Pad 旧包红，新库连续三次绿；归档正式包在 K60 也绿。此夹具并非完整 App 非零切核验收。
- **新包现场**。Pad mpv/自动从 E2 详情正常起播一轮，UI 1080P、00:34→00:44，总长 24:26。媒体会话 position=-1，最近的原生崩溃记录仍为旧包。正常返回详情后已 force-stop。K60 新包 Exo / 480p·720kbps，E2 详情遇临时读错，点一次重试恢复；已停在详情，播放入口可见，本包本轮未点 K60 播放。
- **门禁与产物**。全仓 ktfmtCheck、player/local 717、player/core 112、app/phone 657 项单测零失败/错误/跳过。正式构建、JNI 8/41 通过。通过 universal 开关补打双包并验签、ABI、SHA-256 和旧诊断标记；设备内哈希与归档吻合。图谱已增量更新，既有解析提示仍在。QA：F:\Develop\code_data\qa\v204-mpv-init-1201。产物：F:\Develop\code_data\release-assets\2.0.4\c4225165\manifest.json。两机完整非零错误卡切核、连续三次及 A/C/E 遗留待验。无 push、tag、Release。

## 2026-12-01 K60 零位错误卡与 HTTP 500

- K60 和 Pad 的机内包哈希与 `c4225165` 归档吻合。K60 设置页为 ExoPlayer、480p · 720 kbps。Pad 停播。K60 从《冰海战记》S1:E2《剑》详情点一次播放，播放器标 576P，计时 — / 24:26。Exo 从缓冲到自然错误卡均为 0 ms，卡上会话为 ERROR、队列项 1/48、标题《剑》。
- 00:57:15 单击一次「改用 mpv 内核」。切后 UI 与媒体元数据仍为《剑》，错误卡可见，控制条 — / 00:00，会话由 PAUSED/-1 到 BUFFERING/-1、队列为空。观察 35.2 秒未取得实际播放内容、非零恢复点或两个推进点，B 的完整通过次数未增加。
- Exo 的首个源错误含 SocketTimeoutException。切后旧主清单指纹 7bd9b2b260d7 相关日志两行，另一清单指纹一行，随即 HTTP 500 / Failed to open。窗口内主动中断与 reason 2 结束标记均为 0 次。旧包 16.022 秒内各 65 次。本轮没有复现旧包的高频取消，未定位服务端 500 的具体请求或原因，保留现有源码。
- 已正常退出到 K60 E2 详情，K60 残留 NONE、speed=0 的空队列会话，Pad 会话栈为空。脱敏时序及计数见 `F:\Develop\code_data\qa\v204-mpv-init-1201\b-k60-1201\evidence.md` 和同目录 `samples.jsonl`。

## 2026-12-01 K60 非零续播与转码对照

- **真实入口**。两机机内包匹配 `c4225165`，Pad 停播。K60 设置页初始为 mpv / 720 kbps。从测试服 E2《剑》详情以 mpv / 自动档实播 03:56 → 04:03 → 04:11 → 04:19，正常退出，服务端保存 275000 ms。详情出现「播放媒体」和「从头播放」。还原 Exo / 480p · 720 kbps，从正常播放入口恢复，会话确认为 E2、275000 ms、队列索引 1（共 48 项）。
- **原配置样本**。Exo 首错 07:55:49.564 为 SocketTimeoutException，服务端 07:55:23 已在同集第 91 个视频分片失败。07:56:31 自然错误卡上单击改 mpv，至 07:57:15 标题仍为 E2、会话 -1，未观测到推进。切后手机收到 HTTP 500，服务端对应第 0 个分片。两份 FFmpeg 日志均为 Intel QSV 在 `init_hw_device vaapi` 初始化 iHD 失败（-542398533，进程退出 187）。单击后观测窗内主动取消与 reason 2 均为 0。上一轮零位样本也已对到同集第 0 片和相同硬件错误。用户已确认测试宿主未配置硬解码，仅生产服配置硬解。此轮日志说明测试实例尝试调用不可用的硬件路径。
- **Jellyfin 12.4.0 接口与源码**。测试服同集使用简化能力表、720000 bps 和 180 秒起点，`POST /Items/{id}/PlaybackInfo` 返回 200，媒体源带 HLS 主清单，PlaySessionId 与清单匹配。官方 12.4 仅对非 HLS URL 附加 StartTimeTicks。App 在 `PlaylistManager` 选择转码 URL，`PlayerHolder.switchBackendInPlace` 把已有 MediaItem 和独立快照位置交给 mpv，两个内核都依赖同一分片。另查到 `JellyfinRepositoryImpl` 的开始和进度上报固定写 DirectPlay，本轮以真实 HTTP 和 FFmpeg 判定转码。[12.4 请求体处理](https://github.com/jellyfin/jellyfin/blob/v12.4/Jellyfin.Api/Controllers/MediaInfoController.cs) · [12.4 HLS 地址生成](https://github.com/jellyfin/jellyfin/blob/v12.4/MediaBrowser.Model/Dlna/StreamInfo.cs)
- **同集转码对照**。相同码率和能力表，各自重新协商。硬、软两轮主清单与变体清单均为 HTTP 200。QSV 第 0 片为 500。软件转码第 0 片为 200，取得 220712 字节 MPEG-TS，解码出 960×540 首帧。08:00:28 仅改测试服 HardwareAccelerationType，08:01:09 把测试服编码配置选项还原为实验前的 QSV 值，编码配置全字段回读与实验前一致（摘要 `b65d7a5c82c626aa`）。未使用生产服。
- **独立受控真机样本**。第二轮 Exo 在原配置下自然报错。临时恢复供流后，08:00:38.936 在 E2、ERROR、275000 ms 处仅点一次改 mpv。08:00:48 界面为 04:35，随后 PLAYING 时为 04:38、04:44、04:47，错误卡消失，标题与会话元数据均为《剑》。mpv 会话位置值为 -1，退出后服务端保存 289000 ms。K60 受控通过一次，原环境连续三次仍缺。
- **证据与门禁**。QA `F:\Develop\code_data\qa\v204-b-api-1201`。`server-old.txt`、`server-device.txt`、`server-control.txt` 为脱敏服务端时序。`ab.txt` 记录配置、响应和解码。`device/switch.jsonl` 与 `device/controlled.jsonl` 记录两次独立单击。K60 已恢复 Exo / 480p · 720 kbps，停在 E2 详情，还有一条 PAUSED、空队列的会话。Pad 无会话。设备交接见 `device/result.md`。源码未变，复用慢 HLS 夹具、1486 项单测、格式、正式构建及 JNI 门禁。
