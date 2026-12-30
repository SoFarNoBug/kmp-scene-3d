# kmp-scene-3d · 版本 Roadmap

- Status: Active
- Date: 2026-12-30
- Tip / 目标: **0.5 完整渲染引擎**（[ADR 0007](adr/0007-complete-rendering-engine-0.5.md)）；**0.4** 主实现已落地、真机/渠道可与 0.5 合并推进
- Relates: [CONTEXT](../CONTEXT.md) · [CHANGELOG](../CHANGELOG.md) · [adr/](adr/) · 后端 [kmp-wgpu roadmap](../../kmp-wgpu/docs/roadmap-wgpu-primitives.md) · UI [KuiklyScene3d ADR 0003](../../KuiklyScene3d/docs/adr/0003-complete-viewer-ui-0.5.md)

## 1. 目标

跨端 **完整渲染引擎核**：保留模式场景图 + 强分离 Renderer；公开面不透 wgpu；帧循环在 Engine。对标 Filament / flutter_scene 的**渲染与资产**能力；**不含** 物理 / 音频 / 编辑器。glTF **不在主核 artifact**（唯一包 `kmp-scene-3d-gltf`）。

落成标准（持续）：

1. 公开 API 挂引擎类型，不挂某一 GPU 后端。
2. 首发后端 `kmp-wgpu` 仅 `implementation`；可大版本换实现。
3. UI 层可多实现并存；本仓零 UI 框架依赖。

非目标（除非另 ADR）：

- 主核 artifact 硬绑 Draco
- 物理 / 音频 / 编辑器 / 联网
- 第二套 native 场景图；依赖 Holm / `holm-gltf`
- 进程单例 Engine；列表默认实时重岛（属产品/UI）

## 2. 产品分层

```text
业务 / Demo
 └─ UI 层（例：kuikly-scene-3d 单包）
      ├─ kmp-scene-3d                 （核 → implementation wgpu）
      └─ kmp-scene-3d-gltf（加载）     （IR + 桥 + Draco；0.5 合并唯一包）
```

| Artifact | 职责 |
|---|---|
| `kmp-scene-3d` | Scene · Camera · Mesh · 完整 PBR · 灯/影/IBL · 动画 · 后处理 · Engine/FramePump · Perf/DRS · 拾取 · 离屏 |
| `kmp-scene-3d-gltf` | 唯一 glTF 包：解析/IR/桥/`GltfLoader`；KTX2/Basis |
| UI 层 | OS View · FramePump · 手势 · `onPick` · `loadGltf` · `onReady`/`onError`/`onPerf` |

## 3. 版本映射

| 版本 | 切片 | 业务能做什么 | 状态 |
|---|---|---|---|
| **0.1** | MVP 核 | Scene/PBR 子集；宿主注入 `GpuSurface`；外泵 | **历史** |
| **0.2** | 公开面零 wgpu | `EngineSurface` / `FramePump` | **已定**（ADR 0004） |
| **0.3** | FramePerf | opt-in `perfListener` | **已定**（ADR 0005） |
| **0.4** | Content-Complete | 真 glb；baseColor+法线；点光+方向光；GPU 缓存；suspend 离屏 | **主实现已落地**（ADR 0006；真机/渠道待发） |
| **0.5** | 完整渲染引擎 | 见 §5 / ADR 0007；Kuikly 同波完整查看器 | **已定目标**（审讯 2026-12-30） |

## 4. 已交付摘要

| 版本 | ADR | 要点 |
|---|---|---|
| 0.1 | 0001–0003 | 独立核；图/Renderer 分离；PBR 子集；色域/Y-up；`GltfLoader` 缝 |
| 0.2 | 0004 | 藏 wgpu；建面工厂；默认 FixedStep + 可覆盖泵 |
| 0.3 | 0005 | `fps` / `frameMs`(CPU) / `drawCalls` / tris |
| 0.4 | 0006 | 双 glTF 包（→0.5 合并）；贴图/法线/点光；缓存；suspend 离屏；默认烘焙（→0.5 改默认） |

## 5. 0.5 完整渲染引擎（ADR 0007）

验收（引擎 + Kuikly **全绿**才升 tip）：

1. 默认保留 glTF 节点树；烘焙扁平 opt-in
2. 节点动画 + 蒙皮（≥4 bone）+ Morph + 播放 API + Demo 资源
3. MR 贴图 / AO / emissive / alphaMode；OPAQUE·MASK·排序 BLEND
4. 方向/点/聚光；默认 16～32 + 简单分簇；截断可查
5. CSM + 点/聚光阴影；可关可调；Demo 接触感
6. 预过滤 IBL + 默认 studio；强度/旋转
7. HDR + tone map + AA + 可关 bloom + 基础调色
8. 透视+正交；物理曝光；核内 Orbit/Turntable
9. `gpuMs` + DRS + 视锥剔除 + LOD + 实例化
10. KTX2/Basis + mip + `KHR_texture_basisu`
11. 射线拾取 API
12. 唯一 artifact `kmp-scene-3d-gltf`（合并原 `kmp-gltf`）
13. Kuikly：内置手势、`onPick`、一等 `loadGltf`、单包（ADR 0003）

**非 0.5（增强）**：花活 KHR（clearcoat/transmission…）、面积光、OIT、TAA/SSR/DoF、物理/音频/编辑器。

## 6. 门禁

1. 引擎：Android + JS 至少编译；改 Present/内容须更 [device-check-list](device-check-list.md)。
2. UI：四端；0.5 查看器手势/加载/拾取 + 引擎 §5 观感项。
3. 文档：CONTEXT · 本 Roadmap · CHANGELOG · ADR 同波。
4. `gpuMs` 等依赖 `kmp-wgpu` Query：后端未就绪则标 BLOCKED，**不**降验收口径。

## 7. 进度板

- [x] 0.1 · 薄核骨架 + PBR 子集
- [x] 0.2 · EngineSurface / FramePump / 公开面零 wgpu
- [x] 0.3 · FramePerf + Kuikly `onPerf`
- [ ] 0.3/0.4 · 渠道包（可与后续 tip 合并发）
- [x] 0.4 · Content-Complete 主实现（编译；H5 smoke）
- [ ] 0.4 · 四端真机冒烟
- [x] 0.5 · 审讯定案（ADR 0007 + Kuikly ADR 0003 + CONTEXT/roadmap）
- [x] 0.5 · Wave0–1 + 公开 API 面（编译 Android/JS；见 CHANGELOG 已落地）
- [x] 0.5 · GPU 全栈主实现（方向光 CSM / HDR+DRS / 蒙皮 IR / 未压缩 KTX2）
- [x] 0.5 · GPU 余项主实现：Present gpuMs · 蒙皮 GPU · IBL cube · 点/聚光影 · Basis Android JNI（**不升 tip**）
- [ ] 0.5 · 实现与四端门禁全绿（H5 Query/Basis、真机观感）
- [ ] 0.5 · 渠道发版

---

修订记录：

| 日期 | 变更 |
|---|---|
| 2026-12-29 | 初稿：0.1–0.3 |
| 2026-12-29 | 审讯定 0.4 Content-Complete（ADR 0006）；修正 glTF 同仓三包 |
| 2026-12-29 | 0.4 主实现落地；编译门禁 Android/JS；真机待勾 |
| 2026-12-30 | 入口对齐 tip=0.4；Tokyo H5 彩模 + review r2 |
| 2026-12-30 | 审讯定 0.5 完整渲染引擎（ADR 0007）；glTF 合并为一包；后置表收进 0.5 验收 |
| 2026-12-30 | GPU 余项主实现收口（Query/gpuMs、蒙皮、IBL、点聚光影、Basis Android）；不升 tip |
