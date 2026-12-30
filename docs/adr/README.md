# ADR 索引 · kmp-scene-3d

| ADR | 主题 |
|---|---|
| [0001](0001-independent-thin-engine-core.md) | 独立薄引擎核 |
| [0002](0002-scene-graph-renderer-split.md) | 场景图 · Renderer 强分离 |
| [0003](0003-mvp-pbr-subset-and-host-surface.md) | 0.1 MVP：PBR · Surface 注入 · 色域/轴（Present/帧泵 → 0004） |
| [0004](0004-engine-public-api-hides-wgpu-0.2.md) | **0.2**：公开面零 wgpu · EngineSurface · FramePump |
| [0005](0005-frame-perf-push-contract-0.3.md) | **0.3**：FramePerf 推送契约 · opt-in 采样 |
| [0006](0006-content-complete-0.4.md) | **0.4**：Content-Complete · 贴图/法线 · 缓存 · suspend 离屏（默认烘焙 / 双 glTF 包 → **0007** 修正） |
| [0007](0007-complete-rendering-engine-0.5.md) | **0.5**：完整渲染引擎 · 动画/影/IBL/后处理/Perf · 唯一 `kmp-scene-3d-gltf` |

进度：[../roadmap.md](../roadmap.md) · [../plans/2026-12-28-engine-substrate-and-scene-0.1.md](../plans/2026-12-28-engine-substrate-and-scene-0.1.md)（0.1）；**目标 tip 0.5** 见 ADR 0007；**0.4** 主实现已落地（真机/渠道待发，可与 0.5 合并推进）。
