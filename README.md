# kmp-scene-3d

**KMP 完整渲染引擎核**（非游戏全家桶）：保留模式场景图 + PBR + 灯/影/IBL/动画/后处理/可观测；GPU 经 [kmp-wgpu](https://github.com/SoFarNoBug/kmp-wgpu)（**implementation**，不进公开面）。

对标 [Filament](https://github.com/google/filament) / [flutter_scene](https://pub.dev/packages/flutter_scene) 的**渲染与资产路径**；本库是引擎层，不是 WebGPU 绑定，也**不含**物理 / 音频 / 编辑器。

| | |
|---|---|
| 状态 | **目标 tip 0.5**（[ADR 0007](docs/adr/0007-complete-rendering-engine-0.5.md)）；GPU 余项主实现已落，**真机/端态未全绿前不升 tip** |
| 版本 | Unreleased `0.5.0`（实现进行中）；历史 tip `0.4` Content-Complete |
| Maven | `io.github.sofarnobug:kmp-scene-3d` · 桥包 `kmp-scene-3d-gltf`（0.5 起对外唯一 glTF 坐标） |
| GPU | `kmp-wgpu` + `kmp-wgpu-surface`（本地 `includeBuild`；Engine-HDR / Query 等见 wgpu ADR 0010） |
| License | 拟 MIT（随首发） |

## 能力一览

状态列：✓ 可用 · ◐ 部分（端态或缺增强）· ✗ 0.5 验收未齐

### 场景 · 几何 · 材质

| 能力 | 状态 | 说明 |
|---|---|---|
| `Scene` / `Node` 树、局部 TRS | ✓ | 默认保留层次；`bakeWorldTransforms` 为 opt-in |
| `Mesh` 12-float（pos/nrm/uv/tangent） | ✓ | `CuboidGeometry` 等 |
| `Mesh.skinned` 20-float（+joints/weights） | ✓ | 双 pipeline + joint UBO + VS skinning |
| `PhysicallyBasedMaterial` | ✓ | baseColor / MR / normal / AO / emissive 因子+贴图；`AlphaMode` OPAQUE/MASK/BLEND |
| BLEND 按距排序 | ✓ | OPAQUE→MASK→BLEND |
| `ColorSpace.SrgbPbr`、右手 Y-up | ✓ | |

### 灯光 · 阴影 · 环境

| 能力 | 状态 | 说明 |
|---|---|---|
| `DirectionalLight` / `PointLight` / `SpotLight` | ✓ | `Scene.maxLights` 默认 32；`truncatedLights` 可查 |
| 方向光 **CSM ≥2** + PCF | ✓ | `ShadowSettings`；`DirectionalLight.castShadows` |
| 点光 / 聚光 shadow map | ✓ | 各最多 1；`pointEnabled` / `spotEnabled` + `castShadows` |
| `Environment.studio()` + irradiance + specular cube | ✓ | 无自定义面时程序化小 cube；FS 反射采样 |
| IBL 强度 / 旋转字段 | ◐ | intensity 进着色；rotation 字段保留（后续跟波） |

### 相机 · 控制 · 拾取

| 能力 | 状态 | 说明 |
|---|---|---|
| `PerspectiveCamera` / `OrthographicCamera` | ✓ | `exposureEv` 与后处理曝光打通 |
| `OrbitController` / `TurntableController` | ✓ | 核内程序驱动 |
| `Picker` / `Engine.pick` | ✓ | 视口射线命中，无物理引擎 |

### 动画 · 蒙皮

| 能力 | 状态 | 说明 |
|---|---|---|
| `Animation` / `AnimationPlayer` | ✓ | 节点 TRS + Morph 采样播放 |
| `Skin` / `Node.skin` / `morphWeights` | ✓ | draw 前 `updateJointMatrices`；GPU 关节 UBO |
| glTF skins / animations / JOINTS·WEIGHTS | ✓ | `IrGltfLoader` + `loadAnimations` |

### 后处理 · 性能

| 能力 | 状态 | 说明 |
|---|---|---|
| HDR 中间缓冲 `RGBA16_FLOAT` | ✓ | `PostProcessSettings.enabled` 或 `renderScale<1` 时启用 |
| Tone map ACES / PBR Neutral + 曝光/对比/饱和 | ✓ | `PostProcessShaders` |
| FXAA / bloom | ✗ | 开关字段有，全栈未开（非本波） |
| DRS（`DynamicResolutionSettings` → `renderScale`） | ✓ | 中间 RT 按比例缩小再 blit |
| 视锥粗筛 / `MeshLod` / `MeshInstanceBatch` | ✓ | |
| `FramePerfSample`（fps / frameMs / drawCalls / …） | ✓ | |
| `gpuMs` | ◐ | Android/iOS/Ohos Present Query；无 feature / H5 → **NaN** |

### 资产 · 贴图

| 能力 | 状态 | 说明 |
|---|---|---|
| `kmp-scene-3d-gltf`：GLB→Scene | ✓ | Draco；缺切线生成；默认不烘世界矩阵 |
| KTX2 未压缩 RGBA8 | ✓ | `Ktx2BasisDecoder` |
| Basis UASTC / ETC1S transcoder | ◐ | **Android** `kmp-ktx2-native` JNI；其它端诚实抛错 |
| 核内无 glTF/Draco 依赖 | ✓ | 桥包可选 |

### Engine · Surface

| 能力 | 状态 | 说明 |
|---|---|---|
| `Engine` / `EngineSurface` / `EngineSurfaces` | ✓ | 一 Surface 一 Engine；零公开 wgpu |
| `FramePump`（固定步长 / 宿主驱动） | ✓ | |
| Present + `suspend` 离屏 `renderOffscreen` | ✓ | 成功路径有像素 |
| 跨帧 GPU 缓存（mesh/texture/pipeline） | ✓ | `destroyGpuCache` |

细节与 Breaking 见 [CHANGELOG.md](CHANGELOG.md)；术语见 [CONTEXT.md](CONTEXT.md)。

## 分层

```text
UI 层（KuiklyScene3d / 原生 / CMP …）
    │  EngineSurfaces / FramePump
    ▼
kmp-scene-3d     ← 本库核（Scene / Engine / Renderer / …）
    │  implementation
    ▼
kmp-wgpu (+ surface)  ← 可换图形底座

（可选）kmp-scene-3d-gltf →（内）kmp-gltf → kmp-draco
                         ↘ kmp-ktx2-native（Android Basis）
```

## 文档

- [CONTEXT.md](CONTEXT.md) — 术语与边界
- [docs/runbook.md](docs/runbook.md) — 编译门 / includeBuild / Basis / 经 Kuikly 狗粮
- [docs/roadmap.md](docs/roadmap.md) — 版本板与后置
- [ADR](docs/adr/) — **0007** = 0.5 目标；**0006** = 0.4
- [CHANGELOG.md](CHANGELOG.md) — 已落地 / BLOCKED
- [docs/device-check-list.md](docs/device-check-list.md) — 端态门禁
- [kmp-ktx2-native/README.md](kmp-ktx2-native/README.md) — Basis Android 构建
- UI 四端起服：[KuiklyScene3d/CONTRIBUTING.md](../KuiklyScene3d/CONTRIBUTING.md)

## 非目标（核）

物理 / 音频 / 编辑器 / **主核内** glTF 解析 / Kuikly 一等依赖 / 第二图形 API / C++ 核 / Clearcoat·transmission·OIT·TAA 等增强（不挡 0.5 叙事，见 ADR 0007 §非本 tip）。真 glb 走同仓桥包。
