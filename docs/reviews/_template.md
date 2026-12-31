# Review · {短标题}

> 审查日期：YYYY-MM-DD

- **Task-id**：`{task-id}`（与 `docs/plans/<task-id>.md` / `CHANGELOG.md` 条目逐字一致）
- **审查方式**：具备 `Write + Bash` 的子 Agent + `kmp-scene-3d-code-review`（只读业务源码）
- **（可选）能力边界**：未跑的命令一行说明（如未跑 iOS 编译 / 无端态）
- **变更文件**：

| # | 路径 | 增/改/删 |
|---|------|----------|
| 1 | `kmp-scene-3d/src/commonMain/kotlin/.../Renderer.kt` | 改 |

- **结论**：通过 | 有条件通过 | 打回（P0 = n；P1 = n；P2 = n）
- **回炉轮次**：（可选）1 首审 | 2 `-r2` | 耗尽

> 定级查 [`.codebuddy/skills/kmp-scene-3d-code-review/references/severity.md`](../../.codebuddy/skills/kmp-scene-3d-code-review/references/severity.md)。
> 开放 P0 ≥ 1 ⇒ 必须「打回」。禁止「有条件通过」挂未关 P0。
> 无人看管口径：打回 → 编码侧自动修 P0；有条件通过 → 自动修必修 P1；各最多 2 轮后复审 `-rN`。
> ★**写报告纪律（省 token）**：某级别无问题 → 该章节**只写「无。」**，禁止罗列「逐项自查 / 排查记录 / 通过项清单」。

---

## 对照上轮（仅复审 `-rN`；首轮删除本节）

| 上轮桶 ID | 本轮 | 说明 |
|-----------|------|------|
| `P0-…` / `P1-…` | 已关 / 未关 / 降级 / 新开 | 一句 |

---

## P0（必须修复）

无。
<!-- 无问题只写「无。」。有则：
### P0-arch-violation 一句话问题
- 证据：`path:line`（默认 1～3 条；可附 CONTEXT 术语 / ADR 节）
- 影响：…
- 处置：必修
-->

## P1（建议修复；标「必修」者触发自动回炉）

无。

<!-- 有则：
### P1-doc-drift 一句话问题
- 证据：`path:line`
- 影响：…
- 处置：必修 | 建议
-->

## P2（可选优化）

无。

## 端态验证（P1-device-verify）

无。

<!-- ★提出 P1-device-verify 时本节不得为空：直接写要测的部分（简清单：操作 + 预期），不另出独立表：
- 代码审不了：…（渲染效果 / GPU 厂商行为 / Query 支持 …）
- 要测试：
  1. 操作 → 预期
- 端态执行另按 docs/device-check-list.md 起流程；审核员不跑设备
-->

## 自测建议

-

## 规范候选观察

无。

<!-- 有则每条：规则一句话 ｜日期 ｜证据：路径 ｜自评：已达标 / 未达标；未批准无约束力；不升 P0。-->

## 文档影响（只提案）

无。

<!-- CONTEXT.md 术语缺失 / ADR 需修订 / README 能力表状态过期；审核员不直接写这些文件。-->

## 待补桶

无。

<!-- 或：建议 ID：`P1-…` — 一句理由（须用户确认后再改 severity.md）-->
