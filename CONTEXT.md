# kmp-scene-3d

跨端 **薄 3D 引擎核**（Kotlin）：保留模式场景图 + 强分离 Renderer；GPU 只经 `kmp-wgpu` / `kmp-wgpu-surface`。对标至少 [flutter_scene](https://pub.dev/packages/flutter_scene) 的能力提供路径；本核 **不含** 物理 / 音频 / 编辑器 / glTF 实现。与 Holm / Kuikly **无关**。

**目标首发：** `0.1.0`（与 `kmp-wgpu` **0.7** Engine substrate 同波）。详见 [ADR 0001](docs/adr/0001-independent-thin-engine-core.md) · [0002](docs/adr/0002-scene-graph-renderer-split.md) · [0003](docs/adr/0003-mvp-pbr-subset-and-host-surface.md)。

## Language

**kmp-scene-3d**：
独立引擎库产品名与拟 Maven artifact（`io.github.sofarnobug:kmp-scene-3d`）；职责是 Scene 图、相机、网格、材质与渲染调度。
_Avoid_：kmp-wgpu；Holm；flutter_scene 移植；把 GPU 绑定写进本仓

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
引擎级资源与渲染服务的门面（不拥有操作系统窗口）。
_Avoid_：App；Kuikly Pager；与 `kmp-wgpu` `Device` 混名

**Renderer**：
把 Scene + Camera 编成对本帧 `GpuSurface` 的 GPU 提交；只走 `kmp-wgpu` **细 API**（不包 ModelPass）。
_Avoid_：Scene.tick 内藏 Present；ModelPass；FullscreenPass 主路径

**GpuSurface（注入）**：
由**宿主**用 `kmp-wgpu-surface` 工厂创建并注入的 Present 表面；本核不创建窗口。
_Avoid_：Engine 内隐式 createSurface 当唯一面；Kuikly 岛句柄

**ColorSpace**：
可配置的色域策略；**默认** PBR 常见约定（色贴 sRGB 采样、光照线性、present 优先 sRGB swap），可强制非 sRGB。
_Avoid_：与 ModelPass「非 sRGB surface」 silently 混用同一假设

**World up**：
世界坐标为 **右手 Y-up**（对齐 glTF / Filament / three 主流行）。
_Avoid_：Y-down 当世界默认；核内多 up 轴配置（另 ADR）

**GltfLoader（缝）**：
未来由 `kmp-gltf`（或实现方）填充的加载扩展点；本波可有接口/空模块，**无** glTF 实现。
_Avoid_：holm-gltf；本仓解析 glb；把 Draco 塞进引擎核

**kmp-wgpu**：
本核依赖的 GPU 原语层（Kotlin 脸 + Rust/`wgpu`）；引擎热路径的 Rust 只留在该层。
_Avoid_：本仓再引 C++/第二套图形 API；引擎核下沉成第二套 native 场景图
