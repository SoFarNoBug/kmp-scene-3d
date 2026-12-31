# kmp-scene-3d

> **给 Kotlin Multiplatform 应用一颗真 3D 引擎核。**
> 保留模式场景图 + PBR 材质 + 灯/影/IBL + 蒙皮动画 + HDR 后处理 + 离屏回读，**一套 Kotlin 代码覆盖 Android / iOS / HarmonyOS / Web**；GPU 细节全部藏在内部（经 [kmp-wgpu](https://github.com/SoFarNoBug/kmp-wgpu) 0.9，不进公开面）。

对标 [Filament](https://github.com/google/filament) / [flutter_scene](https://pub.dev/packages/flutter_scene) 的**渲染与资产路径**；是引擎核，不是 WebGPU 绑定，也**不含**物理 / 音频 / 编辑器。

```kotlin
val engine = Engine()
val scene = engine.createScene(ambient = 0.1f)
scene.addLight(DirectionalLight(direction = Vec3(-0.4f, -1f, -0.3f).normalized(), intensity = 2.2f))
scene.addNode(
    Node(
        mesh = CuboidGeometry.create(),
        material = PhysicallyBasedMaterial(
            baseColorFactor = floatArrayOf(0.8f, 0.4f, 0.2f, 1f),
            metallic = 0.15f, roughness = 0.45f,
        ),
    ),
)
val camera = PerspectiveCamera(position = Vec3(2.2f, 1.6f, 2.8f), target = Vec3.ZERO)
engine.setContent(scene, camera)
// 平台侧 EngineSurfaces.create(...) 建面 → engine.attach(surface) → engine.start()
```

## 支持平台

| 平台 | 图形后端（经 kmp-wgpu） | 接入方式 |
|---|---|---|
| **Android** | Vulkan（旧 Exynos 自动 GL 优先） | `EngineSurfaces.create(android.view.Surface, w, h)` |
| **iOS** | Metal（模拟器 arm64 / 真机 arm64） | `EngineSurfaces.create(CAMetalLayer*, w, h)` |
| **HarmonyOS** | GLES | `EngineSurfaces.create(OHNativeWindow*, w, h)` |
| **Web / H5** | WebGPU 优先，WebGL2 兜底（wasm） | `EngineSurfaces.create(HTMLCanvasElement, w, h)` |

四端编译与冒烟已通过（经 [KuiklyScene3d](https://github.com/SoFarNoBug/KuiklyScene3d) 壳验证：三星 SM-A505F / iPhone Duo 模拟器 / 华为 Mate 60 Pro / Chromium h5-smoke 4/4；iOS 物理真机待测）。0.5 各能力端态勾选以 [docs/device-check-list.md](docs/device-check-list.md) 为准。

## 能做什么

| 分类 | 能力 |
|---|---|
| 场景 · 几何 · 材质 | `Scene` / `Node` 保留层次场景图（局部 TRS / `localTransform`）；`Mesh` 12-float（pos/nrm/uv/tangent）+ 蒙皮 20-float；`PhysicallyBasedMaterial` 完整 lit（baseColor / metallic-roughness / normal / AO / emissive 因子 + 贴图）；`AlphaMode` OPAQUE / MASK / BLEND（透明按距离排序） |
| 灯光 · 阴影 · 环境 | `DirectionalLight` / `PointLight` / `SpotLight`（`maxLights` 默认 32，`truncatedLights` 可查）；方向光 CSM ≥2 + PCF；点光 / 聚光 shadow map；`Environment.studio()` + irradiance + specular cube IBL |
| 相机 · 交互 | `PerspectiveCamera`（`exposureEv` 与后处理打通）/ `OrthographicCamera`；`OrbitController` / `TurntableController`；`Picker` / `Engine.pick` 视口射线拾取 |
| 动画 · 蒙皮 | `Animation` / `AnimationClip` / `AnimationPlayer`（节点 TRS 关键帧 + Morph 权重采样）；`Skin`（≤64 关节，Renderer 每帧刷新）；glTF 蒙皮/动画经桥包导入 |
| 后处理 · 性能 | HDR `RGBA16_FLOAT` 中间缓冲；ACES / PBR Neutral tone map + 曝光/对比/饱和；动态分辨率 DRS；视锥粗筛 / `MeshLod`；`FramePerfSample`（fps / frameMs / drawCalls / tris / `gpuMs`，无 Query 时诚实 NaN） |
| 离屏 · 引擎 | `suspend Engine.renderOffscreen(...)` → `EngineImage`（RGBA 字节）；`Engine` / `EngineSurface` / `EngineSurfaces`；可替换 `FramePump`（固定步长 / 宿主 vsync）；跨帧 GPU 缓存；失败 `onRenderError` |
| 资产 | `kmp-scene-3d-gltf`：GLB → `Scene`（Draco、缺切线自动生成、默认保留节点层次）；KTX2 解码（未压缩 RGBA8 全端；Basis 超压缩 Android 原生加速） |

尚未实现 / 诚实边界：FXAA/bloom 仅有开关字段未接渲染栈；Basis 转码仅 Android；无物理 / 音频 / 编辑器 / 主核内 glTF 解析。

## 这套库怎么分层

```text
UI 层（KuiklyScene3d / 原生 / Compose Multiplatform …）
    │  EngineSurfaces + FramePump
    ▼
kmp-scene-3d              ← 本仓：Scene / Camera / Lights / Renderer / Engine
    │  implementation（公开面零 wgpu 类型）
    ▼
kmp-wgpu (+ surface)      ← GPU 底座（WebGPU 风格原语）

可选资产：kmp-scene-3d-gltf → kmp-gltf → kmp-draco
                             ↘ kmp-ktx2-native（Android Basis）
```

## 文档地图

| 你是 | 看哪里 |
|---|---|
| 路人 / 想了解这是什么 | 本 README |
| 想接入、在自己的 App/UI 层里用引擎（或它的编码 AI） | **[docs/guide.md](docs/guide.md)**：全部 API 与用法（引擎、场景、材质、灯影、动画、后处理、拾取、离屏、glTF） |
| 维护本仓、改代码/改 GPU 路径、跑编译门与狗粮 | [CONTRIBUTING.md](CONTRIBUTING.md)（开发者文档） · [AGENTS.md](AGENTS.md)（维护者 AI 硬规则） |
| 查术语 / 设计决定 | [CONTEXT.md](CONTEXT.md) · [docs/adr/0007](docs/adr/0007-complete-rendering-engine-0.5.md)（0.5 目标） |
| 版本与进度 / 门禁 / 起服排障 | [CHANGELOG.md](CHANGELOG.md) · [docs/roadmap.md](docs/roadmap.md) · [docs/device-check-list.md](docs/device-check-list.md) · [docs/runbook.md](docs/runbook.md) |
| 底层 GPU 原语 | [kmp-wgpu README](https://github.com/SoFarNoBug/kmp-wgpu) |
| Kuikly UI 接入 | [KuiklyScene3d](https://github.com/SoFarNoBug/KuiklyScene3d) |

## 版本与包

| | |
|---|---|
| Maven | `io.github.sofarnobug:kmp-scene-3d` · `kmp-scene-3d-gltf`（唯一 glTF 桥座标） |
| GPU 依赖 | `kmp-wgpu` + `kmp-wgpu-surface` **0.9.0**（`implementation`） |
| 状态 | 目标版本 0.5（ADR 0007）；历史 0.4 Content-Complete 已落地 |
| License | 拟 MIT（随首发） |
