# 审查严重级别（severity.md）· kmp-scene-3d

> **SoT**：本文件。Skill / Rule / README **不复述**整表。
> **规范来源**：`AGENTS.md` 硬规则 · `CONTEXT.md` 术语与 _Avoid_ · `docs/adr/`
> **报告条目格式**：见 `docs/reviews/_template.md`

## 总则

1. **发现开放**：任何问题都可写入报告。
2. **定级封闭**：级别必须命中下表；**禁止自创 P0**。
3. **表外**：暂标 `P1-unlisted`，文末「待补桶」写建议 ID + 一句理由；**禁止**审查会话擅自改本文件（须用户确认后再改）。
4. **定级时机**：开放发现之后、写结论 / 落盘之前 **Read 本文件**。

## 结论挂钩

| 结论 | 条件 |
|------|------|
| **打回** | 开放（未关）P0 ≥ 1 |
| **有条件通过** | 开放 P0 = 0，且存在未关 P1 / P2，或约定端态验证缺口未关 |
| **通过** | 开放 P0 = 0，且无必修未关 P1 |

禁止：「有条件通过」同时列出未关 P0。

**编排（非定级）**：打回 / 有条件通过后的自动修复与轮次上限见 `.codebuddy/skills/kmp-scene-3d-code-review/SKILL.md`「结论与回炉」；本表只定「结论叫什么」。

---

## P0 白名单（仅此七类）

| ID | 触发 | 判定句 | 勿升格为 P0 |
|----|------|--------|-------------|
| `P0-crash` | 本次改动可归因的必崩路径 | NPE / 越界 / 未初始化 GPU 句柄即用 / 平台库缺导出直接调用等，主路径或明确可达 | 仅「可能」、无可达论证 |
| `P0-silent-fail` | 核心功能静默失效 | 回调未接线、渲染通道整条不生效、加载失败被吞成空场景、`renderOffscreen` 空 `rgbaBytes` 当成功 | 文案 / 注释错误、次要路径体验差 |
| `P0-arch-violation` | 违反仓级硬规则且改变边界 | 公开签名吃 / 透出 wgpu 类型；`Renderer` 主路径包 `ModelPass` / `FullscreenPass`；主核新增 glTF / Draco / UI 框架必选依赖；核创建 OS 窗口；引擎核新增 Java / C++ / Rust 第二套场景图绑定 | 仅内部实现顺序 / 命名风格（→ P2） |
| `P0-api-contract` | 公开 API 与 CONTEXT / ADR 契约不符且行为错 | 默认行为与 ADR 相反（如默认烘焙世界矩阵）、`Engine` 粒度错（多 Surface 共用）、单位 / 坐标系与术语定义冲突且已论证渲染错 | 仅文档口径不一致（→ P1-doc-drift） |
| `P0-compile-verify` | 需编译验证未出证 | 编码回报无有效 `verify: PASS`（快照不匹配 / 缺日志或哈希不符 / `exit≠0`）、回报缺 `session_id` 或 `check --session` FAIL、明显改了源码 / 构建却 `SKIP` / 缺戳 | 仅文档 / 工作流改动且合理 SKIP；Stop 保险丝 `VERIFY-OVERRIDE` 后仍可挂本桶 |
| `P0-plan-hard-drift` | 宣称可达 / 产物与 Plan **严重**不符 | 任务声称已覆盖但代码不可达，或产物 flag 与 Plan 目标明显矛盾 | 入口遗漏、软覆盖差（→ P1-plan-soft-drift） |
| `P0-build-break` | 干净树明显编不过 | 缺入库资源、某 target 明显编译错误由本次引入（`expect` 无 `actual`、JS / iOS 不支持的 API） | 需端态才知的渲染对错；与「没跑编译」区分——没跑 → `P0-compile-verify` |

**明确不进 P0**：`CHANGELOG.md` 缺 append、规范候选、端态定标项、纯文档漂移。

---

## P1 穷尽桶

| ID | 触发 | 判定句 |
|----|------|--------|
| `P1-doc-drift` | 注释 / KDoc / `CONTEXT.md` / ADR / README 能力表与实现不符 | 不影响主路径正确性，但口径漂移 |
| `P1-device-verify` | 代码审查无法闭环，须端态 / 真机（渲染效果、GPU 厂商行为、Query 支持） | 作为放行条件列出，不升 P0。报告「端态验证」节须写清「代码审不了什么 + 要测什么（操作 + 预期，简清单）」；无内容 ⇒ 该桶未闭环、不得挂桶。仍可「有条件通过」挂本桶 |
| `P1-plan-soft-drift` | 入口 / 覆盖遗漏，未到硬漂移 | 部分 Plan 条目未覆盖、宣称略超实现 |
| `P1-multiplatform-gap` | 改动只在一端生效或平台源集不一致 | `expect` / `actual` 不匹配、`commonMain` 用了平台专属 API、Android 走 JNI 而 iOS / JS 诚实抛错但文档未标；未证必崩 |
| `P1-gpu-resource` | GPU 资源生命周期可疑 | 每帧 `create*` 未走 `GpuResourceCache`、`destroy` 缺失、Surface 重建后缓存未失效；有风险但未证必崩 |
| `P1-perf-regression` | 主路径明显性能回退 | 每帧分配、重复上传、无 reason 的全量重建；未证帧率崩塌 |
| `P1-concurrency` | 帧循环 / suspend 渲染 / 线程竞态 | `start` / `stop` 与 `renderToSurface` 交错、`FramePump` 覆盖后自调渲染；有风险但未证必错 |
| `P1-changelog-missing` | 按计划行事应 append `CHANGELOG.md` 而未 append | 不因缺条目打 P0 |
| `P1-kotlin-new-java` | 无说明的新建 `.java` / 第二套 native 绑定 | 未改变边界时不升 P0（改变边界 → `P0-arch-violation`） |
| `P1-unlisted` | 未命中上表任一 P1，且非 P0 | 必须同时写「待补桶」 |

---

## P2（不穷尽）

- 格式：`P2-<kebab-slug>`（自拟短名）或统一 `P2-note`
- 不要求命中固定表；**不挡**「有条件通过」；**不触发**自动回炉
- 典型：命名 / 格式、轻度注释、非主路径微性能、缺单测、临时日志等

---

## 报告条目（摘要）

```markdown
### {桶ID} 一句话
- 证据：`path:line`（默认 1～3 条；可附 CONTEXT 术语 / ADR 节）
- 影响：…
- 处置：必修 | 建议 | 可选（复审可写 已关/未关）
```

完整骨架与复审对照表：`docs/reviews/_template.md`。
