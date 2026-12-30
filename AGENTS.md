# kmp-scene-3d · AI 协作路由

## 项目概况

- 产品：**kmp-scene-3d**（KMP 薄 3D 引擎核）
- 身份：**ADR 0001**–**0006**；当前 tip **0.4** Content-Complete（主实现已落地；真机/渠道待发）
- Maven：`kmp-scene-3d`（核）· `kmp-gltf` · `kmp-scene-3d-gltf`（ADR 0006）；包名 `com.jlj.kmp.scene3d`
- GPU：首发 `kmp-wgpu` / `kmp-wgpu-surface` **0.7.0**，仅 **implementation**；本地 `includeBuild("../kmp-wgpu")`
- 资产：同仓 `kmp-gltf`（IR，硬依赖 `kmp-draco`）；桥 `kmp-scene-3d-gltf`（v1 烘焙扁平 + 按名跳过 outline）；UI 层另仓 KuiklyScene3d
- 门禁表：[docs/device-check-list.md](docs/device-check-list.md) · Tokyo 可执行档在 KuiklyScene3d `docs/reviews/device-check-list/`

## 接手阅读顺序

1. 本文件
2. [CONTEXT.md](CONTEXT.md)
3. [docs/roadmap.md](docs/roadmap.md)
4. [ADR 0001](docs/adr/0001-independent-thin-engine-core.md)–[0005](docs/adr/0005-frame-perf-push-contract-0.3.md) · **[0006](docs/adr/0006-content-complete-0.4.md)**（当前 tip）
5. [README.md](README.md)
6. 同伴：[kmp-wgpu](../kmp-wgpu/) CONTEXT + ADR 0009（Engine substrate）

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
| `docs/` | CONTEXT · roadmap · ADR · plans |
