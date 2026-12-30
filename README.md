# kmp-scene-3d

**KMP 薄 3D 引擎核**：场景图 + PBR 子集渲染；GPU 经 [kmp-wgpu](https://github.com/SoFarNoBug/kmp-wgpu)。

对标能力路径：至少 [flutter_scene](https://pub.dev/packages/flutter_scene)；本库是引擎层，不是 WebGPU 绑定。

| | |
|---|---|
| 状态 | **0.3 tip**（FramePerf；ADR 0005）；下一波 **0.4** Content-Complete（ADR 0006） |
| 版本 | `0.3.0`（0.4 待实现） |
| Maven | `io.github.sofarnobug:kmp-scene-3d`（待发） |
| 依赖 | `kmp-wgpu` + `kmp-wgpu-surface` **0.7.0**（**implementation**，`includeBuild` 本地） |
| License | 拟 MIT（随首发） |

## 分层

```text
UI 层（KuiklyScene3d / 原生 / CMP …）
    │  EngineSurfaces / FramePump
    ▼
kmp-scene-3d     ← 本库（Scene / Engine / EngineSurface …）
    │  implementation
    ▼
kmp-wgpu (+ surface)  ← 可换图形底座
```

## 文档

- [CONTEXT.md](CONTEXT.md) — 术语
- [docs/roadmap.md](docs/roadmap.md) — 版本板与后置
- [ADR](docs/adr/) — 已定决策
- [执行计划](docs/plans/2026-12-28-engine-substrate-and-scene-0.1.md)

## 非目标（0.1）

物理 / 音频 / 编辑器 / glTF 实现 / Kuikly 一等依赖 / 第二图形 API / C++ 核。
