# 审查报告（kmp-scene-3d · CodeBuddy 通道）

> **落点单一真源**：本目录。审核员技能 `.codebuddy/skills/kmp-scene-3d-code-review` 由**具备 `Write + Bash` 的独立子 Agent** 加载产出代码审查报告；子 Agent 先写 `.codebuddy/hooks/.state/review-outbox/review-{task-id}.md`，再由主会话执行 `sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/review-publish.mjs publish --task <task-id>` 受控落盘到这里。
> **为什么在 `docs/`**：入版本控制、任意 AI / 任意人可读；`CHANGELOG.md` 与 Plan 里的引用对任何 clone 者都可解析。

## 命名

| 情形 | 命名 | 例 |
|------|------|-----|
| 首次审查 | `review-{task-id}.md` | `review-fxaa-pass.md` |
| 同任务复审 | `review-{task-id}-r2.md` / `-r3.md` | `review-fxaa-pass-r2.md` |
| 模板 | `_template.md` | 报告骨架 |

硬约束：

- `task-id` 用**小写连字符**，与 `docs/plans/<task-id>.md`、`CHANGELOG.md` 条目**逐字一致**
- **禁止**哈希后缀 / 日期后缀 / 状态后缀；日期写进文件内容（`> 审查日期：YYYY-MM-DD`）
- 复审一律 `-rN`，不用 `rereview-` 前缀

## 角色与落盘约定

- 报告只由审核员（独立子 Agent 加载 `kmp-scene-3d-code-review` + Rule）产出；编码技能 `kmp-scene-3d-coding` **不代写报告**，只写 `CHANGELOG.md`
- 定级查表：`.codebuddy/skills/kmp-scene-3d-code-review/references/severity.md`；发现面：同目录 `review_heuristics.md`
- 结论三态与自动回炉：打回 → 修 P0；有条件通过 → 修必修 P1；各最多 2 轮（无人看管口径，不等用户确认）
- `CHANGELOG.md` 引用报告时写完整相对路径（`docs/reviews/review-xxx.md`）

## 报告结构（`_template.md` 为骨架 SoT）

| 部分 | 要求 |
|------|------|
| 文首 | 标题、审查日期、Task-id、审查方式、可选能力边界、变更文件表、结论（含 P0/P1/P2 计数） |
| 复审 `-rN` | 强制「对照上轮」表 |
| P0 / P1 / P2 | 每条 `### {桶ID} 一句话` + 证据 + 影响 + 处置；空节写「无。」 |
| 文末 | 自测建议、规范候选观察、文档影响（只提案）、待补桶；端态验证节见 `P1-device-verify` |
| 双轨 | **落盘**按模板完整写；**对话**只短回报（结论 + 桶 ID 列表 + 本文件路径） |
