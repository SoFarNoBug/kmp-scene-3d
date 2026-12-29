# kmp-scene-3d

跨端 **薄 3D 引擎核**（Kotlin）：保留模式场景图 + 强分离 Renderer；首发 GPU 经 `kmp-wgpu`（**implementation**，不进公开面）。对标至少 [flutter_scene](https://pub.dev/packages/flutter_scene) 的能力提供路径；本核 **不含** 物理 / 音频 / 编辑器 / glTF 实现。与具体 UI 框架 **无关**。

**版本：** `0.1.x` = 宿主注入 `GpuSurface` + UI 外泵；**仅本地 tip/历史，不 Central**。**`0.2`** = 公开面零 wgpu；见 [ADR 0004](docs/adr/0004-engine-public-api-hides-wgpu-0.2.md)。**`0.3`** = FramePerf 推送契约；见 [ADR 0005](docs/adr/0005-frame-perf-push-contract-0.3.md)。ADR 0001–0002 仍有效；0003 的 Present/帧泵由 0004 取代。

## Language

**kmp-scene-3d**：
独立引擎库产品名与拟 Maven artifact（`io.github.sofarnobug:kmp-scene-3d`）；职责是 Scene 图、相机、网格、材质与渲染调度。
_Avoid_：kmp-wgpu；flutter_scene 移植；把 GPU 绑定写进本仓；把某一 UI 产品仓当本核依赖

**Scene**：
节点与可渲染对象的根容器（保留模式）。
_Avoid_：World（若未引入 ECS）；把 Device/Surface 叫 Scene

**Node**：
场景树节点：局部 TRS / `localTransform` 与子节点关系。
_Avoid_：Entity（本核非 ECS 一等）；GameObject

**Mesh**：
可提交的几何：顶点/索引（内置几何或程序化数据）；不负责 GPU 句柄生命周期以外的资产 cook。
_Avoid_：glTF Document；ModelPass

**Material** / **PhysicallyBasedMaterial**：
着色参数与绑定意图（首波 PBR 子集：baseColor / metallic-roughness 等）；具体 GPU Pipeline 由 Renderer 持有。
_Avoid_：把 WGSL 字符串当唯一公开材质 API；FullscreenPass 片元糖

**Light**：
场景中的光源描述（首波：方向光 + ambient；类型可扩展）。
_Avoid_：把灯写死在 Renderer 单例里无法挂到 Scene

**Environment**：
图像基光照 / 环境占位（首波可极简：纯色或小贴图采样槽；完整预过滤 IBL 后置）。
_Avoid_：本波交付完整 studio IBL 烘焙管线

**Camera** / **PerspectiveCamera**：
视图与投影；首波以透视相机为主。
_Avoid_：把 UI 屏幕坐标当世界相机

**Engine**：
引擎级资源与渲染服务的门面（不拥有操作系统窗口）；**拥有帧循环**（`start`/`stop`），经可替换的 **FramePump** 要帧。**粒度：一 Surface（一窗口面）一 Engine**，由对应 UI 层创建/销毁。
_Avoid_：App；Kuikly Pager；与 `kmp-wgpu` `Device` 混名；把主循环焊死无法覆盖；进程单例 Engine 当本波默认

**FramePump**：
引擎要帧的 **vsync/时钟源**；接口形如 `schedule(onFrame: (dt) -> Unit)`（示意）。**默认**：common 固定步长定时器（约 16ms）；宿主可覆盖成真 vsync。**仍由引擎**在回调里调 Renderer。
_Avoid_：宿主覆盖后自己调 `renderToSurface` 当官方路径；引擎内再实现一套 Choreographer 等与 UI 层重复；无默认泵；`start()` 强制无泵即失败（已选有默认）

**FramePerfSample**：
引擎对一窗采样（约 1s）的性能成绩单：`fps`（成功提交帧率）、`frameMs`（提交段 CPU 墙钟均值）、`drawCalls`、三角形近似（后两者为窗内最后一次成功提交快照）。
_Avoid_：把 `frameMs` 当成 GPU 完成时间或简单的 `1000/fps`；把系统整窗 FrameMetrics 误当成引擎提交成本

**perfListener**：
引擎上可选的 FramePerf 接收方；**仅当非空时**引擎才统计并约 1s 推送一次 `FramePerfSample`。
_Avoid_：UI 层绕过引擎自算官方 FPS；无人听仍默认记账；本波提供拉取历史当官方路径

**Renderer**：
把 Scene + Camera 编成对 **EngineSurface** 的 GPU 提交；首发经 wgpu 细 API（不包 ModelPass）。由 Engine/帧泵驱动调用。
_Avoid_：Scene.tick 内藏 Present；ModelPass；FullscreenPass 主路径；公开签名吃 `GpuSurface` / `Device` / `TextureView`

**离屏渲染（公开）**：
经引擎自有 API（如 `renderOffscreen` → 引擎图像类型）；**不**在公开签名暴露 wgpu `Device`/`TextureView`。
_Avoid_：稳定公开 `Renderer.render(Device, TextureView, …)`；把离屏当「可以漏 wgpu」的口子

**UI 层 / 宿主**：
引擎之上的窗口与（可选）自定义 FramePump；本核 **不含** 任一 UI 框架依赖。UI 层 **不** 直接依赖 wgpu；交付 OS 面/句柄，并可覆盖内泵。
_Avoid_：把 Kuikly / Compose 写进引擎核；Engine 即 App；UI 层 `api` 透出 `GpuSurface`

**EngineSurface**：
引擎对 UI 层的可画目标（公开类型）；由 `EngineSurfaces.create(平台 View/句柄, w, h)`（expect/actual）创建。
_Avoid_：`GpuSurface`；UI 层自己调 `*Surfaces.create`；业务 import wgpu

**EngineSurfaces**：
引擎侧建面工厂（expect/actual）；把各端 OS 面收成 `EngineSurface`。actual 内才碰图形后端。
_Avoid_：把工厂放在 KuiklyScene3d / 各 UI 仓；公开返回 `GpuSurface`

**GpuSurface（实现细节 · 0.1 遗留）**：
0.1 宿主注入类型；**0.2** 起收进后端私有（ADR 0004），不再作公开契约。
_Avoid_：新公开 API 继续扩 `GpuSurface`

**图形后端**：
引擎 GPU 实现可替换；**首发** `kmp-wgpu`（本波 **单 artifact** 内 `implementation`，不拆 `-wgpu` 包）；后期可换靠引擎大版本替换实现。公开契约挂引擎类型，不挂某一后端。
_Avoid_：本波为空的第二后端先拆双包；`api` 透出 `kmp-wgpu*`

**ColorSpace**：
可配置的色域策略；**默认** PBR 常见约定（色贴 sRGB 采样、光照线性、present 优先 sRGB swap），可强制非 sRGB。
_Avoid_：与 ModelPass「非 sRGB surface」 silently 混用同一假设

**World up**：
世界坐标为 **右手 Y-up**（对齐 glTF / Filament / three 主流行）。
_Avoid_：Y-down 当世界默认；核内多 up 轴配置（另 ADR）

**GltfLoader（缝）**：
未来由 `kmp-gltf`（或实现方）填充的加载扩展点；本波可有接口/空模块，**无** glTF 实现。
_Avoid_：本仓解析 glb；把 Draco 塞进引擎核

**kmp-wgpu**：
首发图形后端（Kotlin 脸 + Rust/`wgpu`）；仅 `implementation` / 后端模块，不进引擎公开面。
_Avoid_：本仓再引 C++；引擎核下沉成第二套 native 场景图；后端不可换
