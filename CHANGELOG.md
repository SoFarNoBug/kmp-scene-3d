# Changelog

## Unreleased / 0.1.0 — 2026-12-28

薄引擎核首发骨架（与 `kmp-wgpu` **0.7** tip 同波）。

- [ADD] `Scene` / `Node` / `Mesh` / `CuboidGeometry` / `PerspectiveCamera` / `Engine` / `Renderer`
- [ADD] PBR 子集材质 + 方向光 / ambient / `Environment` 占位；默认 `ColorSpace.SrgbPbr`；右手 Y-up
- [ADD] `Renderer.render`（离屏 Device + depth）；`renderToSurface`（Fine Present 清屏；Session 暂不能建 buffer）
- [ADD] `PbrSceneSample`；`GltfLoader` 缝（`NoOpGltfLoader`）
- [NOTE] 依赖 `kmp-wgpu` / `kmp-wgpu-surface` **0.7.0**（本地 `includeBuild("../kmp-wgpu")`）
- [NOTE] 四端窗口壳与 Maven 渠道待补；Ohos 跟 wgpu 纪律
