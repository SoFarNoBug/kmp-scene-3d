# kmp-scene-3d · 工作项清单（对齐“真 3D 引擎”与 flutter_scene）

- Status: Active（只读盘点，非执行计划；不含改动文件树）
- Date: 2026-12-31
- 依据：本仓代码逐项核查（`kmp-scene-3d` / `kmp-gltf` / `kmp-scene-3d-gltf` / `kmp-ktx2-native`）+ [flutter_scene 0.25.1 pub.dev 公开能力清单](https://pub.dev/packages/flutter_scene)
- 口径：本仓身份按 [ADR 0001](adr/0001-independent-thin-engine-core.md) / [ADR 0007](adr/0007-complete-rendering-engine-0.5.md) 为“渲染与资产路径”，物理/音频/编辑器为非目标；P0–P6 不改身份，P7 需先改 ADR。

## 0. 结论摘要

当前是“能跑 PBR 的渲染核”，不是完整 3D 引擎。缺口分三类：

1. **声明已落地但代码未接通**（P0）：Morph、正交相机、实例化、视锥剔除、KTX2/Basis、IBL 预过滤与 rotation、聚光锥角、色域、多 caster 阴影、离屏后处理、三角面拾取、蒙皮上限、GLES 路径。
2. **渲染与资产管线硬缺口**（P1–P4）：AA/后处理、扩展 PBR 材质、分簇光源、GI、动画混合、glTF 扩展、HDR/EXR、mipmap、构建期管线、自定义材质/场景文档。
3. **工程验证**（P6）：零测试、零 CI、四端门禁全待勾、版本仍 0.4.0。

## P0 · 把“声明已落地”变成真实现（不改身份，先清账）

| # | 工作项 | 现状证据 | 验收 |
|---|---|---|---|
| P0-1 | Morph targets 真实现 | `GltfPrimitive` 无 targets、`Mesh` 无 morph 数据、`Node.morphWeights` 无消费者（仅 `Animation.kt:122` 写、`Node.kt:19` 存） | 解析 `targets`/`mesh.weights`，Mesh 携带 morph 数据，Renderer 按权重混合顶点 |
| P0-2 | 正交相机接入渲染 | `OrthographicCamera` 仅在 `Camera.kt:37` 定义；`Engine.setContent`、`Renderer.renderToSurface`、`Picker` 只接受 `PerspectiveCamera` | 统一相机接口，Engine/Renderer/Picker 可接受正交相机并出图 |
| P0-3 | 实例化绘制接入 | `MeshInstanceBatch` 仅 `CullLodInstance.kt:71` 数据类，Renderer 每节点独立 `drawIndexed` + UBO | 每批一次 instanced draw，`drawCalls` 验证下降 |
| P0-4 | 真视锥剔除 | `FrustumCuller.isVisible` 仅判 `dist < camera.far`（注释自认“精细平面裁剪可后补”） | 六平面 AABB 裁剪，可关，统计剔除数 |
| P0-5 | KTX2/Basis 接入 glTF | `Ktx2BasisDecoder` 全仓零调用；parser 不认 `KHR_texture_basisu`/`image/ktx2`；解码器只取 level0、丢 mip | 带 `KHR_texture_basisu` 的 glb 能出图，mip 链不丢 |
| P0-6 | IBL 预过滤与 rotation | 默认 cube 16px 单级（`ENV_CUBE_SIZE=16`），shader 按 `roughness*4` 采样但无预过滤 mip；`Environment.rotationRadians` 全仓无消费点；irradiance 仅 3 float（L0） | cube 生成 mip 链并预过滤，rotation 进 shader，irradiance 支持更高阶 |
| P0-7 | 聚光锥角生效 | `SpotLight.inner/outerConeRadians` 未进 uniform，shader 写死 `cos_outer=0.40 / cos_inner=0.70`（`PbrShaders.kt:377`） | 锥角进 uniform，改字段可见变化 |
| P0-8 | 色域/色彩管线 | `ColorSpace` 无任何渲染/着色器读取点；baseColor 贴图按 `RGBA8_UNORM` 采样、shader 无 sRGB→linear 解码 | baseColor/emissive 按 sRGB 解码，光照线性，输出按 surface 色域 |
| P0-9 | 阴影多 caster | `resolveShadowCaster/resolveSpotShadowCaster/resolvePointShadowCaster` 每类只取第一个；点/聚光各 1 张 | 支持多方向/点/聚光 caster 或明确文档上限 |
| P0-10 | 离屏渲染走 HDR/后处理 | `renderInternal` 直画 RGBA8，无 tonemap；每次调用新建 Device | `renderOffscreen` 与 Present 同一渲染路径，Device 可复用 |
| P0-11 | 拾取升级 | `Picker` 仅对“单位盒 ±0.5”做 OBB 近似，非三角面，不感知蒙皮/形变 | 三角面级 raycast，可选项返回命中点/法线/节点 |
| P0-12 | 蒙皮上限治理 | `Skin.MAX_JOINTS=64`，超出静默置 identity；仅 4 权重/顶点 | 超限显式抛错或分块支持；`>4` 权重另议（ADR 0007 非本 tip） |
| P0-13 | GLES 路径收口 | 工作区未提交 `glSafeMode` 关闭 HDR/实时阴影/IBL cube 采样并改用 `FRAGMENT_WGSL_GL_SAFE`；全屏三角形黑楔刚修 | GL 后端全特性可用或明确降级清单；改动提交、过编译门、真机验证 |
| P0-14 | 修正 README 与代码不符项 | README 写“KHR_texture_basisu 已支持 / 正交 ✓ / 实例化 ✓ / Morph 采样播放 ✓”，代码未接通 | 文档与代码逐项一致，未实现项标 ◐/✗ |

## P1 · 后处理与抗锯齿（flutter_scene 渲染基线）

| # | 工作项 | 现状证据 | 验收 |
|---|---|---|---|
| P1-1 | FXAA | `PostProcessSettings.fxaa` 默认 true，零实现 | 开关可验证，边缘锯齿下降 |
| P1-2 | Bloom + lens flare | `bloom*` 字段默认 true，零实现 | 阈值/强度生效，可关 |
| P1-3 | SMAA / TAA 选型实现 | 无任何 AA、无 MSAA | 至少一种空间 AA + 可选 MSAA；TAA 需历史缓冲 |
| P1-4 | 扩展后处理 | 只有 tonemap + 曝光/对比/饱和（`PostProcessShaders.kt`） | fog、god rays、DoF、SSR、色差、径向畸变、`.cube` LUT 调色、自动曝光 |
| P1-5 | 物理曝光与后处理统一 | `exposureEv` 已进 frame/post UBO，无自动曝光 | 曝光/EV/自动适应统一口径并有验证 |

## P2 · 材质、光照、全局光照

| # | 工作项 | 现状证据 | 验收 |
|---|---|---|---|
| P2-1 | 扩展 PBR 材质 | 仅 metallic-roughness；`GltfMaterial` 无扩展字段 | clearcoat / sheen / anisotropy / transmission |
| P2-2 | 分簇光源 | 32 灯前向全遍历（`PbrShaders.kt:346`），无 clustering | per-view froxel/cluster，多灯压测帧耗稳定 |
| P2-3 | 面光源 | 无 `RectAreaLight` | 面积光进入着色 |
| P2-4 | light channels | 无 | 光源可按通道影响对象 |
| P2-5 | 软阴影与接触阴影 | PCF 单 caster | PCSS、屏幕空间接触阴影、静态阴影 tile 缓存、alpha-masked caster |
| P2-6 | 全局光照 | 无 | probe 场 GI / 屏幕空间间接光 / GT AO（至少可关的 SSAO 先落） |
| P2-7 | 天空与反射探针 | 仅程序化 cube | sky 材质、IBL 实时重烘焙、环境交叉淡化、视差校正反射探针 |
| P2-8 | Decal | 无 | 投影 box decal |
| P2-9 | 粒子系统 | 无 | 可配置 emitter/behavior |
| P2-10 | Gaussian splatting | 无 | `.ply`/`.splat` 加载渲染 |

## P3 · 动画

| # | 工作项 | 现状证据 | 验收 |
|---|---|---|---|
| P3-1 | 动画混合系统 | `AnimationClip.weight` 未使用；无 crossfade/过渡 | 多 clip 混合、权重、过渡、声明式播放控制 |
| P3-2 | 旋转 slerp | `Animation.kt` 四元数→欧拉近似（注释自认简化） | 四元数直接 slerp 并写局部矩阵 |
| P3-3 | 插值模式 | `GltfAnimChannel.interpolation` 解析后被忽略 | STEP / LINEAR / CUBICSPLINE 均生效 |
| P3-4 | 动画接入 GltfLoader | `loadInto` 丢弃 animations，须另 parse 后调 `loadAnimations(doc)` | 一次加载即可拿到 Scene + Animation 并自动绑定 |
| P3-5 | 节点查找优化 | 每帧按名字递归 `findNode` | 预建索引/直接引用 |
| P3-6 | 动画事件/root motion（可选） | 无 | 若产品需要再立项 |

## P4 · 资产与工具管线（flutter_scene 强项，当前近乎空白）

| # | 工作项 | 现状证据 | 验收 |
|---|---|---|---|
| P4-1 | 多 buffer `.gltf` / 外部 uri / sparse accessors | 仅嵌入 GLB；image uri 直接抛错（`GltfGlbParser.kt:69`） | `.gltf` + 外部 bin/贴图可加载，sparse 支持 |
| P4-2 | glTF 扩展补全 | 仅 `KHR_draco_mesh_compression` | `KHR_materials_variants`、`unlit`、`emissive_strength`、`texture_transform`、`lights_punctual` 等 |
| P4-3 | HDR/EXR 环境解析 | 无解析器（`Environment` 只收原始 cube 面字节） | `.hdr`/`.exr` 生成预过滤环境 |
| P4-4 | mipmap 与各向异性 | 贴图无 mip 生成、`SamplerDescriptor(LINEAR, LINEAR)` 无 mipmapFilter | 全链路 mip 生成 + 各向异性采样 |
| P4-5 | 构建期资产转换 | 无 | `.glb`→预编译二进制，加载成本下降 |
| P4-6 | 场景文档格式 | 无 | `.fscene` 等价物：场景/预制体/声明式组件 |
| P4-7 | 自定义材质管线 | 着色器为硬编码 WGSL 字符串，无公开扩展点 | 可编程材质（fragment/vertex/sky）+ per-instance 属性 + 引擎输入 |
| P4-8 | 自定义后处理 pass | 无 | depth/shadow 感知的 post-pass API |
| P4-9 | 热重载 | 无 | 模型/材质/贴图/环境/场景文档热重载 |
| P4-10 | `.cube` LUT、`.ply`/`.splat` | 无 | 格式解析与消费 |
| P4-11 | H5 JPEG 解码 | JS 默认仅 PNG，JPEG 抛错需宿主注入（`GltfImageDecoder.js.kt`） | 默认解码器覆盖 JPEG 或明确契约 |

## P5 · 交互、查看器与可观测

| # | 工作项 | 现状证据 | 验收 |
|---|---|---|---|
| P5-1 | 相机控制器补全 | 只有 Orbit/Turntable | fly / follow / 相机 boom |
| P5-2 | 3D 表面嵌入 widget、无障碍 | 属 UI 层（KuiklyScene3d） | 与 UI 层联调，语义树可读 |
| P5-3 | 平台纹理输入 | 无 | 视频/相机预览作为材质输入 |
| P5-4 | 多视图/分屏/渲染目标控制 | 无 | 同帧多视口/多 RenderView |
| P5-5 | 同步帧捕获 | 只有 `renderOffscreen` suspend | 同步抓帧为图片 |
| P5-6 | 几何 readback / GPU 内存报告 | 无 | 读回顶点、显式释放、内存统计 |
| P5-7 | profile 统计 | 只有 `FramePerfSample` | render graph/culling/encoding/instance packing/binding 统计 |

## P6 · 工程质量与发布

| # | 工作项 | 现状证据 | 验收 |
|---|---|---|---|
| P6-1 | 单元测试体系 | 无 `commonTest`、无测试文件 | Math/动画/glTF/拾取/UBO 打包等可回归 |
| P6-2 | 确定性冒烟渲染 + 视觉回归 | 无 | 固定场景出图对比基线 |
| P6-3 | CI | 无 `.github` | 四端编译 + 测试 + 视觉回归自动跑 |
| P6-4 | 四端真机门禁 | [device-check-list.md](device-check-list.md) 0.5 全“待勾” | 全项勾绿，Demo 对照页截图留档 |
| P6-5 | H5 `gpuMs` | 无 `TIMESTAMP_QUERY`，诚实 NaN | H5 wasm Query 导出或明确长期 BLOCKED |
| P6-6 | Basis 非 Android 端 | iOS/Ohos/H5 抛错 | 三端转码器落地或明确不支持清单 |
| P6-7 | 版本与发版 | `MAVEN_VERSION=0.4.0`，0.5 未升 tip | 0.5 升 tip、CHANGELOG、渠道发版 |

## P7 · 全量对齐 flutter_scene（需先推翻 ADR 0001/0007 的“非目标”）

| # | 工作项 | 现状 |
|---|---|---|
| P7-1 | 物理（Rapier / box3d 契约） | 无，ADR 明确非目标 |
| P7-2 | 音频（SoLoud / FMOD） | 无，同上 |
| P7-3 | 多人联机（dashwire 等价） | 无 |
| P7-4 | 输入系统（键鼠/手柄/重绑定） | 无 |
| P7-5 | gameplay kit（角色控制器/昼夜循环/水面等） | 无 |
| P7-6 | 桌面场景编辑器 + MCP server | 无 |
| P7-7 | agent skills、43 个示例 app | 本仓无 Demo，示例在 KuiklyScene3d |

## 建议节奏

1. **P0 收口**：把已声明项做成真实现 + GL 路径验证（先清账，不改身份）。
2. **P1 + P6 并行**：后处理/AA 落地，同时补测试/CI/真机门禁。
3. **P3 + P4**：动画混合与资产/工具管线。
4. **P2**：渲染高阶（分簇、GI、材质扩展、探针）。
5. **P7**：仅在 ADR 改身份后启动。

## 与 flutter_scene 0.25.1 对照口径（来源：pub.dev 包页）

- 渲染：PBR（clearcoat/sheen/anisotropy/transmission）、IBL（预过滤 radiance + SH diffuse）、方向/点/聚光/rect area 灯 + froxel clustering + light channels、CSM+PCSS+接触阴影+静态 tile 缓存、probe 场 GI、后处理（bloom/lens flare/fog/god rays/SSR/DoF/LUT 调色/色差/畸变）、FXAA/SMAA/TAA、decal、Gaussian splatting、实例化、LOD、粒子、sky 材质与反射探针。
- 资产：glTF `.glb`+多缓冲 `.gltf`、sparse、`KHR_materials_variants`、`KHR_texture_basisu`、KTX2 全 mip 链、HDR/EXR、`.fscene`/`.fsceneb`、`.fmat`、`.cube`、`.ply`/`.splat`、构建期转换与热重载。
- 游戏/工具：物理、音频、多人、输入、gameplay kit、桌面编辑器 + MCP、43 个示例、6 平台 + WebGL2 后端、视觉回归 CI。
