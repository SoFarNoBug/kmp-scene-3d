# 0.4：Content-Complete（真模 · 贴图/法线 · 缓存 · 离屏）

审讯（2026-12-29）定：**0.4** 一次把「壳像引擎、世界进不去」补到可业务验收——真 glb 进场景、PBR 贴图+法线、跨帧 GPU 缓存、suspend 离屏有像素；Kuikly 同波。对标移动前向 PBR 子集，**不是** Filament 全量（无阴影 / 预过滤 IBL / 分簇光 / 动画蒙皮）。

## Status

Accepted · 2026-12-29  
版本目标：**0.4**（与 `kuikly-scene-3d` 0.4 同波）。  
修正 [ADR 0001](0001-independent-thin-engine-core.md) 中「`kmp-gltf` 另仓」落点：改为 **本仓可独立发布模块**（仍不进主核 artifact）。  
**部分被 [ADR 0007](0007-complete-rendering-engine-0.5.md) 修正（0.5）**：默认烘焙扁平 → 默认保留场景图；`kmp-gltf` + `kmp-scene-3d-gltf` 双坐标 → 合并为唯一 `kmp-scene-3d-gltf`；原「本波不做」中的动画/阴影/IBL/半透明/`gpuMs`/DRS/聚光等收进 0.5 验收。

## Decision

### 包与边界

1. **同仓三 artifact**（`io.github.sofarnobug`）：
   - `kmp-scene-3d` — 引擎核（Scene / Renderer / Engine…）；**不**依赖 glTF/Draco。
   - `kmp-gltf` — **中间 IR** + 解析；**硬依赖** `kmp-draco`；`GltfImageDecoder` SPI（默认四端 PNG/JPEG→RGBA）；**零依赖**引擎类型。
   - `kmp-scene-3d-gltf` — 桥：`GltfLoader` 实现（IR→`Scene`）；依赖核 + `kmp-gltf`。
2. **禁止** compile 依赖 `holm-gltf` / Holm；可对照抄算法。
3. **加载失败**抛类型化异常（如 `GltfException`）；禁止静默空几何 / 仅 `false`。
4. **动画 / 蒙皮**：本波忽略；只导入静态（bind pose）。
4b. **`IrGltfLoader` v1 加载契约**（东京剪影后补记）：
   - 默认 **`bakeWorldTransforms=true`**：节点世界矩阵烘进 pos/nrm/tangent，几何挂到单一 `gltf-root`（可绕中心 spin）；`false` 场景图路径留给动画波（当前抛错）。
   - 默认 **`skipOutlineMaterials=true`**：仅跳过名为 `outline`（及 `outline_*` / `*_outline`）的描边壳；**不**按暗色无贴图启发式丢弃（避免误杀 `glass_transp`）。
   - 见核内 `GltfLoadOptions`。

### 渲染与资源

5. **材质**：baseColor 贴图采样 + metallic/roughness 因子 + **法线贴图**；半透明排序与阴影后置。
6. **Mesh 布局**：升级含 **tangent**（含手性）；glTF 有 `TANGENT` 则用，否则加载路径 **生成**（MikkTSpace 类）。
7. **灯**：方向光 + **点光（衰减）**；**有上限、可配置的前向累加列表**（默认上限 **8**，超出截断并文档说明）；非分簇/延迟；聚光后置。Environment 本波仍可为色增强，**预过滤 IBL 后置**。
8. **GPU 缓存**：跨帧复用 Mesh/Index、纹理、Pipeline；按身份 **dirty** 才上传；`Engine.destroy` 释放。禁止每帧全量 create/destroy 当正式路径。
9. **离屏**：主 API `suspend fun renderOffscreen(...): EngineImage`，返回时 `rgbaBytes` 有像素（协程挂起等 GPU/map，不堵死调用约定外的线程模型细节由实现处理）。

### 门禁

10. **KuiklyScene3d 0.4 同波**：Demo 真 glb；四端 Present + 贴图/法线/点光可见；某端失败标 BLOCKED。

## Consequences

- 只要引擎、不要模型的宿主只引 `kmp-scene-3d`；要加载再加 `kmp-scene-3d-gltf`（传递 `kmp-gltf` + Draco）。
- `GltfLoader` 缝保留在核；`NoOpGltfLoader` 仍可作占位；真实现在桥包。
- 顶点 stride 破改：0.3 及更早程序化 Mesh 须随 0.4 改布局或提供兼容填充。
- `renderOffscreen` 从同步空 bytes 改为 suspend 有像素——**公开语义变更**，记 CHANGELOG Breaking/行为变更。
- 非本波：`gpuMs`/Query、DRS、阴影、预过滤 IBL、动画播放、半透明 OIT、第二图形后端。

## Considered Options（摘要）

- glTF 独立 git 仓 → 拒：同仓模块即可独立 Maven，演进更省。
- 插件直填 Scene、gltf 依赖核 → 拒：要 IR 可脱离引擎复用。
- 桥焊进主 artifact → 拒：强迫所有宿主背 Draco。
- 法线用屏幕导数 TBN → 拒：非现代主路径。
- 离屏仅回调 / 仅阻塞 → 拒：KMP 主路径用 suspend。
