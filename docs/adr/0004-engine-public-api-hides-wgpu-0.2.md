# 0.2：引擎公开面零 wgpu · EngineSurface · FramePump

审讯（2026-12-29）定分层：UI 层（Kuikly / 原生 / CMP 等）→ `kmp-scene-3d`（引擎）→ `kmp-wgpu`（可换图形底座）。**0.2** 起引擎公开 API **不出现** wgpu 类型；`GpuSurface` / `Device` / `TextureView` 仅实现细节。

## Status

Accepted · 2026-12-29  
**取代** [ADR 0003](0003-mvp-pbr-subset-and-host-surface.md) 中第 1 条（Present / 帧泵）。0003 其余（PBR 子集、资产缝、色域、Y-up、细 API、门禁形态）仍有效，门禁改为按 **0.2** 四端重验。

## Decision

1. **Present**：UI 层把 OS View/句柄交给 `EngineSurfaces.create(...)`（expect/actual）→ `EngineSurface`；不创建 OS 窗口的仍是引擎侧，但建面工厂在引擎包内（actual 才碰后端）。
2. **依赖**：`kmp-scene-3d` 对 `kmp-wgpu` / `kmp-wgpu-surface` 用 `implementation`，禁止 `api` 透出。本波 **单 artifact**；换后端靠以后大版本，不先拆 `-wgpu` 包。
3. **帧循环**：`Engine` 拥有 `start`/`stop`；经可替换 **FramePump**（vsync/时钟源）要帧，**仍由引擎**在回调里调渲染。默认 common 固定步长；宿主可覆盖成真 vsync。一 Surface 一 Engine，由 UI 层创建/销毁。
4. **离屏**：公开 API 走引擎自有类型；稳定面不暴露 `Device`/`TextureView`。
5. **版本**：`0.1.x`（宿主注入 `GpuSurface` + 宿主外泵）仅本地 tip/历史，不 Central；**0.2 四端重验**。

## Consequences

- UI 层（含 KuiklyScene3d）目标态 **不** 直接依赖 wgpu；换后端不必改每个宿主的 Present 类型。
- 实现期仍可用 `GpuSurface` 内部包装；公开签名与 Maven 编译 classpath 不得泄漏。
- 须另 ADR/实现波改代码；本文件只钉契约。
