# kmp-scene-3d · AI 协作路由

## 项目概况

- 产品：**kmp-scene-3d**（KMP 薄 3D 引擎核）
- 身份：**ADR 0001**–**0007**；**目标 tip 0.5** 完整渲染引擎（[ADR 0007](docs/adr/0007-complete-rendering-engine-0.5.md)）；**0.4** Content-Complete 主实现已落地（真机/渠道待发）
- Maven：`kmp-scene-3d`（核）· `kmp-scene-3d-gltf`（0.5 起唯一 glTF 包；0.4 过渡期仍可能见 `kmp-gltf`）；包名 `com.jlj.kmp.scene3d`
- GPU：`kmp-wgpu` / `kmp-wgpu-surface` **0.9.0**（0.9 公开面 `com.jlj.kmp.wgpu`，仅 **implementation**）；本地 `includeBuild("../kmp-wgpu")`；引擎内部经 `GpuCompatTypes.kt`/`GpuCompatRuntime.kt` 兼容壳调用 0.9，不对外露 wgpu
- 资产：同仓 `kmp-gltf`（IR，硬依赖 `kmp-draco`）；桥 `kmp-scene-3d-gltf`（v1 烘焙扁平 + 按名跳过 outline）；UI 层另仓 KuiklyScene3d
- 门禁表：[docs/device-check-list.md](docs/device-check-list.md) · Tokyo 可执行档在 KuiklyScene3d `docs/reviews/device-check-list/`

## 文档角色（按读者）

| 你是 | 打开 |
|---|---|
| 路人 / AI 检索：这是什么、支持哪些平台与能力 | [README.md](README.md)（项目门面） |
| 接入方 / 宿主编码 AI：全部公开 API 与用法 | [docs/guide.md](docs/guide.md)（接入指南） |
| 维护者 / 编码与构建 AI：架构、布局、编译门、狗粮、发版 | **[CONTRIBUTING.md](CONTRIBUTING.md)** + 本文件（AI 硬规则） |
| 操作细则 / 排障表 | [docs/runbook.md](docs/runbook.md) |
| 术语 / 决策 / 进度 / 端态门禁 | [CONTEXT.md](CONTEXT.md) · [docs/adr/](docs/adr/) · [docs/roadmap.md](docs/roadmap.md) · [docs/device-check-list.md](docs/device-check-list.md) |

接手阅读顺序：本文件 → [CONTRIBUTING.md](CONTRIBUTING.md) → [CONTEXT.md](CONTEXT.md) → [docs/roadmap.md](docs/roadmap.md) → ADR 0001–0007（**[0007](docs/adr/0007-complete-rendering-engine-0.5.md)** 为目标 tip 0.5）→ 同伴 [kmp-wgpu](../kmp-wgpu/)（GPU 底座 0.9）与 [KuiklyScene3d](../KuiklyScene3d/)（UI 层狗粮）。

## 硬规则（摘录）

1. 引擎核 **Kotlin**；禁止把场景图下沉成 Rust/C++ 第二套绑定（除非新 ADR 推翻）。
2. 只走 wgpu **细 API**（实现内）；禁止 Renderer 主路径包 `ModelPass` / `FullscreenPass`。
3. **零** Kuikly 或其它 UI 框架必选依赖；UI 适配另模块另波。
4. **0.2**：公开面用 `EngineSurface` / `EngineSurfaces`；禁止 `api` 透出 wgpu；核不创建 OS 窗口。
5. 右手 Y-up；色域默认可配置且默认 PBR/sRGB 约定。
6. 改身份 / 边界先改 CONTEXT + ADR。
7. **0.4**：主核不解析 glb；真加载走 `kmp-scene-3d-gltf`；失败抛类型化异常。

## 仓库地图

| 路径 | 用途 |
|---|---|
| `kmp-scene-3d/` | 引擎核模块 |
| `kmp-gltf/` | IR 解析模块（ADR 0006） |
| `kmp-scene-3d-gltf/` | `IrGltfLoader` 桥 |
| `docs/` | CONTEXT · roadmap · **runbook** · ADR · plans · reviews（审查报告） |
| `.codebuddy/` | CodeBuddy 工作流：薄路由 · 轻量编码闸 / 编译门 / 审查门 hooks · 编码 / 审查 skill（参数在 `workflow.json`） |

## 编码工作流（CodeBuddy）

改代码走 `.codebuddy/agents-guide.md`（意图 → 下一跳）。要点：按计划行事先 `Skill` 加载 `kmp-scene-3d-coding`；Plan 落 `docs/plans/<slug>.md`（含改动文件树）；改了源码 / 构建必须过全 target 编译门留戳；审查由独立子 Agent 执行 `kmp-scene-3d-code-review`，报告经 `review-publish.mjs` 落 `docs/reviews/`。编码闸为轻量版：放行词整会话解锁、无放行词不拦业务源码，只有闸门自身文件（`settings.json` / `workflow.json` / `hooks/**`）需放行词。
