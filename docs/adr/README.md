# ADR 索引 · kmp-scene-3d

| ADR | 主题 |
|---|---|
| [0001](0001-independent-thin-engine-core.md) | 独立薄引擎核 |
| [0002](0002-scene-graph-renderer-split.md) | 场景图 · Renderer 强分离 |
| [0003](0003-mvp-pbr-subset-and-host-surface.md) | 0.1 MVP：PBR · Surface 注入 · 色域/轴（Present/帧泵 → 0004） |
| [0004](0004-engine-public-api-hides-wgpu-0.2.md) | **0.2**：公开面零 wgpu · EngineSurface · FramePump |
| [0005](0005-frame-perf-push-contract-0.3.md) | **0.3**：FramePerf 推送契约 · opt-in 采样 |

进度与双仓计划：[../plans/2026-12-28-engine-substrate-and-scene-0.1.md](../plans/2026-12-28-engine-substrate-and-scene-0.1.md)（0.1）；0.2 Present 已定；**0.3** Perf 见 ADR 0005。
