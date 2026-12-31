# Changelog

## Unreleased / 0.5.x — 2026-12-31 · 迁到 kmp-wgpu 0.9 公开面

- [BREAKING] 依赖 `kmp-wgpu` / `kmp-wgpu-surface` **0.9.0**（仅 `implementation`）；内部改经 `GpuCompatTypes.kt` + `GpuCompatRuntime.kt`（引擎私有兼容壳）调用 0.9 标准接口，公开面仍不露 wgpu 类型
- [BREAKING] `EngineSurfaces.create(...)` 四端改为 **suspend**（0.9 设备创建统一 `suspend`）；Android `Surface` / iOS `CAMetalLayer*` / 鸿蒙 `OHNativeWindow*` / H5 `HTMLCanvasElement`；失败时看 `EngineSurfaces.lastCreateError()`
- [CHANGE] `PbrSceneSample` 改为 `suspend fun run(): Result<Unit>`（移除 `runSync`/`runAsync` 回调面）
- [CHANGE] `GPUPass` / 渲染目标走 0.9 对象；`Renderer.renderInternal` 的 GPU 计时因 0.9 IDL 无 `CommandEncoder.writeTimestamp` 诚实退化为 `gpuMs = NaN`（仍可运行，无伪造计时）
- [NOTE] `ohosInclude/settings.gradle.kts` 增加 `includeBuild("../../kmp-wgpu/ohosInclude")` 本地复合，避免依赖 mavenLocal 0.9

## Unreleased / 0.5.0 — 2026-12-30

完整渲染引擎（ADR 0007）；**GPU 余项主实现已落，未升 tip**（真机/端态见门禁表；H5 Query/Basis 可标 BLOCKED）。

### 已落地

- [BREAKING] `GltfLoadOptions.bakeWorldTransforms` 默认 **false**（保留场景图；扁平为 opt-in）
- [ADD] 完整 lit 通道：MR/AO/emissive 贴图 + `AlphaMode`；BLEND 按距离排序
- [ADD] `SpotLight`；`Scene.maxLights` 默认 **32**；`truncatedLights` 可查
- [ADD] `OrthographicCamera`；`PerspectiveCamera.exposureEv`；核内 `OrbitController` / `TurntableController`
- [ADD] `ShadowSettings` / `PostProcessSettings` / `Environment.studio()` 公开配置
- [ADD] **方向光 CSM（≥2）**：depth-only 级联 + group(0) 比较采样 / PCF；`DirectionalLight.castShadows`
- [ADD] **点光 cube 影 / 聚光 2D 影**：各最多 1；`pointEnabled` / `spotEnabled` + `castShadows` 门控；方向光 CSM 不动
- [ADD] **HDR Present**：`postProcess.enabled` / `renderScale<1` 时绘到 `RGBA16_FLOAT` 中间 RT → ACES/PBR Neutral tone map blit；DRS 按 `renderScale` 缩中间缓冲
- [ADD] **IBL**：studio / 自定义 `specularCubeFacesRgba` cube 上传 + FS 反射采样；漫反射保留 `irradianceRgb`
- [ADD] `Animation` / `AnimationPlayer`（TRS + Morph 采样）；`Skin.updateJointMatrices` + **GPU 蒙皮**（双 pipeline、group(1) joint UBO、阴影 VS 同步）
- [ADD] **蒙皮 IR**：`GltfSkin` / `GltfAnimation`；`JOINTS_0`/`WEIGHTS_0`；`Mesh.skinned`（20-float）；`IrGltfLoader` 挂 `Node.skin` + `loadAnimations`
- [ADD] `Picker` / `Engine.pick`；`DynamicResolutionSettings`；视锥粗筛 / `MeshLod` / `MeshInstanceBatch`
- [ADD] `FramePerfSample.gpuMs`：Present QuerySet + resolve/map；缺 `TIMESTAMP_QUERY` / 失败 → **NaN**（H5 无导出时同）
- [ADD] `Ktx2BasisDecoder`：无超压缩 RGBA8；**Android** Basis UASTC/ETC1S → `kmp-ktx2-native` JNI；iOS/H5/Ohos 超压缩仍诚实抛错
- [CHANGE] `kmp-gltf` 默认 **不推中央仓**（`-PpublishDeprecatedKmpGltf=true` 可过渡）；对外主坐标 `kmp-scene-3d-gltf`

### 仍 BLOCKED / 未齐（不升 tip）

- [ ] FXAA / bloom 全开（tone map + grading 已接）
- [ ] H5 wasm Query → `gpuMs` 有限正数（Android/iOS/Ohos Present 路径已接）
- [ ] Basis transcoder 非 Android 端（iOS/Ohos/H5）
- [ ] 真机门禁全绿后再另单升 tip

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
