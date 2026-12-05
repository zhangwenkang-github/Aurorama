# 极光幕 · 发布流程（RELEASE_PLAN）

> 建线：W71（2026-10-05）｜维护：发布负责人｜适用：1.0.0 起的 GitHub Releases 署名 APK
> 路线（用户 2026-10-05 拍板）：**自用为主 + GitHub 开源发布**；国内商店 / Google Play 后续再议，本波不做商店材料。

> **播放器核心发布门（2026-11-09，强制）**：候选包含播放器、媒体目录、字幕或音乐播放变化时，
> 必须先按 `docs/TEST_PLAN.md` §8 执行 `PLAYER_CORE_RELEASE_MATRIX` 并满足
> [播放器发布门 ADR](adr/0008-player-core-release-gate.md)。任一行 `NOT_RUN`、任一开放 P1 或高频主流程 P2 时不得制作
> Release notes、截图、资产或进入用户最终验收；`PASS_WITH_GAPS` 不覆盖播放器核心。

---

## 1. 发布物

| 产物 | 说明 | 面向 |
|------|------|------|
| `Aurorama-<version>-universal.apk` | 全部 ABI 的整包（armeabi-v7a / arm64-v8a / x86 / x86_64） | 兼容性优先 / 不确定机型 |
| `Aurorama-<version>-arm64-v8a.apk` | 仅 arm64-v8a 分包（体积约一半） | 主流 64 位手机 / 平板 |

- 两个 APK 均为 **release 签名**；`applicationId = io.github.zhangwenkang.aurorama`（debug 包为 `.debug` 后缀，可与 release 共存，数据互不影响）。
- 版本号：`versionName` 走语义化（`1.0.0`），`versionCode` 每次发布 **+1**；定义在 `buildSrc/src/main/kotlin/Versions.kt` 的 `APP_CODE` / `APP_NAME`。
- 升级规则：同一服务器 / 设备的正式包必须**同签名**（换 keystore 会导致无法覆盖安装，只能卸载重装）。

## 2. 签名（keystore）

| 项 | 值 |
|----|----|
| 密钥文件 | `F:\Develop\codex_work\.release-keys\aurorama-release.jks` |
| 类型 | PKCS12 · RSA 4096 · 有效期 10000 天 · alias `aurorama` |
| 证书 SHA-256 | `E4:49:C4:AA:DD:E1:91:A7:89:FE:72:CA:8F:7E:C5:47:15:47:C2:14:46:DD:C0:4E:4B:7B:8B:23:CE:E1:55:FF` |
| Gradle 配置 | 仓库根 `keystore.properties`（**gitignored，不入库**） |

`keystore.properties` 字段（密码只由 Gradle 读取，**任何日志 / 汇报 / 文档不得回显密码内容**）：

```properties
storeFile=F:\\Develop\\codex_work\\.release-keys\\aurorama-release.jks
storePassword=***
keyAlias=***
keyPassword=***
```

- `app/phone/build.gradle.kts` 在配置阶段检查该文件：存在且四字段齐全 → release 变体启用签名；缺失 / 不完整 → 打印提示并跳过签名（产物为未签名 APK，构建不中断）。staging 变体保持不签名。
- **备份**：keystore 与 properties 必须离线备份（至少云盘 + 本地各一份，分开存放）。密钥丢失 = 无法再发布可覆盖安装的升级包。

## 3. 构建

```powershell
$env:JAVA_HOME='F:\Develop\Android\Android Studio\jbr'

# 发布包（universal + 4 个 ABI 分包）
.\gradlew.bat :app:phone:assembleLibreRelease '-Paurorama.universalApk=true' --console=plain
```

- 产物目录：`app/phone/build/outputs/apk/libre/release/`
  - `phone-libre-universal-release.apk` → 上传时重命名为 `Aurorama-<version>-universal.apk`
  - `phone-libre-arm64-v8a-release.apk` → 重命名为 `Aurorama-<version>-arm64-v8a.apk`
  - 其余 ABI（armeabi-v7a / x86 / x86_64）分包按需使用，默认不上传。
- `-Paurorama.universalApk=true` 只控制是否额外打整包；不加参数时只产出 ABI 分包（日常构建更快）。

## 4. 签名验证（发布前必过）

```powershell
& 'F:\Develop\Android\AndroidSDK\build-tools\37.0.0\apksigner.bat' verify --print-certs <apk>
```

- 期望 `certificate SHA-256 digest` = 上表证书指纹（十六进制小写形式 `e449c4aa…e155ff`）。
- 期望 `apksigner verify` 至少通过 **v2** 方案（本项目 minSdk 28，v2 足够；v1 关闭）。

## 5. GitHub Release 步骤

1. **打 tag**（由负责人在用户全检通过后执行）：

   ```powershell
   git tag -a v1.0.0 -m "Aurorama 1.0.0"
   git push origin v1.0.0
   ```

2. 打开 <https://github.com/zhangwenkang-github/Aurorama/releases> → **Draft a new release** → 选择 tag `v1.0.0`。
3. 上传两个 APK（步骤 3 的两个文件，按 `Aurorama-1.0.0-universal.apk` / `Aurorama-1.0.0-arm64-v8a.apk` 命名）。
4. **粘贴 Release notes**：正文直接用 `docs/RELEASE_NOTES_v1.0.0.md`（中文草稿；含亮点 / 安装说明 / 签名指纹 / 已知限制）。简版模板（按需增删）：

   ```markdown
   ## 极光幕 · Aurorama 1.0.0

   首个公开发布版本：第三方 Jellyfin 客户端（手机 / 平板），基于 Findroid 改造，GPL-3.0。

   - 影视：ExoPlayer + FFmpeg + libmpv 双内核、libass 特效字幕、手势体系、Trickplay / 片头尾跳过
   - 音乐：歌词（逐字 / LRC）、EQ / ReplayGain / 交叉淡化、后台与锁屏播放
   - 阅读：EPUB / PDF（搜索 + 批注）/ CBZ
   - 下载 / 离线：自研断点续传引擎、离线媒体库；本地媒体库（SAF）

   安装：Android 9（API 28）及以上。包名 `io.github.zhangwenkang.aurorama`。
   完整改动见 commit 记录；隐私说明见 PRIVACY。
   ```

5. 发布前自检：待上传 APK 的 SHA-256 / 体积与 §7 记录一致（`Get-FileHash`）。
6. 发布后自检：Release 页面两个 APK 可下载、大小与本地一致（见 §7 体积记录）、`apksigner verify --print-certs` 通过且指纹 = §2。

## 6. 版本号规则

- `versionName`：语义化 `MAJOR.MINOR.PATCH`（新功能 +MINOR、修复 +PATCH、不兼容变更 +MAJOR）。
- `versionCode`：**每次发布 +1**（单调递增，不跳号、不复用）；改 `Versions.kt` 后同步更新本文件 §7 的体积 / 版本记录。
- tag：`v<versionName>`（如 `v1.0.0`）。

## 7. 记录

| 版本 | 日期 | versionCode | 构建命令 | universal | arm64-v8a |
|------|------|-------------|----------|-----------|-----------|
| 1.0.0 | 2026-10-05 | 1 | `assembleLibreRelease -Paurorama.universalApk=true` | 163.1 MB | 73.9 MB |
| 1.1.0 | 2026-10-07（Q 波后重建） | 2 | `assembleLibreRelease "-Paurorama.universalApk=true"` | 163.2 MB | 74.0 MB |
| 1.2.0 | 2026-10-07（候选＝发布对象） | 3 | `assembleLibreRelease "-Paurorama.universalApk=true"` | 163.3 MB | 74.1 MB |
| 1.3.0 | 2026-10-18（最终） | 4 | `assembleLibreRelease "-Paurorama.universalApk=true"` | 163.6 MiB | 74.4 MiB |
| 2.0.0 | 2026-11-24 | 7 | `assembleLibreRelease verifyMpvJniReleaseContract "-Paurorama.universalApk=true"` | 169.0 MiB | 78.8 MiB |
| 2.0.1 | 2026-11-26 | 8 | `assembleLibreRelease verifyMpvJniReleaseContract "-Paurorama.universalApk=true"` | 169.1 MiB | 78.9 MiB |
| 2.0.2 | 2026-11-27 | 9 | `assembleLibreRelease verifyMpvJniReleaseContract "-Paurorama.universalApk=true"` | 169.1 MiB | 78.9 MiB |
| 2.0.3 | 2026-11-28 | 10 | `assembleLibreRelease verifyMpvJniReleaseContract "-Paurorama.universalApk=true"` | 169.2 MiB | 79.0 MiB |

**2.0.3 发布资产校验 · 发布对象（2026-11-28 · 2.0.3 体验修复波次 A–E + QA 返修 F1–F6；分支 `codex/v2.0.3`，发布点 `0735849c`；本表为上传口径）**

| 文件（上传时改名） | 体积（字节 / MiB） | SHA-256 |
|--------------------|--------------------|---------|
| `Aurorama-2.0.3-universal.apk`（构建产物 `phone-libre-universal-release.apk`） | 177,432,455 / 169.2 | `09bd602c67cd235ae0f84d4d1f733f3b85055e81f907cb0b7407b12504a2650c` |
| `Aurorama-2.0.3-arm64-v8a.apk`（构建产物 `phone-libre-arm64-v8a-release.apk`） | 82,834,669 / 79.0 | `ebf3d987450cf313fc8bced24819ce0bad92832573af401c148091adfe6309aa` |

- 内容 = 用户实测 11 项体验修复（播放内核死锁自愈 / 首页返回静默刷新 / 详情入口归位 / 播放器界面 / 更新下载根因等）+ 找茬复审返修 F1–F6，详见 `docs/RELEASE_NOTES_v2.0.3.md` 与 `docs/V203_TASKS.md`；版本号 **2.0.3 (10)**。
- `apksigner verify`：两份均 v2 通过、证书 SHA-256 = `e449c4aadde191a789fe72ca8f7ec5471547c21446ddc04e4b7b8b23cee155ff`（与 §2 一致）。
- 门禁（2026-11-28 窗口真跑）：全模块单测 0 败（含 phone 641 / music 500 / Update 37+83）+ `ktfmtCheck` 全绿 + `assembleLibreRelease`（7m24s / 410 tasks）+ `verifyMpvJniReleaseContract` PASS。
- K60 真机取证 10/11 项 ✅（详见 V203_TASKS 状态块）；**Pad 砖态终验 ✅**：43af8627 自 2.0.2(9)（处于"切内核后再也无法播放"死锁态）`install -r` 覆盖 → 起播成功（mpv 出帧 + PLAYING 持续）；K60 升级 E2E ✅（2.0.2(9)→2.0.3(10) 数据保留 `firstInstallTime` 不变、首页渲染、crash 缓冲空）。
- 发布用副本在 `F:\Develop\code_data\release-assets\2.0.3\`（与构建产物哈希一致）。**已发布 2026-11-28（用户授权）：本地 master 先对齐发布点 `0735849c`（发布纪律）→ push master `d7ff30a7..0735849c` + 分支 `codex/v2.0.3` + tag `v2.0.3` → [GitHub Release](https://github.com/zhangwenkang-github/Aurorama/releases/tag/v2.0.3)「极光幕 / Aurorama v2.0.3」双 APK；发布后自检：重新下载两资产 SHA-256 复核（结果见 V203_TASKS 状态块）。**

**2.0.0 发布资产校验 · 发布对象（2026-11-24 · V2 W0–W9 全波次；分支 `codex/v2-integration`；本表为上传口径）**

| 文件（上传时改名） | 体积（字节 / MiB） | SHA-256 |
|--------------------|--------------------|---------|
| `Aurorama-2.0.0-universal.apk`（构建产物 `phone-libre-universal-release.apk`） | 177,255,732 / 169.0 | `841dd9d1cc1f9b33ed4e9632659ba1676a95252f1c80a6f30b1b2fd4c0530999` |
| `Aurorama-2.0.0-arm64-v8a.apk`（构建产物 `phone-libre-arm64-v8a-release.apk`） | 82,657,946 / 78.8 | `e211ec5b1238b9584cd1147e10a1c34e78ce92049869cef0d4bdfa91367c0825` |

- 内容 = 2.0 全波次（Lumen 设计体系 / 下载引擎稳定性重写 / 离线降级与写补偿 / 音乐·阅读·搜索增强 / 设置反馈收口，详见 `docs/RELEASE_NOTES_v2.0.0.md`）；版本号 **2.0.0 (7)**。
- `aapt2 dump badging`：universal 为 `io.github.zhangwenkang.aurorama` / `versionCode=7` / `versionName=2.0.0` / minSdk 28 / targetSdk 36。
- `apksigner verify`：两份均 v2 = true（v1 = false）、单签名者；证书 SHA-256 = `e449c4aadde191a789fe72ca8f7ec5471547c21446ddc04e4b7b8b23cee155ff`（与 §2 一致）。
- 门禁（2026-11-24 窗口真跑，含 `--rerun` 补跑）：10 模块单测 **3463 / 0 / 0 / 0**；`ktfmtCheck` 全绿；`assembleLibreRelease`（6m59s / 410 tasks）+ `verifyMpvJniReleaseContract` PASS（8 callbacks / 41 direct methods）。
- T9 全域回归 R1–R11 全绿（K60/Pad，证据 `F:\Develop\code_data\qa\w9-t9\`；结论与裁定见 `docs/V2_W9_TASKS.md` 状态块与裁定登记）。
- 发布面冒烟 ✅（2026-11-24）：K60 `8e875894` 装 arm64-v8a、Pad `43af8627` 装 universal，均 `install -r` 自 1.4.1(6) 覆盖 Success（签名一致）；首页 / 详情 / 播放 10s（K60，UI 55:16→55:30 推进）/ 媒体库 / 下载页全绿；双机 0 FATAL / 0 ANR；`versionName=2.0.0` / `versionCode=7` / 无 DEBUGGABLE 核验通过。
- 发布用副本在 `F:\Develop\code_data\release-assets\2.0.0\`（与构建产物哈希一致）。**已发布 2026-11-24（用户当场授权）：分支 `codex/v2-integration` 推送至 `312209a6`、tag `v2.0.0`、[GitHub Release](https://github.com/zhangwenkang-github/Aurorama/releases/tag/v2.0.0)「极光幕 / Aurorama v2.0.0」双 APK（首次含资产上传遇 GitHub 502，拆为先建 Release 再分次传资产）；发布后自检 ✅（重新下载两资产，SHA-256 / 体积与本表复核一致）。**

**2.0.1 发布资产校验 · 发布对象（2026-11-26 · 2.0.1 W0–W5 全波次；分支 `codex/v2.0.1`；本表为上传口径）**

| 文件（上传时改名） | 体积（字节 / MiB） | SHA-256 |
|--------------------|--------------------|---------|
| `Aurorama-2.0.1-universal.apk`（构建产物 `phone-libre-universal-release.apk`） | 177,352,347 / 169.1 | `98a9c7e772f41f7434796259f1313db693fe86803d31b40f63b4e7f2a822c686` |
| `Aurorama-2.0.1-arm64-v8a.apk`（构建产物 `phone-libre-arm64-v8a-release.apk`） | 82,754,561 / 78.9 | `2ed789ad5fe30382e74cf534dfd11347a9099b120a6f791edcd43378df534d66` |

- 内容 = 2.0.1 修复与打磨波次（音乐模块重塑 / 播放器竖屏收尾 / 主题还原 / 更新链路等 24 卡，详见 `docs/RELEASE_NOTES_v2.0.1.md`）；版本号 **2.0.1 (8)**。
- `aapt2 dump badging`：arm64 为 `io.github.zhangwenkang.aurorama` / `versionCode=8` / `versionName=2.0.1` / minSdk 28 / targetSdk 36。
- `apksigner verify`：两份均 v2 通过、证书 SHA-256 = `e449c4aadde191a789fe72ca8f7ec5471547c21446ddc04e4b7b8b23cee155ff`（与 §2 一致，发布门证据 `qa/w5-release/`）。
- 门禁（2026-11-26 窗口真跑）：10 模块单测 **3583 / 0 / 0 / 0**；`ktfmtCheck` 全绿；`assembleLibreRelease` + `verifyMpvJniReleaseContract` PASS（8 callbacks / 41 direct methods）；双机自 2.0.0 覆盖安装冒烟 0 FATAL / ANR。
- 发布用副本在 `F:\Develop\code_data\release-assets\2.0.1\`（与构建产物哈希一致）。**已发布 2026-11-26（用户授权）：分支 `codex/v2.0.1` 推送 + tag `v2.0.1`（@`d463e64b`）+ master `--force-with-lease` 对齐 `312209a6`（W0-D3 决议落地）+ [GitHub Release](https://github.com/zhangwenkang-github/Aurorama/releases/tag/v2.0.1)「极光幕 / Aurorama v2.0.1」双 APK；发布后自检 ✅（重新下载两资产，SHA-256 / 体积与本表复核一致）。**
- 发布后 K60 升级 E2E（2026-11-26）：检查更新→AVAILABLE→更新说明渲染 ✅（debug 2.0.0/7 等效包取证）；同包降级装回 2.0.0 被 Android 15 拦截（release 非 debuggable），安装路径以发布门覆盖安装冒烟作证。**发现既有缺陷 U1：应用内「下载更新」自 `a45bd4df` 起死锁必败（v1.4.1/2.0.0/2.0.1 同病，非本版回归），裁定 2.0.2 热修首修**，详见 `docs/V201_TASKS.md` 状态块。

**2.0.2 发布资产校验 · 发布对象（2026-11-27 · 2.0.2 W0–C9 全波次；分支 `codex/v2.0.2`，发布点 `d7ff30a7`；本表为上传口径）**

| 文件（上传时改名） | 体积（字节 / MiB） | SHA-256 |
|--------------------|--------------------|---------|
| `Aurorama-2.0.2-universal.apk`（构建产物 `phone-libre-universal-release.apk`） | 177,334,707 / 169.1 | `2278091e75f1ba727660a2d168c52f397dca4be6c95491aec348d55338ce4e63` |
| `Aurorama-2.0.2-arm64-v8a.apk`（构建产物 `phone-libre-arm64-v8a-release.apk`） | 82,736,921 / 78.9 | `095f5d086c3d3fc615e5dceb299c054750e6e2f3f22c095895b5c7f00d077970` |

- 内容 = 2.0.2 UI 重构 / 热修波次（U1 更新下载死锁热修 + D1–D6 设计系统整改 + C9 回归 + 发布卡顺带两小卡，详见 `docs/RELEASE_NOTES_v2.0.2.md`）；版本号 **2.0.2 (9)**。
- `apksigner verify`：两份均 v2 通过、证书 SHA-256 = `e449c4aadde191a789fe72ca8f7ec5471547c21446ddc04e4b7b8b23cee155ff`（与 §2 一致）。
- 门禁（2026-11-27 窗口真跑）：`assembleRelease`（6m33s / 410 tasks）+ `verifyMpvJniReleaseContract` PASS（8 callbacks / 41 direct methods）；core 538 / phone 619 / music 496 单测 0 败；`ktfmtCheck` 全绿。
- **已发布 2026-11-27（用户四步一次性授权）：分支 `codex/v2.0.2` 推送 + master 快进对齐 `312209a6..d7ff30a7`（发布纪律）+ tag `v2.0.2`（@`d7ff30a7`）+ [GitHub Release](https://github.com/zhangwenkang-github/Aurorama/releases/tag/v2.0.2)「极光幕 / Aurorama v2.0.2」双 APK；发布后自检 ✅（重新下载两资产，SHA-256 / 体积与本表复核一致）。**
- 发布后 K60 升级 E2E（2026-11-27）：自 2.0.1(8) `install -r` 覆盖升级 Success（数据保留，`firstInstallTime` 未变）；`versionName=2.0.2` / `versionCode=9`；冷启动 + 首页 / 视频 / 音乐 / 书架渲染 ✅；严格 FATAL/ANR 过滤为空；检查更新页显示「已是最新版本」（v2.0.2 即 latest，口径正确）。观察项：设备并存旧 debug 包（未清理）；更新页网络往返无日志侧证据（UI 文案作证）。

参考：同基线 debug（arm64-v8a）约 143 MB —— release 经 R8 混淆 + 资源压缩后约 73.9 MB（约 −48%）。

**1.3.0 发布资产校验 · 发布对象（2026-10-18 · W78–W83 + EXP19/EXP20；master `813542f`，代码合并 `ffd079c`；本表为上传口径）**

| 文件（上传时改名） | 体积（字节 / MiB） | SHA-256 |
|--------------------|--------------------|---------|
| `Aurorama-1.3.0-universal.apk`（构建产物 `phone-libre-universal-release.apk`） | 171,582,604 / 163.6 | `db6ae7974eeb2909ff26dd959db2daa0afa72c497268fca4715ba94c99ae71f7` |
| `Aurorama-1.3.0-arm64-v8a.apk`（构建产物 `phone-libre-arm64-v8a-release.apk`） | 78,000,626 / 74.4 | `5f066205a1558ef3528b9674ed45a418c719f74ccbb0778dcad3cb38fe809c98` |

- 内容 = W78–W83（音乐面板 / 队列 / 歌词、书籍手势与 EPUB、播放器手势、搜索返回栈、媒体库刷新与家庭视频进度）+ EXP20 字幕轨道自由分配 / 交换与面板重构 + EXP19 PDF/CBZ 全本共享缩放 / 顶栏单入口 + EXP19 音乐歌词页 / 歌曲栏整改与点击歌词恢复跟随；版本号 **1.3.0 (4)**。
- `aapt2 dump badging`：两份均为 `io.github.zhangwenkang.aurorama` / `versionCode=4` / `versionName=1.3.0` / minSdk 28 / targetSdk 36；universal ABI = arm64-v8a + armeabi-v7a + x86 + x86_64，arm64 分包仅 arm64-v8a。
- `apksigner verify`：两份均 `Verifies`、**v2 = true**、单签名者；证书 SHA-256 = `e449c4aadde191a789fe72ca8f7ec5471547c21446ddc04e4b7b8b23cee155ff`（与 §2 一致）。
- 构建：最终 master `813542f` 执行 `assembleLibreRelease "-Paurorama.universalApk=true"` 成功（5m05s / 399 tasks；日志 `release-1.3.0-evidence/final/release-build-corrected.log`）；合并态门禁 **1113 / 0 / 0 / 0**（8 模块），代码合并 `ffd079c` 的 Build / Format / Unit Tests 三路 success；`813542f` 为 docs-only，路径过滤未触发新 CI。
- 安装：Pad 5 `43af8627` 装 universal（`lastUpdateTime=2026-10-18 08:28:45`）、K60 `8e875894` 装 arm64-v8a（`08:28:40`）；均 `install -r` 保留数据，`versionName=1.3.0` / `versionCode=4`，pkgFlags 无 `DEBUGGABLE`。
- **发布面冒烟 ✅**：字幕面板打开并把 `zh` / `zh-Hant` 两条 ASS 文本轨设为主 / 次后交换成功；PDF `Anda's Game` 125% 从 23/24→24/24 保持，CBZ `futuristic_tales` 150% 从 4/4→3/4 保持；音乐 `Victory` 手动滚动歌词后点击“军队正激战”，position 129.2 s→169.3 s 且保持 PLAYING；播放与阅读基本链路正常；双机 0 FATAL / ANR。
- 发布用副本在 `.planning/cinefin-expansion/release-1.3.0-evidence/final/Aurorama-1.3.0-*.apk`；旧候选哈希不再作为发布对象。**已发布 2026-10-18：tag `v1.3.0` + [GitHub Release](https://github.com/zhangwenkang-github/Aurorama/releases/tag/v1.3.0) + 双 APK；发布后下载资产的字节数、SHA-256、v2 签名与证书指纹复核一致。**

**HISTORY · 1.4.0 早期签名候选（2026-10-25 · 代码候选 `d18ed56`，已被最终发布取代）**

> 本段只保留 2026-10-25 的中间候选证据。1.4.0 已于 2026-11-02 正式发布，最终构建源、
> tag、Release、双 APK 和已知残余风险以 `PLAYER_PLAN` §48.6.73 与
> `F:\Develop\code_data\qa\w90a2-release-assets-user-acceptance-20261102` 为准；
> 不得把本段旧候选哈希当作当前发布对象。

| 文件 | 体积（字节） | SHA-256 |
|---|---:|---|
| `Aurorama-1.4.0-arm64-v8a.apk` | 78,988,950 | `5A55855BE36FB39C755DAE6E2B8A5FBBD1F0C9E287F12B16E1AF8F5A7EB65EE2` |
| `Aurorama-1.4.0-universal.apk` | 172,570,928 | `E07D7DD8D27779619CCE3AF4540450209161317F29AE4F3BA8F53C121E711F00` |

- 包名 `io.github.zhangwenkang.aurorama`、versionCode 5、versionName 1.4.0、minSdk 28、targetSdk 36；arm64 仅 `arm64-v8a`，universal 含四 ABI；v2 证书 `e449c4aa…e155ff`。
- 版本 / 构建 / APK 级断言与独立 QA 已通过；8 模块 JVM `223 XML / 1505/0/0/0`、安全定向 26/26、格式与 phone debug 通过。Pad 仅显式 `-s 43af8627` 由官方 1.3.0(4) 同签名覆盖到 1.4.0(5)，系统 Success、首装时间保持、已装 APK SHA MATCH、进程冷启动；登录内容未验证，K60 仍为 1.3.0(4)。
- 音乐服务器 P1 已关闭：用户升级 TrueNAS 后媒体挂载丢失，恢复挂载后音乐正常；该故障不属于 Aurorama 代码。新的用户验收仍 FAIL：歌词跟随回归、下载多选不能播放、暂停/删除/继续反馈延迟、下载提示过重 / 层级重复、音乐页触控间距，以及全 App 即时反馈与 UI 布局优化要求。整改转入 W90，W89-C 候选继续冻结，不进入发布；未 tag、未创建 GitHub Release、未 push。
- 证据：`.planning/cinefin-expansion/w89-evidence/W89-C-RELEASE/candidate/SHA256SUMS.txt`、`qa/`、`incident-k60-music/`（含 A/B 用户报告）；QA 报告 `.planning/cinefin-expansion/w89-reports/W89-C-QA.md`。

**1.2.0 发布资产校验 · 候选＝发布对象（2026-10-07 · W77 阅读流式波，master 提交 `6ef1901`（代码合并 `f4d4933`）；本表为上传口径）**

| 文件（上传时改名） | 体积（字节 / MiB） | SHA-256 |
|--------------------|--------------------|---------|
| `Aurorama-1.2.0-universal.apk`（构建产物 `phone-libre-universal-release.apk`） | 171,240,020 / 163.3 | `5b27d343fb6ba4aeb13e640c229d3c9510481b7d8ffbc2fa314396bc6df65fd5` |
| `Aurorama-1.2.0-arm64-v8a.apk`（构建产物 `phone-libre-arm64-v8a-release.apk`） | 77,658,042 / 74.1 | `071a0ec4320702cc15d2f734c4db9823687636b1e1982e5668d4b6b595a351bd` |

- 内容 = W77-1（EPUB 远程流式首开）+ W77-2（CBZ 远端页源）+ W77-3（三态状态 / 进度 + 移除 EPUB 自动整本下载）+ W77-4C（CBZ 热切换阻塞修复）+ W77-5（远端 PDF 封面不再整本 Range 拉取，回退类型占位）+ 版本号 **1.2.0 (3)**；D-F14 三格式统一「不自动整本下载」。
- `apksigner verify`：两份均 **v2 = true**（与 minSdk 28 口径一致）；证书 SHA-256 = `e449c4aa…e155ff`（与 §2 指纹一致）。
- 终端合并态门禁（master `f4d4933` + 文档 `6ef1901`）：根 `assembleDebug`（含 TV）+ `ktfmtCheck` 全绿；8 任务 `--rerun-tasks` = **975 项 / 0 失败 0 错误**（app 273 / core 106 / data 68 / player:core 12 / player:local 178 / film 53 / book 145 / music 140；日志 `w77-evidence/gate_merged_w77_5_*.log`）。
- 回归与抽验：W77-4A（K60 8/8）+ W77-4B（Pad 5 12/12）+ W77-4C（P3 修复复测：CBZ 热切换 4796 ms → 7 ms）+ W77-5（K60：书架 PDF 封面流量 6.96 MB/20 s → **0 B**，报告 `w77-reports/W77-5.md`）；**1.2.0 候选（重建轮次）发布面抽验 = W77-4F**（报告 `w77-reports/W77-4F.md`）；**上传前待办 = 用户全检**（通过前不打 tag / 不发 Release）。
- 发布用副本在 `.planning/cinefin-expansion/w77-evidence/candidate/Aurorama-1.2.0-*.apk`（候选即发布对象，不再重建）。

**1.1.0 发布资产校验 · ③（2026-10-07 · Q 波后正式重建，master 提交 `61d13a8`；本表为上传口径）**

| 文件（上传时改名） | 体积（字节 / MiB） | SHA-256 |
|--------------------|--------------------|---------|
| `Aurorama-1.1.0-universal.apk`（构建产物 `phone-libre-universal-release.apk`） | 171,141,668 / 163.2 | `38b5992f4a372f63165d7918d8d89fdc0f1cb8e109a96ecf8ff4cc3c436c3f29` |
| `Aurorama-1.1.0-arm64-v8a.apk`（构建产物 `phone-libre-arm64-v8a-release.apk`） | 77,559,690 / 74.0 | `310ca8fdd0e60515b741e6396db03dae1cf52352f2e99c8d9bfe9d1a68d0012c` |

- 内容 = B9 / B10 / B11 / B11b（D-F9）+ Q1–Q7（D-F10）全部并入；回归对象 = 同代码候选包 `ef55c0af…`（V1 K60 / V2 Pad 5 通过，`w76-reports/W76-V1.md` / `W76-V2.md`）；本表为回归通过后的正式重建（与候选功能一致、仅哈希不同）。
- `apksigner verify`：两份均 **v2 = true**（v1 / v3 / v4 = false，与 minSdk 28 一致）；证书 SHA-256 = `e449c4aa…e155ff`（与 §2 指纹一致）。
- 终合并态门禁（master `61d13a8`）：根 `assembleDebug`（含 TV）+ `ktfmtCheck` 全绿；8 任务 `--rerun-tasks` = **941 项 / 0 失败 0 错误**（app 273 / core 104 / data 68 / player:core 12 / player:local 178 / film 53 / book 113 / music 140）。
- 上传前待办 = **用户全检**（通过前不打 tag / 不发 Release）；发布用副本在 `.planning/cinefin-expansion/w76-evidence/Aurorama-1.1.0-*.apk`（旧构建在 `superseded/`，回归候选在 `candidate/`）。

**1.1.0 发布资产校验 · ②（2026-10-07 · 修复重建候选，master 提交 `3b85d95`）——已被 ③ 取代（勿上传）**

| 文件（上传时改名） | 体积（字节 / MiB） | SHA-256 |
|--------------------|--------------------|---------|
| `Aurorama-1.1.0-universal.apk`（构建产物 `phone-libre-universal-release.apk`） | 171,141,648 / 163.2 | `c00c33115536e6592e7d519e7c07577bf4af46535b9a20191a27005a31ef2f46` |
| `Aurorama-1.1.0-arm64-v8a.apk`（构建产物 `phone-libre-arm64-v8a-release.apk`） | 77,559,670 / 74.0 | `be25b20939629034e50cb369b8159a1370306e838e1df7556a3e5c47efef3ec9` |

- 重建原因：B9（首次下载必失败）/ B10（音乐后换内核 / 回退失效）/ B11 + B11b（系列页「播放」空白窗口）修复并入 1.1.0（D-F9 方案B）→ 哈希与初版不同。**2026-10-07 追加 D-F10（Q1–Q7 全并入 1.1.0）后本表作废：上传以 ③（Q 波后正式重建）为准。**
- `apksigner verify`：两份 APK 均 **v2 = true**（v1 / v3 / v4 = false，与 minSdk 28 口径一致）；证书 SHA-256 = `e449c4aa…e155ff`（与 §2 指纹一致）。
- 合并态门禁（W76 终版，master `3b85d95`）：根 `assembleDebug`（含 TV）+ `ktfmtCheck` 全绿；8 任务 `--rerun-tasks` = **920 项 / 0 失败 0 错误**（app 272 / core 93 / data 68 / player:core 12 / player:local 169 / film 53 / book 113 / music 140）。
- 构建产物不入库，路径：`app/phone/build/outputs/apk/libre/release/`；发布用副本在 `.planning/cinefin-expansion/w76-evidence/Aurorama-1.1.0-*.apk`（含 1.0.0 对照包；初版副本在 `superseded/`）。

**1.1.0 发布资产校验 · ①（2026-10-06 · 初版构建，master 提交 `458eb9a`）——已作废（勿上传）**

| 文件（上传时改名） | 体积（字节 / MiB） | SHA-256 |
|--------------------|--------------------|---------|
| `Aurorama-1.1.0-universal.apk`（初版） | 171,125,240 / 163.2 | `9c20b06cb1a6b4c4e557c4860b374d27c1de1b1eed994f3d9b3c321245c58570` |
| `Aurorama-1.1.0-arm64-v8a.apk`（初版） | 77,543,262 / 74.0 | `d24df47ddc4839dc80820532115383d13657da9a36fd8fdf54ad508356566b0e` |

- `apksigner verify`：两份均 v2 = true、指纹一致（同上）；合并态门禁 = 899 项 / 0 失败 0 错误（日志 `w76-evidence/gate_merged.log`）。
- 作废原因：B9/B10/B11 修复合并后重新构建（见上方 ②）；初版副本已移至 `w76-evidence/superseded/`。

**1.0.0 发布资产校验（2026-10-05 · 发布构建，master 提交 `58e62fd`）**

| 文件（上传时改名） | 体积（字节 / MiB） | SHA-256 |
|--------------------|--------------------|---------|
| `Aurorama-1.0.0-universal.apk`（构建产物 `phone-libre-universal-release.apk`） | 171,042,160 / 163.1 | `d418bcd1fc448373d389a4b71b1e9e133bc89098fca5bf920d178c42aa8241dd` |
| `Aurorama-1.0.0-arm64-v8a.apk`（构建产物 `phone-libre-arm64-v8a-release.apk`） | 77,460,182 / 73.9 | `4760c773f67a6f4a355bc944132fef67355ae4e2648f807f831ad2b182180308` |

- `apksigner verify -v`：两份 APK 均 **v2 = true**（v1 / v3 / v4 = false，与 minSdk 28 口径一致）；证书 SHA-256 = `e449c4aa…e155ff`（与 §2 指纹一致）。
- 构建产物不入库，路径：`app/phone/build/outputs/apk/libre/release/`；每次重新构建哈希会变化，发布前以当次构建输出为准并回写本表。
- 门禁（W72 复跑）：根 `assembleDebug`（含 TV）+ `ktfmtCheck` 全绿；8 任务 `--rerun` = **813 项 / 0 失败 0 错误**；`assembleLibreRelease "-Paurorama.universalApk=true"` 成功。

**1.0.0 验收记录（2026-10-05，分支 `release/w71-packaging`）**

- 门禁：根 `assembleDebug`（含 TV）+ `ktfmtCheck` 全绿；8 任务 `--rerun` **813 项 / 0 失败 0 错误**。
- 签名：universal 与 arm64-v8a 两个 APK `apksigner verify` 通过（v2；v1 关闭），证书 SHA-256 = `e449c4aadde191a789fe72ca8f7ec5471547c21446ddc04e4b7b8b23cee155ff`（与 §2 指纹一致）。
- 真机冒烟（K60 `8e875894` 主 + Pad 5 `43af8627` 抽验，01:30–02:01）：release 与 debug 共存且数据互不影响；首启 → 登录 → 首页；播放（Hi10P → 静默转 HLS + ASS 字幕渲染；Pad 5 1080P HEVC 直放）；阅读 PDF / EPUB；音乐「播放全部」；下载页；关于页（隐私 / NOTICE 对话框）；**双机 0 FATAL / 0 ANR**。
- 详细结论与未覆盖项见 `.planning/cinefin-expansion/device-lock.md` 对应条目。

## 8. 每次发布检查清单

- [x] `Versions.kt` 版本号已更新，`versionCode` 大于上一发布
- [x] 全量门禁绿：根 `assembleDebug`（含 TV）+ `ktfmtCheck` + 8 个单测任务
- [x] `assembleLibreRelease` 成功；`apksigner verify` 通过且指纹与 §2 一致
- [x] 真机冒烟（K60 主 + Pad 5 抽验）：首启 / 登录 / 首页 / 播放（HLS + 字幕）/ 阅读 / 音乐 / 下载，0 FATAL·ANR
- [x] `README.md` / `PRIVACY` / `NOTICE` / `LICENSE` 与当前版本一致；**`PRIVACY` / `NOTICE` 有改动时同步 `app/phone/src/main/res/raw/privacy_policy.txt` / `notice.txt` 应用内副本**（W71 完成；W72 仅改 README 截图段）
- [x] 关于页显示版本号 / 包名 / 许可 / 隐私 / 项目链接正确（W71 完成；W72 双机复验链接指向 `zhangwenkang-github/Aurorama`）
- [x] 截图（W72 起）与实际界面一致（W72：`images/release/` 9 张，实拍自 1.0.0 正式包，K60 + Pad 5）
- [ ] 打 tag → 上传 APK → Release notes → 发布后自检

> 1.0.0 的未勾选项（版本号已就位，tag / 上传 / Release notes 粘贴）由发布负责人在用户全检通过后执行；Release notes 正文用 `docs/RELEASE_NOTES_v1.0.0.md`。

**1.1.0（W76，2026-10-06 初版 / 2026-10-07 Q 波后正式重建）检查状态**：版本号 `1.1.0 (2)` ✅；**D-F9 方案B（B9 / B10 / B11 + B11b）+ D-F10（Q1–Q7）全部并入 1.1.0**（`600be7a` / `d0942dc` / `1eb093f` / `3b85d95` / `61d13a8`，终合并态门禁 **941 / 0 / 0** ✅）；`assembleLibreRelease` 正式重建 + `apksigner verify`（v2、指纹一致；新哈希见 §7 ③）✅；`README` / `PRIVACY` / `NOTICE` / `LICENSE` 与 1.0.0 一致（W76 未改）✅；关于页版本号随构建显示 `1.1.0 (2)` ✅；截图沿用 1.0.0（`images/release/` 9 张；1.1.0 为缺陷修复 + 细节增强，未重拍）；真机回归 = **R1（K60 发布面补验）/ R2（Pad 5 核心回归）已完成**（`w76-reports/W76-R1.md` / `W76-R2.md`）；**V1（K60 发布包复验）✅**：覆盖升级 / B9 严格首下（`pm clear` + Quick Connect）/ B11b 起播 / B10 切内核 / Q7 5 次 / 播放复跑 / Q1 / 0 FATAL·ANR（首帧口径裁减：release 无 Timber，实测 6.0–6.6 s @ 当日 0.5–1.2 MB/s 网络；报告 `w76-reports/W76-V1.md`）；**V2（Pad 5 阅读组）✅**：书架 / EPUB·PDF·CBZ / 进度恢复 / 设置保持 / 离线 + 飞行模式 /「已完成」列表（报告 `w76-reports/W76-V2.md`；books 库需 `zhangwenkang` 账号）。**新观察项 Q8–Q10**（`FIX_PLAN` §6.1，不阻塞发布）。**用户全检（2026-10-07）✅ 通过**（含 ① #2 管理员入口代测 `w75-reports/W75-S2.md`；② #1 吸附手感代测 `w75-reports/W75-S1.md` §四）→ **已发布**：tag **`v1.1.0`** + GitHub Release「极光幕 / Aurorama v1.1.0」+ 双 APK 上传（assets 体积 / 哈希与 §7③ 一致）；发布后自检 ✅（assets 可下载；**实下载 SHA-256 与 §7③ 复核一致**）。Release notes 正文 = `docs/RELEASE_NOTES_v1.1.0.md`。

**1.3.0（W78–W83 + EXP19/EXP20，2026-10-18）检查状态**：版本号 `1.3.0 (4)` ✅（`Versions.kt`，versionCode 3 → 4，未跳号）；Release notes `docs/RELEASE_NOTES_v1.3.0.md` ✅；最终 master `813542f` 单次 release 构建成功（5m05s / 399 tasks）✅；双 APK `aapt2` / `apksigner` v2 + 指纹一致 ✅（哈希 / 体积见 §7）；Pad 5 / K60 覆盖安装后 `versionName=1.3.0` / `versionCode=4` / 非 `DEBUGGABLE` / `lastUpdateTime` 均核验 ✅；字幕主次分配与交换、PDF/CBZ 跨页共享缩放、音乐点击歌词 seek、播放/阅读基本链路、双机 0 FATAL / ANR ✅；代码合并 `ffd079c` 的 Build / Format / Unit Tests 三路 success；`813542f` docs-only 未触发 run，`86297cb` docs-only 触发 Format success（Build / Unit Tests 未运行）✅。**已发布：tag `v1.3.0`（`86297cb`）+ [GitHub Release](https://github.com/zhangwenkang-github/Aurorama/releases/tag/v1.3.0) + 双 APK；发布后下载资产复核通过。**

## 9. CI 发布（可选，后续）

- `.github/workflows/publish.yaml` 原为上游 Findroid 的自动发布流程（`on: push: tags: v*`，依赖 `FINDROID_KEYSTORE` / Play API 凭据并调用 `fastlane publish`，会尝试发布 Google Play）。
- **W72（2026-10-05）已将其改为仅 `workflow_dispatch` 触发**：推 `v*` tag 不再自动运行；该文件内的流水线仍是上游模板，**不要手动触发**（缺 secrets 且会尝试 Play 发布）。
- 当前的 1.0.0 发布走 §5 的手动流程；CI 自动发布（构建 → 签名 → 建 Release 上传 APK）后续按需重建，届时改为使用本仓库 secrets（keystore 的 base64 + 密码）并去掉 Play 步骤。
- 发布状态（2026-10-07）：tag `v1.2.0` 已推送 + GitHub Release「极光幕 / Aurorama v1.2.0」已发布（双 APK）；**发布后自检 ✅**（重新下载两资产：sha256 / 体积与上表一致、`apksigner` v2 + 证书 `e449c4aa…e155ff` 复核通过）；用户全检通过（2026-10-07）。
