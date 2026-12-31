# CHANGELOG · kmp-scene-3d-coding

> 置顶追加。记 skill 能力 / 契约变更；`skill_version` 以 `SKILL.md` §元信息为准，与置顶条同步（主.次.补丁；改契约至少升补丁）。

## 2026-12-30 · 首版：从 phomemo-android-coding 裁剪为 kmp-scene-3d 编码 skill（1.0.0）

- 复制并改造：路径 A 按计划行事（首动作 Skill 重载 → 编译门 → changelog → 自动 review）与路径 B 速速改；去掉 `docs/specs/<name>/changelog.md`、wiki 域页节读、`norms[]` 规范全文路由。
- 本仓口径：changelog = 根 `CHANGELOG.md`；规范改为仓级硬规则路由（`AGENTS.md` 硬规则 + `CONTEXT.md` Avoid + 命中 ADR），列表在 `project.yaml` 的 `rules[]`。
- 编译门默认命令 = 全 target（`compileDebugKotlinAndroid` + `compileKotlinJs` + `compileKotlinIosArm64` + `compileKotlinIosSimulatorArm64`），参数在 `.codebuddy/workflow.json`；改 `kmp-ktx2-native` 时另跑 `build-android.sh`。
- 无人看管口径（用户裁定）：审查「打回 / 有条件通过」均自动修（P0 / 必修 P1，各最多 2 轮），不写待确认标记、不等用户。
- 验证：hooks `node --check` 全过；模拟 payload 跑 PreToolUse / UserPromptSubmit / Stop 通过（见 `.codebuddy/hooks/.state/log`）。
