# CodeBuddy · 薄路由（kmp-scene-3d）

与 `AGENTS.md`（项目身份 / 阅读顺序 / 硬规则）并存：本文件只判「意图 → 下一跳」，细节在 skill / hook / rule。参数（源码路径 / ACL / 编译命令 / skill 名）在 [workflow.json](workflow.json)。

## 意图 → 下一跳

| 意图 | 下一跳 |
|------|--------|
| 需求分析 / 澄清 | 先读 `CONTEXT.md` + 命中的 ADR（本仓无 wiki 域页；分析规则暂不另设）。不写业务码 |
| 烤一下 / grill一下 / 审讯一下 / `/grill-with-docs` | `grill-with-docs`（grilling + domain-modeling）→ 术语写 `CONTEXT.md`、决策写 `docs/adr/`；勿因「计划 / 设计」等词自动 grill |
| 按计划行事 + 已确认 Plan | **先用 `Skill` 工具加载 `kmp-scene-3d-coding`**（禁止凭历史上下文跳过）→ `gate-unlock.mjs role coding` → 读 `docs/plans/<slug>.md` 与命中硬规则 → 编码 → 编译门 → 自动审查 → 汇报 |
| 速速改 / 直接改 / 确认闸回 `1` | `role coding` → 路径 B（最小改）→ 编译门 → 汇报（不自动审） |
| 没有 Plan 的非琐碎改动 | 先按 `rules/coding-confirm-gate/` §执行计划骨架 写 `docs/plans/<slug>.md`（含改动文件树）→ 用户确认后「按计划行事」 |
| `/review` 或按计划行事收尾 | 派具备 `Write + Bash` 的独立子 Agent → `role review` → `kmp-scene-3d-code-review` → outbox → 主会话 `review-publish.mjs publish` |
| 审查打回 / 有条件通过（未耗尽） | `role coding`（发布后自动恢复）修开放 P0 / 必修 P1 → 重新编译写戳 → 复审 `-r2`；各最多 2 轮 |
| 审查通过 | 汇报收工（提醒确认 `CHANGELOG.md` 已追加） |
| 2 轮仍打回 / 仍有必修 P1 | 停止，把未关清单 + 报告路径交人 |

路径专名：按计划行事 / 速速改。编码不规划；审核不改源码与 changelog。

## 轻量编码闸（与 phomemo2 的差异）

- 放行词（`1` / `继续` / `直接改` / `速速改` / `按计划行事` …）命中一次 → **整会话解锁**，新消息不重新上锁（长任务无人看管不打断）。
- 无放行词也不拦业务源码，只在本会话首次受保护写入时提醒一次「先写 Plan」。
- **唯一会拦的写入**：闸门自身文件 `.codebuddy/settings.json` / `workflow.json` / `hooks/**`（需放行词）。AI 不得自行 `gate-unlock on|disable|enable`、`CODING_GATE=off`、写 `.gate-off` 或用 shell 改写闸门文件。
- 规则：[coding-confirm-gate](rules/coding-confirm-gate/RULE.mdc) · hook：[coding-gate-ask.mjs](hooks/coding-gate-ask.mjs)

## 硬轨（失败则停）

| 轨 | 指针 |
|----|------|
| 改身份 / 边界 | 先改 `CONTEXT.md` + `docs/adr/`（AGENTS.md 硬规则 6） |
| ACL | `sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/gate-unlock.mjs role coding\|review\|off`（coding 禁写 `docs/reviews/`；review 禁写源码 / 构建 / `CHANGELOG.md`；正则在 `workflow.json`） |
| 编译门 | 改了源码 / 构建必须 `compile-verify-stamp.mjs run` 留 PASS 戳（默认全 target：Android + JS + iOS arm64/sim），否则 Stop 拒绝结束；仅文档改动 `skip` |
| 审查门 | 按计划行事 + 源码改动 → 必须有晚于编译戳、结论「通过 / 有条件通过」的 `docs/reviews/review-*.md`，否则 Stop 拒绝结束 |

## Skill

- 编码：`.codebuddy/skills/kmp-scene-3d-coding/`（路径 A 按计划行事 / 路径 B 速速改；编译门；changelog；自动审查编排）
- 审查：`.codebuddy/skills/kmp-scene-3d-code-review/`（对抗式发现 → 定级 → outbox 报告；定级 `references/severity.md`）
- 审讯：`grill-with-docs`（仅三句 / `/grill-with-docs`）+ companion `grilling`、`domain-modeling`

## 目录

| 路径 | 用途 |
|---|---|
| `docs/plans/<slug>.md` | 执行计划（含改动文件树；编码前落盘） |
| `docs/reviews/review-{task-id}[-rN].md` | 审查报告（由 `review-publish.mjs` 受控落盘；骨架 `_template.md`） |
| `CHANGELOG.md` | 编码 skill 收尾追加（按 Plan 的 task-id 写条目） |
| `.codebuddy/hooks/.state/` | 运行态（角色 / 解锁 / 编译证据 / outbox；gitignored） |
