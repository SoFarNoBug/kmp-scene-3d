# kmp-scene-3d · AI 协作路由

## 项目概况

- 产品：**kmp-scene-3d**（KMP 薄 3D 引擎核）
- 身份：**ADR 0001** · **0002** · **0003**（0.1 MVP）· **0004**（**0.2** 公开面零 wgpu）· **0005**（**0.3** FramePerf 推送）
- Maven：`io.github.sofarnobug:kmp-scene-3d`（**0.3** 目标含 Perf；**0.2** Present 已定；0.1 tip 仅历史）；包名 `com.jlj.kmp.scene3d`
- GPU：首发 `kmp-wgpu` / `kmp-wgpu-surface` **0.7.0**，仅 **implementation**；本地 `includeBuild("../kmp-wgpu")`；不引 C++；Rust 不进本仓引擎核
- 后继资产：`kmp-gltf`（另仓另波）；UI 层另仓（如 KuiklyScene3d）
- 门禁表：[docs/device-check-list.md](docs/device-check-list.md)

## 接手阅读顺序

1. 本文件
2. [CONTEXT.md](CONTEXT.md)
3. [ADR 0001](docs/adr/0001-independent-thin-engine-core.md) · [0002](docs/adr/0002-scene-graph-renderer-split.md) · [0003](docs/adr/0003-mvp-pbr-subset-and-host-surface.md) · [0004](docs/adr/0004-engine-public-api-hides-wgpu-0.2.md) · [0005](docs/adr/0005-frame-perf-push-contract-0.3.md)
4. [README.md](README.md)
5. 同伴：[kmp-wgpu](../kmp-wgpu/) CONTEXT + ADR 0009（Engine substrate）

## 硬规则（摘录）

1. 引擎核 **Kotlin**；禁止把场景图下沉成 Rust/C++ 第二套绑定（除非新 ADR 推翻）。
2. 只走 wgpu **细 API**（实现内）；禁止 Renderer 主路径包 `ModelPass` / `FullscreenPass`。
3. **零** Kuikly 或其它 UI 框架必选依赖；UI 适配另模块另波。
4. **0.2**：公开面用 `EngineSurface` / `EngineSurfaces`；禁止 `api` 透出 wgpu；核不创建 OS 窗口。
5. 右手 Y-up；色域默认可配置且默认 PBR/sRGB 约定。
6. 改身份 / 边界先改 CONTEXT + ADR。

## 仓库地图（目标）

| 路径 | 用途 |
|---|---|
| `kmp-scene-3d/` | Kotlin Multiplatform 库 |
| `sample/` 或端壳 | 四端冒烟（注入 surface） |
| `docs/` | CONTEXT · ADR · plans |
