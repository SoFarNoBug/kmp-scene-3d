# kmp-scene-3d 接入指南（0.9 / 0.5 目标）

写给**要接入本库的人（以及宿主项目的编码 AI）**：本库都有哪些 API、每类 API 怎么用、平台入口怎么接。
本仓是**引擎核**：负责 Scene / Camera / Renderer / GPU 提交，**不拥有 OS 窗口**，也不含 Kuikly 依赖。要在 Kuikly 里用 → [KuiklyScene3d 接入指南](../../KuiklyScene3d/docs/guide.md)。
代码省略 import；公开类型都在 `com.jlj.kmp.scene3d`，glTF 桥在 `com.jlj.kmp.scene3d.gltf`。

## 1. 依赖

```kotlin
// 引擎核
implementation("io.github.sofarnobug:kmp-scene-3d:<version>")
// 需要加载真实 glb/glTF（Draco、KTX2、蒙皮）时加桥包
implementation("io.github.sofarnobug:kmp-scene-3d-gltf:<version>")
```

- 图形底座 `kmp-wgpu` / `kmp-wgpu-surface` 0.9.0 由本仓 **implementation** 引入：公开面不出现 wgpu 类型，也不需要宿主直接依赖它。各端原生 GPU 库（`libkmp_wgpu_native.so` / `KmpWgpuNative.xcframework` / wasm）随该依赖分发。
- Android Basis 超压缩贴图还要把 `kmp-ktx2-native` 的 `libkmp_ktx2_native.so` 打进 App（构建见 [CONTRIBUTING.md](../CONTRIBUTING.md)）。
- 版本号取 `gradle.properties`（`MAVEN_VERSION`）；本地联调走 `includeBuild`，见 [CONTRIBUTING.md](../CONTRIBUTING.md)。

## 2. API 全景

| 对象 | 作用 |
|---|---|
| `Engine` | **引擎门面**：一 Surface 一 Engine，持有帧循环与 Renderer；`attach` / `setContent` / `start` / `stop` / `resize` / `pick` / `renderOffscreen` / `destroy` |
| `EngineSurface` / `EngineSurfaces` | 引擎可画目标与平台建面工厂（四端原生入口；`suspend create(...)`） |
| `FramePump` / `FixedStepFramePump` / `HostDrivenFramePump` | 要帧时钟源；默认固定 16ms，宿主可换成平台 vsync |
| `Scene` / `Node` | 保留模式场景根与节点（TRS / 局部矩阵 / 网格 / 材质 / 蒙皮 / LOD / 子节点） |
| `Mesh` / `CuboidGeometry` | CPU 网格（12-float 或蒙皮 20-float 交错顶点 + 索引）；内置长方体工厂 |
| `PhysicallyBasedMaterial` / `AlphaMode` | PBR 材质：baseColor / metallic-roughness / normal / AO / emissive（因子 + 贴图）、alphaMode |
| `DirectionalLight` / `PointLight` / `SpotLight` / `Environment` | 灯光与环境（IBL / irradiance / ambient） |
| `ShadowSettings` / `ShadowCascades` | 阴影配置（方向光 CSM、点光/聚光阴影）与级联计算辅助 |
| `PerspectiveCamera` / `OrthographicCamera` / `OrbitController` / `TurntableController` | 相机与核内交互控制器 |
| `Animation` / `AnimationClip` / `AnimationPlayer` / `AnimationChannel` / `Skin` | 动画采样播放与蒙皮 |
| `PostProcessSettings` / `ToneMap` / `DynamicResolutionSettings` | HDR 后处理开关与动态分辨率 |
| `Picker` / `Ray` / `PickHit` | 视口射线拾取 |
| `FramePerfSample` / `FramePerfListener` | 约 1s 一窗的性能采样 |
| `EngineImage` | 离屏渲染结果（RGBA 字节） |
| `GltfLoader` / `GltfLoadOptions` / `GltfLoadException` / `NoOpGltfLoader` | glTF 加载扩展点（真实现在 `kmp-scene-3d-gltf`） |
| `Ktx2Decoder` / `DecodedTexture` / `NoOpKtx2Decoder` | KTX2 解码扩展点（真实现 `Ktx2BasisDecoder`） |
| `ColorSpace` / `Vec3` / `Mat4` | 色域策略与数学类型（右手 Y-up） |

## 3. 最小可用流程

### 3.1 建 Scene 与相机（common 代码）

```kotlin
val engine = Engine()
val scene = engine.createScene(ambient = 0.1f) // environment 默认 Environment.studio()
scene.addLight(DirectionalLight(direction = Vec3(-0.4f, -1f, -0.3f).normalized(), intensity = 2.2f))
scene.addNode(
    Node(
        name = "cube",
        mesh = CuboidGeometry.create(1.2f, 1.2f, 1.2f),
        material = PhysicallyBasedMaterial(
            baseColorFactor = floatArrayOf(0.8f, 0.4f, 0.2f, 1f),
            metallic = 0.15f,
            roughness = 0.45f,
        ),
    ),
)
val camera = PerspectiveCamera(position = Vec3(2.2f, 1.6f, 2.8f), target = Vec3.ZERO)
engine.setContent(scene, camera)
```

### 3.2 平台建面（`suspend`）并挂到 Engine

| 平台 | 入口（创建 `EngineSurface?`） | 传入对象 |
|---|---|---|
| Android | `EngineSurfaces.create(surface, width, height)` | `android.view.Surface`（SurfaceView / TextureView 的 Surface） |
| iOS | `EngineSurfaces.create(metalLayer, width, height)` | `CAMetalLayer*`（`COpaquePointer?`） |
| HarmonyOS | `EngineSurfaces.create(nativeWindow, width, height)` | `OHNativeWindow*`（`COpaquePointer?`） |
| H5 | `EngineSurfaces.create(canvas, width, height)` | `org.w3c.dom.HTMLCanvasElement` |

```kotlin
// 以 Android 为例（iOS/鸿蒙/H5 只换第一个参数；均需在协程里调用）
suspend fun attachAndroid(engine: Engine, surface: android.view.Surface, w: Int, h: Int) {
    val es = EngineSurfaces.create(surface, w, h)
        ?: error(EngineSurfaces.lastCreateError().ifBlank { "EngineSurfaces.create failed" })
    engine.attach(es)      // 一 Engine 一 Surface；重复 attach 会先销毁旧 Surface
    engine.start()         // 启动默认 FixedStepFramePump（约 16ms）
}
```

- `engine.resize(w, h)` 转发到 Surface 重配；`engine.destroy()` 停止泵、销毁 GPU 缓存并释放 Surface。`EngineSurface` 另有 `width`/`height`/`configure(w,h)`/`preferredFormat()`/`destroy()`（一般由 Engine 或平台层管理）。
- `EngineSurfaces.lastCreateError()` 给出建面失败原因（无适配器 / 原生运行时不可用 / 传参为空）。

### 3.3 帧泵：默认自驱 vs 宿主 vsync

- 默认：`engine.framePump` 是 `FixedStepFramePump(intervalMs = 16)`，`engine.start()` 后自行计时；适合 Demo / 桌面式外壳 / H5。
- 宿主 vsync（iOS `CADisplayLink`、鸿蒙 XComponent 帧回调等）：换成 `HostDrivenFramePump`，每帧由宿主 `pulse(dt)`：

```kotlin
val pump = HostDrivenFramePump()
engine.framePump = pump
engine.start()
// 平台 vsync 每帧：
pump.pulse(dtSeconds)
```

- `engine.stop()` 停泵但保留状态；`start()` 可重入。可自定义 `FramePump` 接口（`start(onFrame)` / `stop()`）。
- 引擎每帧只做：`animationPlayer?.tick(dt)` → `renderer.renderScale = dynamicResolution.scale` → 渲染提交。宿主自己的业务动画（自转、相机轨道）放在自己的驱动/UI 侧。

## 4. Engine API

| 成员 | 说明 |
|---|---|
| `Engine(colorSpace = ColorSpace.SrgbPbr, renderer = Renderer())` | 可配置色域策略（`SrgbPbr` 默认 / `LinearNonSrgb`） |
| `createScene(ambient = 0.08f, environment = Environment())` | 建 `Scene`（继承引擎 `colorSpace`） |
| `attach(surface: EngineSurface)` | 绑定 Surface（替换旧的并销毁） |
| `setContent(scene, camera)` | 设置当前渲染内容（相机类型为 `PerspectiveCamera`） |
| `resize(width, height)` | Surface 尺寸变化 |
| `start()` / `stop()` | 启停帧循环（`framePump.start { dt -> ... }`） |
| `pick(x, y): PickHit?` | 视口像素拾取（坐标相对 Surface 左上角像素） |
| `suspend renderOffscreen(scene, camera, width, height, clearR=0.05f, clearG=0.05f, clearB=0.08f, clearA=1f): EngineImage` | 离屏渲染 + 回读（独立 renderer，不破坏 Present 缓存） |
| `destroy()` | 释放 Surface / GPU 缓存 / 默认泵 |
| `onRenderError: ((Throwable) -> Unit)?` | 每帧提交异常回调（不抛出毁帧） |
| `framePump: FramePump` | 可替换；设置时若正在运行会自动 restart |
| `animationPlayer: AnimationPlayer?` | 非空时每帧自动 `tick(dt)` |
| `dynamicResolution: DynamicResolutionSettings` | DRS 自动调 `renderer.renderScale` |
| `perfListener: FramePerfListener?` | 非空才统计并约 1s 推一次 `FramePerfSample` |
| `lastGpuMs: Float` | 最近一次成功提交的 GPU ms（不可用为 `NaN`） |

## 5. 场景图、网格与材质

```kotlin
val root = Node(name = "root")
val child = Node(name = "cube", mesh = CuboidGeometry.create(), material = PhysicallyBasedMaterial())
root.addChild(child)                 // 默认保留层次；child.position/rotation/scale 或 localTransform
scene.addNode(root)

child.mesh = Mesh(vertexInterleaved = verts12, indices = idx)   // 非蒙皮 12 float/顶点
child.meshLod = MeshLod(levels = listOf(hiMesh, loMesh), switchDistances = floatArrayOf(10f))
child.skin = skin                     // 蒙皮网格：Mesh(..., skinned = true)，每顶点 20 float
```

- `Node`：`name`、`position`、`rotation`、`scale`、`localTransform: Mat4?`（设置后优先于 TRS）、`mesh`、`material`、`skinned` 相关 `skin`/`morphWeights`、`meshLod`；`children`、`addChild`、`removeChild`、`computeLocalMatrix()`、`computeWorldMatrix(parentWorld)`。
- `Scene`：`ambient`、`environment`、`colorSpace`、`maxLights`（默认 32）、`shadowSettings`、`postProcess`、`frustumCulling`；`truncatedLights`（本帧被上限截断的灯数）；`addNode`/`removeNode`、`addLight`/`removeLight`（三种灯各自重载）、`nodes`、`directionalLights`、`pointLights`、`spotLights`（`lights` 已弃用，等同 `directionalLights`）。
- `Mesh(vertexInterleaved, indices, skinned = false)`：非蒙皮每顶点 12 float = pos3 + nrm3 + uv2 + tangent4；蒙皮每顶点 20 float = 前述 + joints4 + weights4。`CuboidGeometry.create(width=1, height=1, depth=1)` 生成原点居中长方体。`MeshLod(levels, switchDistances)` 按距离选档（`levels[0]` 最精细）。
- `PhysicallyBasedMaterial`：`baseColorFactor`(4)、`metallic`、`roughness`、`baseColorTextureBytes/Width/Height`、`normalTexture*`、`metallicRoughnessTexture*`、`occlusionTexture*`、`emissiveFactor`(3)、`emissiveTexture*`、`alphaMode`（`OPAQUE`/`MASK`/`BLEND`）、`alphaCutoff`、`doubleSided`。贴图字节为紧密 RGBA8。
- 约定：**右手 Y-up**；`ColorSpace.SrgbPbr` 下 albedo 按 sRGB 意图、光照线性。BLEND 物体按相机距离排序，绘制顺序 OPAQUE → MASK → BLEND。

## 6. 相机与控制器

```kotlin
val cam = PerspectiveCamera(position = Vec3(0f, 1.5f, 4f), target = Vec3.ZERO, fovyRadians = 0.785f, exposureEv = 0f)
val orbit = OrbitController(target = cam.target, distance = 4f, yawRadians = 0f, pitchRadians = 0.4f)
orbit.orbit(deltaYaw = 0.05f, deltaPitch = 0.02f)   // 弧度增量
orbit.zoom(factor = 1.1f)                           // 距离乘/除因子
orbit.pan(right = 0.1f, up = 0.0f)
orbit.applyTo(cam)                                  // 写回 camera.position
```

- `PerspectiveCamera`：`position`/`target`/`up`/`fovyRadians`/`near`/`far`/`exposureEv`；`viewMatrix()`、`projectionMatrix(aspect)`、`viewProjectionMatrix(aspect)`。
- `OrthographicCamera`：`position`/`target`/`up`/`left`/`right`/`bottom`/`top`/`near`/`far`；同三组矩阵方法（投影无需 aspect）。
- `OrbitController`：字段 `target`/`distance`/`yawRadians`/`pitchRadians`/`minDistance`/`maxDistance`；`applyTo(camera)`、`orbit(deltaYaw, deltaPitch)`、`zoom(factor)`、`pan(right, up)`。大模型记得按初始距离抬高 `maxDistance`。
- `TurntableController`：字段 `target`/`distance`/`yawRadians`/`height`；`applyTo(camera)`。
- `Engine.pick(x, y)` 需要先 `setContent(scene, camera)`；坐标是 Surface 左上起像素，内部按 AABB 近似命中最近节点。

## 7. 灯光、阴影与环境

```kotlin
scene.addLight(
    DirectionalLight(
        direction = Vec3(-0.4f, -1f, -0.3f).normalized(), // 光线行进方向（光源→场景）
        color = Vec3(1f, 0.98f, 0.95f),
        intensity = 2.2f,
        castShadows = true,
    ),
)
scene.addLight(PointLight(position = Vec3(1.5f, 2f, 1f), intensity = 6f, range = 10f))
scene.addLight(SpotLight(position = Vec3(0f, 3f, 0f), direction = Vec3(0f, -1f, 0f), innerConeRadians = 0.3f, outerConeRadians = 0.6f))
scene.shadowSettings.enabled = true                  // 总开关；另有 directionalEnabled / pointEnabled / spotEnabled
scene.environment = Environment.studio(intensity = 1f, rotationRadians = 0f)
```

- 灯字段：`DirectionalLight(direction, color, intensity, castShadows)`；`PointLight(position, color, intensity, range, castShadows)`（`range ≤ 0` 表示极大范围）；`SpotLight(position, direction, color, intensity, range, innerConeRadians, outerConeRadians, castShadows)`。
- 前向灯上限 `scene.maxLights`（默认 32）；被截断数量看 `scene.truncatedLights`。
- `ShadowSettings`：`enabled`、`cascadeCount`（≥2，默认 3）、`mapSize`（默认 1024）、`pcfRadius`（默认 1.5）、`directionalEnabled`、`pointEnabled`、`spotEnabled`。只有 `castShadows = true` 的灯参与投影；点光/聚光各取首个投影灯。`ShadowCascades.directionalViewProjs(...)` 供自定义级联使用。
- `Environment`：`color`、`intensity`、`rotationRadians`、`specularCubeFacesRgba`（6 面，或 null 用程序化 studio cube）、`specularSize`、`irradianceRgb`（null 时用 `color`）。`Environment.studio(intensity, rotationRadians)` = 冷灰天空 + 暖地板 irradiance。`intensity` 已进着色，`rotationRadians` 字段保留（后续增强）。

## 8. 动画与蒙皮

```kotlin
val player = AnimationPlayer(root)                            // 绑一棵场景子树
val clip = player.add(AnimationClip(animation, speed = 1f, looping = true))
player.play(clip)
engine.animationPlayer = player                               // Engine 每帧自动 tick(dt)
```

- `Animation(name, durationSeconds, channels)`；`AnimationChannel` 密封类：`Translation`、`Rotation`（xyzw 四元数）、`Scale`、`MorphWeights(nodeName, times, values, weightCount)`。`AnimationClip(animation, speed, looping, weight)`，`AnimationPlayer(root)` 有 `add(clip)`、`play(clip)`、`stop(clip)`、`tick(dtSeconds)`（按节点名查找并写回 `position`/`rotation`/`scale` 或 `morphWeights`）。
- `Skin(jointNames, inverseBindMatrices)`：每关节 16 float 逆绑定矩阵（列主），`jointMatrices` 运行时缓冲；`updateJointMatrices(root)` 在 `root` 子树按关节名计算 `world × IBM`。Renderer 每帧自动刷新有 `skin` 的节点（≤64 关节）。蒙皮网格用 `Mesh(..., skinned = true)`。
- Morph 权重由动画写入 `node.morphWeights`；当前 WebGPU/PBR 管线尚未消费 Morph 形变（仅采样）。

## 9. 后处理与动态分辨率

```kotlin
scene.postProcess.enabled = true          // 开 HDR 路径（RGBA16_FLOAT 中间缓冲 + blit）
scene.postProcess.toneMap = ToneMap.ACES  // NONE / ACES / PBR_NEUTRAL
scene.postProcess.exposure = 0f
scene.postProcess.contrast = 1f
scene.postProcess.saturation = 1f
camera.exposureEv = 0f                     // 与后处理曝光叠加
```

- `PostProcessSettings`：`enabled`、`toneMap`、`exposure`、`contrast`、`saturation`；`fxaa` / `bloom` / `bloomThreshold` / `bloomIntensity` 字段存在但当前渲染栈未实现（诚实说明，别指望开关生效）。
- 何时进 HDR：`!glSafeMode && (postProcess.enabled || renderScale < 0.999f)`；GL 安全模式（backend 含 `gl`）跳过 HDR 与实时阴影，直接 LDR 出屏。
- DRS：`engine.dynamicResolution`（`DynamicResolutionSettings`：`enabled`、`scale`、`minScale`、`maxScale`、`targetFrameMs`），每窗平均 `frameMs` 超 `targetFrameMs*1.25` 时 `scale *= 0.9`，低于 `*0.85` 时 `*1.05`，夹在 `[minScale, maxScale]`。

## 10. 拾取

```kotlin
val hit = engine.pick(viewportX, viewportY)   // 像素坐标，左上为原点
hit?.let { println("${it.node.name} dist=${it.distance} point=${it.worldPoint}") }
```

- `Engine.pick(x, y): PickHit?`；`PickHit(node, distance, worldPoint)`。也可直接用 `Picker.screenRay(camera, x, y, width, height)` 与 `Picker.pickClosest(scene, ray)`（AABB 近似，不依赖物理引擎）。

## 11. 离屏渲染

```kotlin
val image: EngineImage = engine.renderOffscreen(
    scene, camera, width = 512, height = 512,
    clearR = 0.05f, clearG = 0.05f, clearB = 0.08f, clearA = 1f,
)
// image.width / image.height / image.rgbaBytes（RGBA8，行紧密；有错误会抛异常）
```

- `suspend fun renderOffscreen(...)` 内部独立 `Renderer` + 新设备，支持任意时刻抓帧（缩略图、头像、单测断言），不挤占 Present 的 GPU 缓存；失败抛异常（不会返回空图像）。

## 12. 性能采样与可观测

```kotlin
engine.perfListener = FramePerfListener { s ->
    println("fps=${s.fps} frameMs=${s.frameMs} draws=${s.drawCalls} tris=${s.triangleApprox} gpuMs=${s.gpuMs}")
}
```

- `FramePerfSample(fps, frameMs, drawCalls, triangleApprox, gpuMs)`：约 1 秒一窗；`frameMs` 是 CPU 提交墙钟均值，`gpuMs` 依赖后端时间戳 Query（无 TIMESTAMP_QUERY / H5 / GLES 下诚实为 `NaN`）。
- 渲染 submit 失败走 `engine.onRenderError`；建面失败看 `EngineSurfaces.lastCreateError()`；`engine.lastGpuMs` 可随时读。
- 只有挂了 `perfListener` 才记账（含 DRS 的 `adapt`）。

## 13. glTF / KTX2（`kmp-scene-3d-gltf`）

```kotlin
val loader = IrGltfLoader()
try {
    loader.loadInto(
        scene = scene,
        bytes = glbBytes,
        options = GltfLoadOptions(bakeWorldTransforms = false, skipOutlineMaterials = true),
    )
} catch (e: GltfLoadException) {
    // 解析失败 / 节点环 / 资源坏等
}
```

- 依赖 `kmp-scene-3d-gltf`（内部 `IrGltfLoader : GltfLoader`；解析 Draco、缺切线用 `TangentGen` 生成、KTX2 贴图、蒙皮/材质/层次节点）。`GltfLoadOptions`：`bakeWorldTransforms` 默认 `false`（保留层次，true 才烘焙扁平）；`skipOutlineMaterials` 默认 `true`。主核只有 `GltfLoader` 接口与 `NoOpGltfLoader`（未接线会抛 `GltfLoadException`），不直接依赖 glTF/Draco。
- 动画：`IrGltfLoader.loadAnimations(doc)` 把 `GltfDocument` 动画转成 `List<Animation>`（节点名绑定）；`GltfDocument` 来自 `kmp-gltf` 的 `GltfDocument.parse(bytes)`，或直接用宿主/UI 层的加载封装（KuiklyScene3d 提供 `Scene3dGltf`）。
- KTX2：`Ktx2BasisDecoder`（`Ktx2Decoder` 实现）`decode(bytes): DecodedTexture(width, height, rgbaBytes, mipCount)`；未压缩 RGBA8 全端可用，Basis 超压缩仅 Android 走 `kmp-ktx2-native`，其余端诚实抛 `GltfLoadException`。
- H5 端 `IrGltfLoader` 默认图片解码只覆盖 PNG；宿主要加载带嵌入图（尤其 JPEG）的 glb 时，先用 `Scene3dH5GltfImages.withPreloadedDecoders(glb)`（`KuiklyScene3d` 提供，浏览器 `createImageBitmap` 预解码 + `GltfImageDecoders.setDefault`），加载完 `clearOverride()`。

## 14. 平台入口与排错

| 端 | 建面 | 注意 |
|---|---|---|
| Android | `EngineSurfaces.create(surface, w, h)` | Surface 尺寸变化时 `engine.resize(w, h)`；旧 Exynos 走 GL 安全模式（跳过 HDR/实时阴影） |
| iOS | `EngineSurfaces.create(metalLayer, w, h)` | 传 `CAMetalLayer*`；`drawableSize` 与像素尺寸对齐 |
| HarmonyOS | `EngineSurfaces.create(nativeWindow, w, h)` | 传 XComponent 的 `OHNativeWindow*`；GLES 路径 |
| H5 | `EngineSurfaces.create(canvas, w, h)` | 页面需先加载 kmp-wgpu wasm 并暴露 `window.__kmpWgpu`（见 [kmp-wgpu guide](../../kmp-wgpu/docs/guide.md) §11）；`gpuMs` 恒 `NaN` |

排错：

1. `EngineSurfaces.create` 返回 `null` → `EngineSurfaces.lastCreateError()`：常见为原生运行时未打包 / 设备无适配器 / 参数为空。
2. 画面黑 + `onRenderError` → 打印异常文本；GL 安全模式跳过实时阴影/HDR，别按 HDR 参数调光。
3. 看不到灯/阴影 → 检查是否 `scene.addLight(...)`、`castShadows`、`shadowSettings.enabled`、`maxLights` 与 `truncatedLights`。
4. glb 加载抛 `GltfLoadException` → 确认依赖了 `kmp-scene-3d-gltf`、检查路径/字节；H5 含 JPEG 需预解码。
5. `gpuMs` 是 `NaN` → 不是错：无 TIMESTAMP_QUERY 或 H5/GLES 路径诚实返回 `NaN`。

## 15. 样例与验收入口

- `PbrSceneSample.buildDemoScene()` 返回最小受光立方体 `Pair<Scene, PerspectiveCamera>`；`suspend PbrSceneSample.run(): Result<Unit>` 是离屏渲染冒烟（有像素断言）。
- 四端真实视觉与全功能验收在 [KuiklyScene3d](https://github.com/SoFarNoBug/KuiklyScene3d) 的 `home / models / lights / ibl / perf` 页面完成；门禁记录见 [docs/device-check-list.md](device-check-list.md)。
- 术语与边界见 [CONTEXT.md](../CONTEXT.md)；设计与取舍见 [docs/adr/0007-complete-rendering-engine-0.5.md](adr/0007-complete-rendering-engine-0.5.md)。
