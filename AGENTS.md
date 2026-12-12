# Cinefin 协作约定

全程使用简体中文。用户保留产品裁决和发布授权。当任主负责人负责架构决策、视觉定稿、任务分派与最终验收；换人接手时，这些职责一并移交。子代理按用户级独立开关使用 DeepSeek 或 GPT，优先承担大文档阅读、实现、测试和取证，按负责人定稿执行。平台故障时保留现场与接续入口。

## 开工与任务

从 [项目总览的当前焦点](docs/PROJECT_PLAN.md#当前焦点) 找到活动台账及设计定稿，读台账顶部状态块，再查当前宿主配置的 Engramory 索引。独立小卡可直接登记在焦点节。旧版台账从总览的任务线表追溯，[旧流程](docs/archive/2026-11/v2-old-process/)仅供查证。外部原始需求 `F:\Develop\codex_work\Documents\Codex\2.0更新文档.md` 永久只读。

每卡写明目标、文件归属、约束、验收和回传格式。每会话通常处理 1–2 卡，按依赖顺序或并行执行。未完成时回写已验结果、剩余入口及下会话提示词。子代理可做 adb 取证和简单修复，交回关键 diff 与验收证据。 负责人在当前上下文对下一卡帮助有限，或本轮已完成较多任务时，主动写好提示词并创建接续会话。返修优先交原代理一次，仍未解决由负责人接手。

每次新派、续派或重试前实时查询本机 `agents.py availability`（DeepSeek）或 `agents.py availability --provider gpt`（GPT）。仅使用对应查询成功且启用的类型，开关互不影响。GPT 原生子代理固定 `gpt-6.2-sol`、`xhigh`（极高）、`fork_turns="none"`。独立 DeepSeek CLI 使用已授权的 `deepseek` profile。派单写清允许读写的路径、设备及服务，继续按本文件红线验收。

## 异常反馈

- 尽量减少异常 Toast、弹窗和重复提示。可自动恢复的暂时性失败优先在后台有限重试，只自动重试可安全重复的操作。同一故障在重试期间合并反馈。
- 自动重试耗尽后，能在原页面说明并提供重试入口时优先用就地反馈。需要用户注意或处理时再弹窗，每个异常弹窗都提供可见的关闭按钮。

## UI 设计与验收

- 所有改变 UI 的任务先生成覆盖受影响设备形态和状态的效果图，交用户明确批准后，按定稿实现。布局或交互存在影响体验的歧义时，先向用户确认。
- 每张获批定稿保存原图到本地，在活动台账登记路径和对应状态。实现后由负责人主动把同状态的实际画面与定稿逐项对照。若布局、层级或控件有明显差异，返修并重新对照后再验收。

## 质量门

- 纯文档卡只验证改动的入口和链接。
- 代码卡收口前通过构建、`ktfmtCheck` 和相关模块单测。核心用户链路须在真机或真实 fixture 上观察到真实任务结果。
- 跨层关键边界至少有一条契约测试或可复现 fixture；验证生产协议映射须使用真实协议形状。
- 设备验收只用本次指定的真机，不使用模拟器。仅在用户明确要求时验收 ColorOS 设备。
- adb 优先用 `dumpsys`、`uiautomator dump` 和过滤后的 logcat。负责人会话尽量只接收文字取证结论，避免内嵌图片。需视觉判断时优先交给已启用的子代理，单次最多两张本地压缩图（长边 ≤1280px、≤300KB），看完即删。

## 红线

- 生产服务器 `jellyfins.zhangwenkang.com` 永久只读，禁止任何写入/删除（App 播放链路自身的请求除外）。
- 服务器写测试只用用户指定的独立可写测试服务器；凭据位置 `F:\Develop\codex_work\Documents\Codex\资源.txt`，值不得进仓库、日志、报告或记忆。
- 设备禁止 `pm clear`、卸载和降级。需要调整真机设置时，仅通过设备上可见的 UI 页面操作，先记录原值，验收结束逐项复原并复核。K60=`8e875894`，Pad=`43af8627`。
- push、tag、Release 须有用户对本次操作的授权。新版发布前先把发布分支合并或对齐回 master，再打 tag、建 Release。

## 环境

终端使用 PowerShell 7（`pwsh`），按 UTF-8 读取无 BOM 文件。在仓库根目录构建手机调试包：

```powershell
$env:JAVA_HOME = 'F:\Develop\Android\Android Studio\jbr'
$env:GRADLE_USER_HOME = 'F:\Develop\gradle-home'
.\gradlew.bat :app:phone:assembleLibreDebug --console=plain
```

## 文档与收口

长期规则只在本文件维护。项目总览（≤150 行）维护焦点和各线入口，任务线在顶部覆盖更新状态；超过约 1500 行的历史移入 `docs/archive/YYYY-MM/` 并保留指针。文档大改后或每周运行 `pwsh tools/backup-docs.ps1`。

1. 更新活动台账状态块与项目焦点；两者在同一节时只更新一次。
2. 做 Engramory 收口检查，仅保存仓库以外、有持久价值的事实，报告记忆变更或跳过原因。
3. 改过源码后运行 `graphify update .`。
4. 报告结论、提交短 SHA、验收结果、遗留和下一步入口。
5. 在焦点或其指向的活动台账顶部留一份可直接粘贴的下会话提示词。

## 开工提示词

沿用下面七段，填入本会话所需内容（总长 ≤60 行）。通用纪律引用本文件。

```
1. 角色与工作区：你是当任主负责人。把可独立验收的大文档阅读、检索、实现、测试和真机取证尽量交给已启用的子代理，节约负责人额度。工作区【路径】（分支【分支】）。
2. 开工读序：AGENTS.md → docs/PROJECT_PLAN.md 当前焦点 →【活动台账状态块】→ 当前宿主 Engramory 索引。
3. 现状：HEAD 以 git log 为准。【上一会话结论与遗留】
4. 本会话任务：【卡号、目标、边界、验收】
5. 设计分权：以【定稿文档/节】为准，子代理按定稿执行。
6. 门禁与纪律：见 AGENTS.md 质量门与红线。【本卡特殊取证要求】
7. 交接：按 AGENTS.md 收口并更新下会话提示词。
```

## graphify

This project has a knowledge graph at graphify-out/ with god nodes, community structure, and cross-file relationships.

When the user types `/graphify`, use the installed graphify skill or instructions before doing anything else.

Rules:
- For codebase questions, first run `graphify query "<question>"` when graphify-out/graph.json exists. Use `graphify path "<A>" "<B>"` for relationships and `graphify explain "<concept>"` for focused concepts. These return a scoped subgraph, usually much smaller than GRAPH_REPORT.md or raw grep output.
- Dirty graphify-out/ files are expected after hooks or incremental updates; dirty graph files are not a reason to skip graphify. Only skip graphify if the task is about stale or incorrect graph output, or the user explicitly says not to use it.
- If graphify-out/wiki/index.md exists, use it for broad navigation instead of raw source browsing.
- Read graphify-out/GRAPH_REPORT.md only for broad architecture review or when query/path/explain do not surface enough context.
- After modifying code, run `graphify update .` to keep the graph current (AST-only, no API cost).
