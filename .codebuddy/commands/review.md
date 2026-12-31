---
name: review
description: 发起代码审查，切换为审核员角色（由具备 Write+Bash 的独立子 Agent 执行，禁止编码主会话自审）
---

发起代码审查。切换为审核员(Reviewer)角色，由**具备 `Write + Bash` 的独立子 Agent** 审查最近的代码变更，子 Agent 须能独立写报告与跑门禁。
定级查表：`.codebuddy/skills/kmp-scene-3d-code-review/references/severity.md`。

激活时必读：

1. `.codebuddy/rules/kmp-scene-3d-dev-review/RULE.mdc`（薄 ACL）
2. `.codebuddy/skills/kmp-scene-3d-code-review/SKILL.md`（工作流与检查表）
3. `.codebuddy/skills/kmp-scene-3d-code-review/references/severity.md`（**写结论前**定级）

审查完成后，**由执行审查的子 Agent** 按 `docs/reviews/_template.md` 把报告写到 `.codebuddy/hooks/.state/review-outbox/review-{task-id}.md`，再由主会话执行：

```sh
sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/review-publish.mjs publish --task <task-id>
```

发布到 `docs/reviews/review-{task-id}.md`（命名 / 复审 `-rN` 见 `docs/reviews/README.md`）。

对话只贴**短回报**（结论 + 桶 ID 列表 + 路径）；证据链细节以报告文件为准。

> `CHANGELOG.md` 由编码 skill `kmp-scene-3d-coding` 落盘；审核员**不代写**。
> 结论为「打回 / 有条件通过」时，编码侧按其 skill 自动修 P0 / P1（各最多 2 轮）后复审，不等人确认。
