# kmp-scene-3d

跨端 **完整渲染引擎核**（Kotlin）：保留模式场景图 + 强分离 Renderer；首发 GPU 经 `kmp-wgpu`（**implementation**，不进公开面）。对标 [Filament](https://github.com/google/filament) / [flutter_scene](https://pub.dev/packages/flutter_scene) 的**渲染与资产路径**；本核 **不含** 物理 / 音频 / 编辑器。与具体 UI 框架 **无关**。

**版本：** `0.1`–`0.3` 历史；**`0.4`** Content-Complete（[ADR 0006](docs/adr/0006-content-complete-0.4.md)，主实现已落地、真机/渠道待发）；**目标 tip `0.5`** 完整渲染引擎（[ADR 0007](docs/adr/0007-complete-rendering-engine-0.5.md)）。版本板：[docs/roadmap.md](docs/roadmap.md)。ADR 0001 非目标（物理/音频/编辑器）仍有效；「薄到只够看」叙事由 0007 抬升。0006 的默认烘焙扁平与双 glTF artifact 由 0007 修正。

## Language

**kmp-scene-3d**：
独立引擎库产品名与 Maven artifact（`io.github.sofarnobug:kmp-scene-3d`）；职责是 Scene 图、相机、网格、PBR、灯/影/IBL、动画调度与渲染提交。
_Avoid_：kmp-wgpu；flutter_scene 移植；把 GPU 绑定写进本仓；把某一 UI 产品仓当本核依赖；自称含物理/音频/编辑器的游戏引擎

**Scene**：
节点与可渲染对象的根容器（保留模式）。
_Avoid_：World（若未引入 ECS）；把 Device/Surface 叫 Scene

**Node**：
场景树节点：局部 TRS / `localTransform` 与子节点关系；**0.5** 起 glTF 默认保留层次（可运行时改子节点）。
_Avoid_：Entity（本核非 ECS 一等）；GameObject；默认把整模烘成无层次的一坨顶点

**Mesh**：
可提交的几何：顶点/索引。**0.4** 起含 position / normal / uv / tangent；**0.5** 蒙皮另含 joint/weight（或等价布局）。
_Avoid_：glTF Document；ModelPass；把 GPU buffer 当 Mesh 本体

**Material** / **PhysicallyBasedMaterial**：
glTF 核心 lit：baseColor、metallic-roughness（因子+**贴图**）、法线、**occlusion**、**emissive**、**alphaMode**；GPU Pipeline 由 Renderer/缓存持有。
_Avoid_：只暴露 WGSL 字符串；用「只有因子没有 MR 贴图」冒充完整 PBR；Clearcoat/transmission 等扩展冒充 0.5 已交付

**AlphaMode**：
OPAQUE / MASK / BLEND；BLEND 按相机距离稳定排序。
_Avoid_：靠改材质名跳过当透明正解；把 OIT 当 0.5 唯一路径

**Light**：
挂在 `Scene` 上的光源：**Directional** + **Point** + **Spot**；可配置列表（默认 16～32）经简单分簇/分 tile 累加。
_Avoid_：默认上限 8 且静默丢灯；无聚光却声称完整布光

**Shadow**：
方向光级联（CSM）+ 点光/聚光阴影；可关可调。
_Avoid_：仅接触阴影冒充阴影系统；无 shadow map 却写已交付

**Environment** / **IBL**：
预过滤环境光照（specular + irradiance）；可调强度/旋转；默认 studio；可由 HDR/EXR（或等价）生成。
_Avoid_：纯色 ambient 冒充 IBL；把完整 IBL 说成「后置未做」却升 0.5 tip

**Camera** / **PerspectiveCamera** / **OrthographicCamera**：
视图与投影；透视支持物理曝光；核内 Orbit/Turntable 控制器可程序驱动。
_Avoid_：把 UI 屏幕坐标当世界相机；只有 lookAt 透视却声称完整相机

**Animation** / **AnimationPlayer**：
节点 TRS 关键帧、蒙皮、Morph 的描述与播放。
_Avoid_：只导入 bind pose 却声称动画完成；把整模顶点缓存旁路当蒙皮主路径

**Engine**：
引擎级资源与渲染服务的门面（不拥有操作系统窗口）；**拥有帧循环**（`start`/`stop`），经可替换的 **FramePump** 要帧。**粒度：一 Surface 一 Engine**。
_Avoid_：App；Kuikly Pager；与 `kmp-wgpu` `Device` 混名；进程单例 Engine 当默认

**FramePump**：
引擎要帧的 vsync/时钟源；默认固定步长；宿主可覆盖成真 vsync。
_Avoid_：宿主覆盖后自己调 `renderToSurface` 当官方路径

**FramePerfSample**：
约 1s 一窗成绩单：`fps`、`frameMs`（CPU 提交墙钟）、**`gpuMs`（0.5）**、`drawCalls`、三角形近似等。
_Avoid_：把 `frameMs` 当成 GPU 完成时间；无人听仍默认强记账

**DRS**：
动态分辨率：掉帧时可降内部渲染分辨率再呈到 Surface。
_Avoid_：只调灯/减模却无分辨率杠杆却声称可降配完成

**Pick** / **raycast**：
视口坐标 → 射线命中（节点等）；不依赖物理引擎。
_Avoid_：把拾取推给业务自算当官方路径

**PostProcess**：
HDR 中间缓冲上的 tone map / AA / bloom / 基础调色（可关）。
_Avoid_：LDR 直出冒充完整成片；无开关的死绑特效

**Renderer**：
把 Scene + Camera 编成对 **EngineSurface** 的 GPU 提交（含影、透明排序、后处理调度）；经 wgpu 细 API。
_Avoid_：ModelPass / FullscreenPass 主路径糖；公开签名吃 wgpu Device/TextureView

**离屏渲染（公开）**：
`suspend renderOffscreen` → `EngineImage`（有像素）。
_Avoid_：空 `rgbaBytes` 当成功；公开 wgpu 类型

**UI 层 / 宿主**：
引擎之上的窗口与 FramePump；本核零 UI 框架依赖。
_Avoid_：把 Kuikly 写进引擎核

**EngineSurface** / **EngineSurfaces**：
引擎对 UI 层的可画目标与建面工厂。
_Avoid_：`GpuSurface`；业务 import wgpu

**图形后端**：
使用 `kmp-wgpu` 0.9（`implementation`）；引擎内部经私有兼容壳（`GpuCompatTypes.kt`/`GpuCompatRuntime.kt`）调用其标准接口；可大版本替换。
_Avoid_：`api` 透出 `kmp-wgpu*`

**ColorSpace**：
默认可配置 PBR/sRGB 约定。
_Avoid_：与非 sRGB surface  silently 混用假设

**World up**：
右手 Y-up。
_Avoid_：Y-down 当世界默认

**GltfLoader**：
加载扩展点（`loadInto` + `GltfLoadOptions`）；真实现在 **`kmp-scene-3d-gltf`**。
_Avoid_：主核硬依赖 Draco；静默空场景

**GltfLoadOptions**：
**0.5** 默认保留场景图；`bakeWorldTransforms` 为 opt-in；`skipOutlineMaterials` 为业务开关。
_Avoid_：默认烘焙扁平；假装烘焙模式下可改子节点 TRS

**kmp-scene-3d-gltf**：
唯一对外 glTF Maven artifact：解析（含 Draco）+ IR + `GltfLoader` 桥 → `Scene`；吃 KTX2/`KHR_texture_basisu`（0.5）。
_Avoid_：再单独发 `kmp-gltf` 坐标（过渡 deprecated 除外）；焊进主核；holm-gltf

**Gltf IR**：
包内中间资产表示；转为 `Scene` 后可丢弃。
_Avoid_：当每帧渲染输入；当 Holm Content

**GpuResourceCache**：
跨帧 GPU 对象复用与 dirty 上传。
_Avoid_：每帧全量 create/destroy 当产品行为

**kmp-wgpu**：
首发图形后端；仅 implementation。
_Avoid_：本仓再引 C++；第二套 native 场景图
