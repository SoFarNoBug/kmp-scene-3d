# 0.5：完整渲染引擎（渲染 + 资产 + 可观测，非游戏全家桶）

审讯（2026-12-30）定：在 **0.4 Content-Complete** 之上，下一 tip **0.5** 把产品身份从「能进真模的薄核」抬到 **移动端完整渲染引擎**（对标 Filament / flutter_scene 的**渲染与查看器能力**，不是物理/音频/编辑器全家桶）。**0.5 渠道/门禁 = 下文验收表全绿**；可拆 PR，不打折发版。

## Status

Accepted · 2026-12-30  
版本目标：**0.5**（与 `kuikly-scene-3d` 0.5 同波）。  
修正：[ADR 0001](0001-independent-thin-engine-core.md) 的「薄到只够看」叙事 → 完整渲染；**物理 / 音频 / 编辑器 / 联网**非目标仍成立。  
修正：[ADR 0006](0006-content-complete-0.4.md) 的默认烘焙扁平、三 artifact glTF、以及「本波不做」清单中已列入本 ADR 验收者。

## Decision

### 身份与发版

1. **产品身份**：跨端 **完整渲染引擎核**（Scene 图 · PBR · 灯/影/IBL · 动画 · 后处理 · 可观测/可降配）。仍 **不含** 物理 / 音频 / 编辑器。
2. **tip 0.5**：下列验收 **全部** 通过才升 tip / 渠道；中间可分 PR。

### 场景图与 glTF 包

3. **默认保留完整节点树**（世界矩阵不烘进顶点）；`bakeWorldTransforms=true` 改为显式 opt-in。
4. **Maven 收拢**：对外只发 **`kmp-scene-3d-gltf` 一个** glTF artifact（IR + 桥同包；内部分模块可保留）。弃用单独发版的 `kmp-gltf` 坐标（可过渡期 deprecated 别名）。主核 `kmp-scene-3d` **仍不**依赖该包。

### 动画

5. **三类做满**：节点 TRS 关键帧 + 蒙皮（≥4 bone/顶点）+ Morph；公开播放 API（如 `Animation` / `AnimationPlayer` 或同级命名）；Demo 各至少一条可验收资源。

### 材质与透明

6. **glTF 核心 lit 通道齐**：metallic-roughness **贴图**、occlusion、emissive（因子+贴图）、`alphaMode`（OPAQUE/MASK/BLEND）；缺图合理默认，禁止静默丢通道。
7. **透明**：OPAQUE 早画；MASK 用 cutoff；BLEND **按相机距离稳定排序**。`skipOutlineMaterials` 仅业务开关，不得当透明正解。

### 灯光 · 阴影 · IBL

8. **灯**：`DirectionalLight` + `PointLight` + **`SpotLight`**；可配置前向/分簇列表（默认 **16～32**）+ 简单分簇/分 tile；截断可查、有文档。
9. **阴影**：方向光 **CSM（≥2 级）** + 点光阴影 + 聚光阴影；可关、可调 map 尺寸；Demo 可见接触感。默认软影可用 PCF（PCSS 等增强不挡验收）。
10. **IBL**：HDR/EXR（或等价）→ 预过滤 specular + irradiance；强度/旋转 API；**默认 studio** 环境，glb 弱布光也能过关观感。

### 后处理 · 相机 · 拾取

11. **后处理标配栈**（均可关）：HDR 中间缓冲 + ACES 或 PBR Neutral tone map + FXAA（或可选 MSAA）+ bloom + 基础 color grading（曝光/对比/饱和）。
12. **相机**：透视 + **正交**；透视 **物理曝光**（与 tone map/bloom 打通）；核内 **Orbit / Turntable** 程序控制器。
13. **拾取**：屏幕/视口 → 射线；返回最近命中（节点等）；不引入物理引擎。

### 性能 · 贴图

14. **可观测 + 可降配**：`FramePerfSample` 含 **`gpuMs`**（依赖 `kmp-wgpu` Query）；**DRS**；**视锥剔除**；**网格 LOD**；**实例化绘制 API**；压测可演示掉帧降分辨率。
15. **贴图**：KTX2（Basis UASTC/ETC1S）+ mip；吃 `KHR_texture_basisu`；RGBA8 仅回退。

### 非本 tip（增强，不挡 0.5）

16. Clearcoat / transmission / volume 等花活 KHR；面积光；OIT；TAA/SSR/DoF；>4 bone/顶点；物理 / 音频 / 编辑器。

## Consequences

- 0.4 默认烘焙扁平、前向灯上限 8、纯色 Environment、无阴影/动画等 **公开语义变更** → 记 CHANGELOG Breaking，Demo/门禁重写。
- UI 层同波见 KuiklyScene3d ADR（手势 · `onPick` · 一等 `loadGltf` · 单包依赖 `kmp-scene-3d-gltf`）。
- `kmp-wgpu` 需具备 Query（及 DRS/后处理所需能力）方可关 `gpuMs` 等门禁；缺则 0.5 标 BLOCKED，不降验收。

## Considered Options（摘要）

- 继续「薄核 + 后置无限延期」→ 拒（审讯明确一版全绿、不留手尾）。
- 引入物理/音频/编辑器对齐 flutter_scene 全家桶 → 拒（身份边界；走渲染完整）。
- 维持 `kmp-gltf` + `kmp-scene-3d-gltf` + 再拆 Kuikly gltf 包 → 拒（包过多）；合并引擎侧为一包、Kuikly 不另拆。
- 0.5 只做「能演示子集」→ 拒。
