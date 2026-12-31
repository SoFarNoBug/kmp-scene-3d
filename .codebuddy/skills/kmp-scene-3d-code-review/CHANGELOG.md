# CHANGELOG · kmp-scene-3d-code-review

> 置顶追加。记 skill 能力 / 契约变更；`skill_version` 以 `SKILL.md` §元信息为准，与置顶条同步（主.次.补丁；改契约至少升补丁）。

## 2026-12-30 · 首版：从 phomemo-code-review 裁剪为 kmp-scene-3d 审查 skill（1.0.0）

- 保留：独立子 Agent 执行、对抗式发现 → 定级 → outbox 报告 → `review-publish.mjs` 受控发布、`-rN` 复审。
- 改造：定级桶表按引擎库重写（`P0-arch-violation` 取代 Android 专属桶；`P1-multiplatform-gap` / `P1-gpu-resource` / `P1-perf-regression` 新增）；发现面改为渲染引擎卡片（公开 API / 渲染主路径 / 生命周期 / GPU 资源 / 多端 / 资产 / 量纲 / 可观测）；「真机」节改名「端态验证」。
- 无人看管口径（用户裁定）：「有条件通过」也自动修必修 P1（最多 2 轮），`review-publish.mjs` 不再写待确认标记。
- 验证：hooks `node --check` 全过；模拟 payload 跑 PreToolUse（review 角色 ACL）/ `review-publish` 发布通过。
