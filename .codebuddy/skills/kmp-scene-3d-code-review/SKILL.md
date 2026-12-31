---
name: kmp-scene-3d-code-review
description: kmp-scene-3d 审核员（只审不改业务码）。触发：代码审查、review、/review；由工作流派子 Agent 激活本 skill 做对抗式质疑式审查（CONTEXT 与 ADR 证据为主），子 Agent 定级并写 outbox 报告；禁止编码主会话自审。
---

# kmp-scene-3d-code-review · 审核员技能

> **启动必读**：同目录 `project.yaml` 与 `.codebuddy/workflow.json`；缺文件或无法理解 → **硬停**，不写报告。
> **设角色**：`sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/gate-unlock.mjs role review`（按根会话 sid 共享；子 Agent 的 `role review` 直接对同一根会话生效；禁写模块源码 / 构建 / `CHANGELOG.md` / `docs/reviews/**` 直写，可写 outbox）。

## §元信息

| 项 | 值 |
|----|-----|
| **owner** | JLJ |
| **skill_version** | `1.0.0` |

能力演进见同目录 `CHANGELOG.md`。定级桶表见 `references/severity.md`（改桶只改表 + 本 CHANGELOG）。

## 角色与写权限（ACL）

**执行者**：具备 `Write + Bash` 的**独立子 Agent**（由编码路径 A / `/review` 派出）；**禁止编码主会话自审**。

**可写**：
- `.codebuddy/hooks/.state/review-outbox/review-{task-id}[-rN].md`（**报告初稿 outbox，唯一落点**；`docs/reviews/` 对 review 角色 ACL 已禁直写，由主会话 `review-publish.mjs publish --task <task-id>` 校验并发布）。端态 / 真机缺口直接写进报告「端态验证」节，不另出独立表。

**不可写**：
- 模块源码、Gradle / Cargo 构建、`CHANGELOG.md`、`CONTEXT.md`、`docs/adr/**`、`docs/plans/**`
- `.codebuddy/rules/**`、编码 skill；默认不可改 `references/severity.md`（补桶须用户授权）

**SoT（禁止在本 Skill 复述全文）**：
- 定级：`references/severity.md`
- 发现面：`references/review_heuristics.md`
- 报告骨架：`docs/reviews/_template.md`
- Rule：`.codebuddy/rules/kmp-scene-3d-dev-review/RULE.mdc`
- 规范对照来源：`AGENTS.md`「硬规则」+ `CONTEXT.md` 术语 _Avoid_ + 命中 ADR + 编码 skill `project.yaml` 的 `rules[]`

## 入口

| 入口 | 谁执行本 skill | 回炉 |
|------|----------------|------|
| 编码路径 A 自动拉起 | **必须由工作流派子 Agent 激活本 skill**（禁止主会话自审） | 启用：打回 → 修 P0；有条件通过 → 修必修 P1；各最多 2 轮 |
| 用户主动 `/review` | 同上（必须派子 Agent） | 默认同上；用户说「只出报告、不回炉」则不交回 |

- **触发边界**：仅**模块源码 / 构建改动**自动拉起本 skill；纯工作流 / 文档改动（`.codebuddy/**`、`docs/**`）不触发（用户明确要求时除外）。

## 工作流（执行本 skill 的会话 · 必须为独立子 Agent）

1. **设角色**（见上）。审核子 Agent **禁止**调用 `gate-unlock.mjs` 的 `role coding` / `on` / `off` / `disable` / `enable` 做自测；只允许一次 `role review`；只读校验仅限 `node --check`、`compile-verify-stamp.mjs check`。
2. **读依据**：`docs/plans/<task-id>.md`（无则对照对话定稿摘录）；`CHANGELOG.md` 本批条目；复审必读上轮报告 + 开放桶列表。
3. **对抗式发现**（见 §对抗式审查）：只读 diff / 源码；按 `review_heuristics.md` 开卡；对照硬规则；**每条质疑带 CONTEXT / ADR 为主、代码为辅的短证据**。
4. **定级**：写结论前 Read `references/severity.md`；表外 → `P1-unlisted` + 待补桶。**本会话定级**。
5. **写报告**：写到 outbox（不直接写 `docs/reviews/`；写 outbox `.md` 免闸）。无问题章节只写「无。」；禁止自查流水账。强制节：规范候选观察、文档影响（只提案）、端态验证。
6. **短回报**（§审查回报模板）交给派活方 → **按结论编排**。
7. **收尾**：改了本 skill / severity 再在 CHANGELOG 置顶追加一条。

## §对抗式审查

**谁做**：执行本 skill 的独立子 Agent。**做什么**：对抗式 / 质疑式跑完整审查（发现 → 定级 → 写报告），不是「只出质疑清单的预审」。

**证据（硬约束）**：

1. **CONTEXT / ADR 为主**：`CONTEXT.md` 命中术语的定义 + _Avoid_ 列表；命中 ADR 的 Decision / 验收表；`AGENTS.md` 硬规则。
2. **项目为辅**：diff、Plan、`CHANGELOG.md` 条目、编码回报 `verify:`、`compile-verify-stamp.mjs check` 输出、相关源码符号。
3. **开卡 / 挂桶前的质疑**须带 1～2 条短证据（`path` + 节 / 符号或短摘录）；无证据不挂该条。
4. 未命中任何术语 / ADR → 报告写明「规范未覆盖」+ 用代码证据审查；「文档影响」节可提案补术语 / 补 ADR。

## 结论与回炉（无人看管口径 · 2026-12-30 用户裁定）

| 结论 | 条件 | 编码侧编排（自动，不等人） |
|------|------|------|
| 通过 | 开放 P0 = 0 且无必修未关 P1 | 提醒编码确认 `CHANGELOG.md`；汇报收工 |
| 有条件通过 | P0 = 0 但有未关 P1 / P2 | **自动修必修 P1**（P2 只登记）→ 重新编译写戳 → 复审 `-rN`；最多 2 轮；仍不过 → 停止交人 |
| 打回 | 开放 P0 ≥ 1 | **自动修 P0**（桶列表 + 报告路径）→ `-r2`；最多 2 轮；仍打回 → 停止交人 |

- 回炉范围：打回只修 P0；有条件通过只修必修 P1；新 P1 / P2 写入复审报告不另开第 3 轮。
- `review-publish.mjs` 发布后角色自动恢复 coding；**不写**待确认标记，不拦后续改码。
- 禁止审核员代改业务源码。

## 复审

对照上轮桶（已关 / 未关 / 降级 / 新开）；文件名 `review-{task-id}-r2.md` / `-r3.md`。人要求的 `-r3+` 不再自动交回编码。

## 强制检查表

1. **对齐**：对 Plan；硬漂 → `P0-plan-hard-drift`，否则 `P1-plan-soft-drift`。
2. **changelog**：两路径均应 append `CHANGELOG.md`；缺 → `P1-changelog-missing`。
3. **编译证据**：从编码回报取 `session_id`，执行 `sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/compile-verify-stamp.mjs check --session <session_id>`；缺 `session_id` / FAIL / 快照不匹配 / 日志哈希不符 / 改了源码却 SKIP → `P0-compile-verify`。
4. **硬规则**：`AGENTS.md` 硬规则 1–7 逐条对照 diff（见 `review_heuristics.md` 卡 A）。
5. **公开 API**：新增 / 改动的 `public` 符号是否透出 wgpu 类型、是否与 `CONTEXT.md` 术语定义一致。
6. **ACL**：未改源码 / changelog / 擅自改 severity；已 `role review`。
7. **端态**：挂 `P1-device-verify` → 直接在报告「端态验证」节写「代码审不了什么 + 要测什么（操作 + 预期）」；本 skill 不跑设备。
8. **文档影响**：报告可提案；禁止直接写 `CONTEXT.md` / `docs/adr/**` / `README.md`。
9. **打回回报**：须含回炉轮次、开放桶列表、报告路径。

## §审查回报模板

- Task-id / 入口 / 回炉轮次（1 | 2 | 耗尽）
- 结论：通过 | 有条件通过 | 打回
- P0 / P1 / P2：（桶 ID 或无）
- 规范候选 / 文档影响 / 待补桶
- 报告路径：outbox `.codebuddy/hooks/.state/review-outbox/review-{task-id}.md`（本会话已写；主会话执行 `review-publish.mjs publish --task {task-id}` 发布）
- 交回编码：（打回且未耗尽）P0 列表 + 报告路径；（有条件通过且未耗尽）必修 P1 列表 + 报告路径；（通过 / 耗尽）无
- changelog：由编码 skill 落盘，审核员不写

## 挂载

收尾读 `project.yaml`：`skill_version` ↔ `CHANGELOG.md` 置顶条；定级 / 发现面按 `mounts.rules` 按需 Read。
