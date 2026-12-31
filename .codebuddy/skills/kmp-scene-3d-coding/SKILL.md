---
name: kmp-scene-3d-coding
description: kmp-scene-3d 编码 skill（只编码、不规划）。触发：编码、实现、修复 Bug、修改代码、按计划行事、速速改、速速开工；本 Skill 只放工作流与 ACL，硬规则按 project.yaml 的 rules[] 按需读取。
---

# kmp-scene-3d-coding · 编码 skill（工作流）

> **启动必读**：`.codebuddy/workflow.json`（源码路径 / ACL / 编译命令 / 文档落点）与本目录 `project.yaml`（`rules[]` 硬规则路由）；缺文件或无法理解 → **硬停**，不写业务代码。
> **设角色**：进入本 skill 后先执行 `sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/gate-unlock.mjs role coding`（按根会话 sid 隔离，整会话有效；hook ACL 生效：编码角色禁写 `docs/reviews/**`）。
> **无人看管口径（2026-12-30 用户裁定）**：长任务经常无人看管——编码闸轻量（放行词整会话解锁、无词不拦）；审查结论「打回 / 有条件通过」都**自动修**（P0 / 必修 P1，各最多 2 轮），不等用户确认。

## §元信息

| 项 | 值 |
|----|-----|
| **owner** | JLJ |
| **skill_version** | `1.0.0` |

能力演进见同目录 `CHANGELOG.md`（版本号与置顶条同步）。

## 角色与写权限（ACL）

本 skill 只编码、不规划（Plan 由用户确认后指认；无 Plan 的非琐碎改动先按 `rules/coding-confirm-gate/RULE.mdc` §执行计划骨架 写 `docs/plans/<slug>.md`）。

**可写**：
- 四个模块源码与构建：`kmp-scene-3d/`、`kmp-gltf/`、`kmp-scene-3d-gltf/`、`kmp-ktx2-native/`、`ohosInclude/`（含 `*.gradle.kts`、`Cargo.toml`、`build-android.sh`）
- `CHANGELOG.md`（仅 append 到对应版本节；条目按 task-id 可追溯）
- `docs/plans/**`、`docs/adr/**`（改身份 / 边界时按 AGENTS.md 硬规则 6）、`CONTEXT.md`（术语变更时）、`README.md` 能力表（状态变化时同步）
- 本 skill 包：`.codebuddy/skills/kmp-scene-3d-coding/**`（改 `rules[]` 须用户确认）

**不可写**：
- `docs/reviews/`（审核员经 `review-publish.mjs` 受控落盘）
- 其他 skill 目录、`.codebuddy/hooks/**`、`.codebuddy/settings.json`、`.codebuddy/workflow.json`（闸门自身文件，需用户放行词）

## 最小改边界（速速改路径专用）

> 仅「速速改」路径使用；「按计划行事」的改动范围以 Plan 为准。

- 只改与需求直接相关的必要处；不碰无关文件与相邻代码
- 不顺手重构、格式化、重命名、移动；不改未要求的公开 API / 默认值 / 资源
- 越界即停：拿不准或必须超范围 → 停下写进 Plan 或在回报登记

## 路径判定（二选一）

| 专名 | 锚点 | 何时 |
|------|------|------|
| **按计划行事** | `an-ji-hua-xing-shi` | 已有用户确认、**可指认**的 `docs/plans/<slug>.md`；无 Plan → **直接终止**（不猜、不补、不改码） |
| **速速改** | `su-su-gai` | 琐碎小改；用户说「速速改 / 速速开工 / 直接改 / 最小改动」 |

禁止用「标准路径」「快路径」称呼上述两条。规划（grill / Plan）不属于本 skill。

## 硬规则路由（编码前必读）

开关 = `project.yaml` 的 `rules_enforce`。`on` 时：路由表 = `rules[].when` + `rules[].ref`，**第一次写业务代码前**按本次要动的文件逐条判 `when`，命中的读完 `ref`。只读本文件**不算**读过规则。判不出改动面 → 按基线读，编码时按实际文件补读。

| when | 读什么 |
|------|--------|
| 任何业务改动（基线） | `AGENTS.md`「硬规则」+ `CONTEXT.md` 对应术语的 _Avoid_ 条目 |
| 动公开 API / 模块边界 / 默认行为 | 命中的 ADR（`docs/adr/000N-*.md`）；改身份先改 CONTEXT + ADR |
| 动 `Renderer` / pipeline / shader / bind group | ADR 0002（场景图 / Renderer 分离）+ 0007 渲染章节；只用 wgpu 细 API |
| 动 `Engine` / `EngineSurface` / 离屏 / FramePump | ADR 0004（公开面藏 wgpu）+ 0005（FramePerf 推送契约） |
| 动 glTF / IR / 桥包 / Draco / KTX2 | ADR 0006（主核不解析 glb）+ 0007 资产章节 |
| 新建源文件 | 文件放对应模块 `src/<sourceSet>/kotlin/com/jlj/kmp/scene3d/...`；命名随既有包结构 |

## 工作流

### 路径 A：按计划行事

0. **首动作 Skill（硬前置）**：进入本路径的第一动作必须用 `Skill` 工具重新加载 `kmp-scene-3d-coding`（每次用户消息命中「按计划行事 / 按计划执行 / 接受计划 / 执行计划」都重新加载）；未加载前不得改码。
1. **判断 Plan**：无可指认且用户确认的 Plan → **直接终止**。有 → 记下路径作为执行依据。**Plan 边界检查**：编码计划不得含真机 / 端态执行步骤；端态验证属独立流程（`docs/device-check-list.md`），编码阶段只登记审查报告「端态验证」节的要点。
2. **读硬规则**：按 §硬规则路由读命中的文件；改身份 / 边界的 Plan 先确认 `docs/adr/` 条目已在文件树里。
3. **编码**：按 Plan + 命中规则实现（范围以 Plan 为准）。
4. **编译完成门（必做）**：见 §编译完成门；changelog / 回报前必须留下可机检戳。
5. **changelog（必写）**：append `CHANGELOG.md` 当前版本节（`[ADD]` / `[CHANGE]` / `[FIX]` / `[BREAKING]` 前缀随既有风格；条目末尾带 task-id 与验证证据一行）。`README.md` 能力表状态变化时同步。
6. **自动 review 与回炉（最终汇报前）**：本批变更含模块源码 / 构建文件时，最终汇报前**必须派具备 `Write + Bash` 的子 Agent** 在独立上下文执行 `kmp-scene-3d-code-review`（禁止编码主会话自审），不再问用户；纯 `.codebuddy/**` / `docs/**` 改动不触发 review，回报写「非业务代码改动，无需 review」。
   - **子 Agent 限额**：`max_turns` ≤ 20；同一任务重派不超过 2 次，仍失败把原因交回用户。
   - **受控发布**：审核子 Agent 只写 `.codebuddy/hooks/.state/review-outbox/review-<task-id>.md`；子 Agent 完成后主会话执行 `sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/review-publish.mjs publish --task <task-id>` 落盘 `docs/reviews/review-<task-id>.md`，发布后角色自动恢复 coding。
   - **顺序硬约束**：编译证据戳 → changelog → 独立 review → 发布落盘 → 才可继续其它核对或汇报；禁止跳过 review 直接结束。
   - **Stop hook 硬门禁**：`compile-verify-stop.mjs` 在 `role=coding` + 会话模式 `plan` + `need_compile=true` 时，要求 `docs/reviews/` 存在晚于编译戳且结论「通过 / 有条件通过」的 `review-*.md`，否则拒绝结束。
   - **回炉（自动，不等人）**：
     - **打回（开放 P0 ≥ 1）** → 带桶列表 + 报告路径回到本路径**只修 P0** → 重新编译写戳 → 复审 `-r2`；最多 2 轮。
     - **有条件通过（P0 = 0，有未关 P1）** → **自动修必修 P1**（P2 不修，写进回报）→ 重新编译写戳 → 复审 `-rN`；最多 2 轮。
     - 2 轮后仍打回 / 仍有必修 P1 → 停止改码，把未关清单 + 报告路径交人。
   - **通过** → 汇报收工。
   - **复审结论只落报告**：不在 changelog 追加 rN 摘要行；禁止在未解锁轮自行调 `role coding`（发布后已自动恢复）。

### 路径 B：速速改

1. **读硬规则**：按 §硬规则路由读基线项。
2. **编码**：按规则实现（遵守 §最小改边界）。
3. **编译完成门（必做）**：同 §编译完成门。
4. **changelog（必写）**：append `CHANGELOG.md`。
5. **工作汇报**：按 §实现回报模板输出；不触发 review（用户可 `/review`）。

## §编译完成门

Stop hook（`compile-verify-stop.mjs`）在 **当前会话 `role-<sid>=coding` 且相对本会话 baseline 有源码 / 构建改动** 时校验证据；缺有效 PASS 则拒绝结束（连续 deny ≥ 3 保险丝放行并记 `VERIFY-OVERRIDE`，审查仍可挂 `P0-compile-verify`）。状态在 gitignored 的 `.codebuddy/hooks/.state/`。

命令统一经包装器调用（IDE shell PATH 无 node）：`sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/compile-verify-stamp.mjs <mode>`。

1. **改了源码 / 构建（need_compile=true）**：`run --reason "<一句>" -- <编译命令>`；默认全 target（见 `workflow.json`）：
   ```sh
   sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/compile-verify-stamp.mjs run --reason "<一句>" -- ./gradlew compileDebugKotlinAndroid compileKotlinJs compileKotlinIosArm64 compileKotlinIosSimulatorArm64 --console=plain
   ```
   - 改了 `kmp-ktx2-native/`（Rust / JNI）→ 另跑其 `build-android.sh`（同样经 `run` 留戳，可多条命令分次 `run`，最后一戳须覆盖最终源码快照）。
   - 改了 ohos 专属代码（`build.ohos.gradle.kts`）→ 另跑 ohos 构建命令；跑不了在回报写明原因。
   - 脚本真实执行、落日志、绑定源码快照；只有 exit 0 且执行前后快照一致才 PASS。**`verify: FAIL` 不得收工**。
2. **仅文档 / 非源码改动（need_compile=false）**：`skip --reason "<一句>"`；脚本发现改过源码 / 构建会拒绝，必须改走 `run`。
3. **自检**：`check --session "$CODEBUDDY_SESSION_ID"`，exit 0 才算过。

## §实现回报模板

- 路径：按计划行事 | 速速改
- Task-id / 变更文件 / 行为变化 / 执行依据（Plan 路径或「口令小改」）
- **规则开关**：on | off（off 写明跳过）；附命中规则名单
- **验证证据**（禁止裸「未跑」）：
  - `verify: PASS` + `source_snapshot` 前 12 位 + `command` + `exit 0` + `log_sha256` 前 12 位 + `session_id=<sid>`
  - `verify: SKIP` + `reason` + `source_snapshot` 前 12 位 + `session_id=<sid>`（仅无源码 / 构建改动）
  - `verify: FAIL` → **不得收工**
- **文档同步**：`CHANGELOG.md` 条目 / ADR / README 能力表（或「无需」）
- **端态验证**：审查报告 `docs/reviews/review-{task-id}.md` 的「端态验证」节要点；无则写「本单无端态验证」
- **review**：已自动触发 + 回炉轮次（0 | 1 | 2 | 耗尽）+ 最终结论 | 非业务代码改动，无需 review | 速速改不触发
