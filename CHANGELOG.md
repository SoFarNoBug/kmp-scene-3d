# Changelog

## Unreleased / 0.4.0 — 2026-12-29

Content-Complete（ADR 0006）。

- [ADD] `:kmp-gltf` — GLB→IR；`Draco.mesh.decode`；`GltfImageDecoder`（Android/iOS/JS）；`GltfMinimalGlb`
- [ADD] `:kmp-scene-3d-gltf` — `IrGltfLoader`（IR→Scene）+ 缺切线生成
- [ADD] Mesh 12-float（tangent4）；`PointLight`；前向灯列表（默认上限 8）；baseColor/法线贴图
- [ADD] Renderer 跨帧 GPU 缓存（mesh/texture/pipeline）；`Engine.destroy` → `destroyGpuCache`
- [ADD] `GltfLoadOptions`（v1 默认烘焙扁平 + 按名跳过 `outline`）；材质 `doubleSided` → UBO
- [CHANGE] `Engine.renderOffscreen` → **`suspend`**，成功时 `rgbaBytes` 有像素（Breaking vs 0.3 空 bytes）
- [FIX] Review `tokyo-h5-parity`：outline 启发式收窄；大贴图 H5 降采样/分块上传；无 normal map 不走 TBN
- [NOTE] 本地 `includeBuild`：`kmp-wgpu` / `kmp-draco`；核仍不依赖 glTF/Draco
- [NOTE] 真机表：`KuiklyScene3d/docs/reviews/device-check-list/tokyo-h5-parity.md`

## 0.3.0 — 2026-12-29

FramePerf 推送契约（ADR 0005）。

- [ADD] `FramePerfSample` / `FramePerfListener`；`Engine.perfListener`（opt-in，约 1s 推送）
- [ADD] `Renderer.lastDrawCalls` / `lastTriangleApprox`（成功提交后更新）
- [NOTE] `frameMs` = 提交段 CPU 墙钟均值（可能含等 GPU）；非 GPU 完成时间；非 `1000/fps`

## 0.2.0 — 2026-12-29

公开面零 wgpu（ADR 0004）。

- [ADD] `EngineSurface` / `EngineSurfaces`（expect/actual）/ `FramePump` / `FixedStepFramePump` / `HostDrivenFramePump`
- [ADD] `Engine.attach` / `setContent` / `start`/`stop` / `resize` / `renderOffscreen` → `EngineImage`
- [CHANGE] `Renderer.renderToSurface` / `renderClear` 吃 `EngineSurface`；离屏改为 `renderInternal`（internal）
- [CHANGE] `kmp-wgpu*` 依赖 `api` → `implementation`（单 artifact 藏后端）
- [ADD] `Engine.onRenderError`（Present 失败回调，供 UI 层 onError）
- [NOTE] `renderOffscreen` MVP 不 readback（`rgbaBytes` 空）
- [NOTE] `0.1.x` 宿主注入 `GpuSurface` 仅历史；四端按 0.2 重验

## 0.1.0 — 2026-12-28

薄引擎核首发骨架（与 `kmp-wgpu` **0.7** tip 同波）。

- [ADD] `Scene` / `Node` / `Mesh` / `CuboidGeometry` / `PerspectiveCamera` / `Engine` / `Renderer`
- [ADD] PBR 子集材质 + 方向光 / ambient / `Environment` 占位；默认 `ColorSpace.SrgbPbr`；右手 Y-up
- [ADD] `Renderer.render`（离屏 Device + depth）；`renderToSurface`（Fine Present）
- [ADD] `PbrSceneSample`；`GltfLoader` 缝（`NoOpGltfLoader`）
- [NOTE] 依赖 `kmp-wgpu` / `kmp-wgpu-surface` **0.7.0**（本地 `includeBuild("../kmp-wgpu")`）
