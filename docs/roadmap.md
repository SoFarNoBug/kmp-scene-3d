# kmp-scene-3d · 版本 Roadmap

- Status: Active
- Date: 2026-12-29
- Tip / 目标: **0.4 Content-Complete**（ADR 0006）主实现已落地；UI 层 `KuiklyScene3d` 同波；真机/渠道待发
- Relates: [CONTEXT](../CONTEXT.md) · [CHANGELOG](../CHANGELOG.md) · [adr/](adr/) · 后端 [kmp-wgpu roadmap](../../kmp-wgpu/docs/roadmap-wgpu-primitives.md)

## 1. 目标

跨端 **薄 3D 引擎核**：保留模式场景图 + 强分离 Renderer；公开面不透 wgpu；帧循环在 Engine。对标至少 flutter_scene 的能力路径，**不含** 物理 / 音频 / 编辑器；glTF **解析不在主核 artifact**（同仓 `kmp-gltf` 模块）。

落成标准（持续）：

1. 公开 API 挂引擎类型（`Engine` / `Scene` / `EngineSurface`…），不挂某一 GPU 后端。
2. 首发后端 `kmp-wgpu` 仅 `implementation`；可大版本换实现。
3. UI 层（Kuikly / 原生 / CMP…）可多实现并存；本仓零 UI 框架依赖。

非目标（除非另 ADR）：

- 主核 artifact 硬绑 Draco / 系统图解码
- 第二套 native 场景图绑定；依赖 Holm / `holm-gltf`
- 进程单例 Engine；列表默认实时重岛策略（属产品/UI）

## 2. 产品分层

```text
业务 / Demo
 └─ UI 层（例：KuiklyScene3d）
      ├─ kmp-scene-3d              （核 → implementation wgpu）
      └─ kmp-scene-3d-gltf（可选）
           └─ kmp-gltf（IR）→ kmp-draco
```

| Artifact | 职责 |
|---|---|
| `kmp-scene-3d` | Scene 图 · Camera · Mesh · PBR · 灯 · Engine/FramePump · Renderer 缓存 · FramePerf · 离屏 |
| `kmp-gltf` | glTF/GLB → **IR**；Draco；`GltfImageDecoder`；零引擎类型 |
| `kmp-scene-3d-gltf` | IR → `Scene` 的 `GltfLoader` |
| UI 层 | OS View · FramePump · `onReady`/`onError`/`onPerf` |

## 3. 版本映射

| 版本 | 切片 | 业务能做什么 | 状态 |
|---|---|---|---|
| **0.1** | MVP 核 | Scene/PBR 子集；宿主注入 `GpuSurface`；外泵 | **历史 tip**（ADR 0001–0003） |
| **0.2** | 公开面零 wgpu | `EngineSurface` / `FramePump`；一 Surface 一 Engine | **已定**（ADR 0004） |
| **0.3** | FramePerf | opt-in `perfListener` → `FramePerfSample`（约 1s） | **已定**（ADR 0005） |
| **0.4** | Content-Complete | 真 glb；baseColor+法线；点光+方向光前向列表；GPU 缓存；suspend 离屏像素 | **主实现已落地**（ADR 0006；H5 smoke 绿；四端真机/渠道待发） |
| **0.5+** | 见后置 | 阴影 / IBL / 动画 / `gpuMs` / DRS… | **规划** |

## 4. 已交付摘要

| 版本 | ADR | 要点 |
|---|---|---|
| 0.1 | 0001–0003 | 独立核；图/Renderer 分离；PBR 子集；色域/Y-up；`GltfLoader` 缝 |
| 0.2 | 0004 | 藏 wgpu；建面工厂；默认 FixedStep + 可覆盖泵 |
| 0.3 | 0005 | `fps` / `frameMs`(CPU) / `drawCalls` / tris；无人听零记账 |
| 0.4 | 0006 | 三包；贴图/法线/点光；GPU 缓存；suspend 离屏；v1 烘焙+outline Options（真机待勾） |

## 5. 0.4 Content-Complete（ADR 0006）

验收（引擎 + Kuikly 同波）：

1. 经 `kmp-scene-3d-gltf` 加载真实 glb（含 Draco）进 `Scene`
2. baseColor 贴图 + MR 因子 + 法线贴图；缺切线则生成
3. 方向光 + 点光；可配置上限的前向列表（默认 8）
4. 跨帧 GPU 资源缓存（dirty 上传）
5. `suspend renderOffscreen` → `EngineImage.rgbaBytes` 非空
6. 四端门禁；失败标 BLOCKED

**本波不做：** 动画/蒙皮、阴影、预过滤 IBL、分簇光、半透明排序、`gpuMs`、DRS、焊 Holm。

建议实现序：缓存与材质/切线布局 → `kmp-gltf` IR+Draco+解码 → 桥 `loadInto` → 多灯 → 离屏 suspend → Kuikly Demo 真模。

## 6. 后置（0.3 Perf + 0.4 划出）

| 项 | 说明 | 依赖 / 备注 |
|---|---|---|
| `gpuMs` | GPU 完成时间 | `kmp-wgpu` Query |
| 历史拉取 / DRS | FrameInfo；动态分辨率 | 宜有较稳 Perf |
| 阴影 / 预过滤 IBL | 真环境光与接触感 | 大波 |
| 动画 / 蒙皮 | clip 采样 + skin | 改顶点路径 |
| 半透明 / 聚光 | OIT 或排序；spot | |
| 精美主页 / 滑条 N | Demo | Kuikly |
| 分簇前向等 | 超大灯光数 | 架构升级 |

## 7. 门禁

1. 引擎：Android + JS 至少编译；改 Present/内容须更 [device-check-list](device-check-list.md)。
2. UI：四端；0.3 `onPerf`；**0.4** 真模+贴图/法线/点光。
3. 文档：CONTEXT · 本 Roadmap · CHANGELOG · ADR 同波。

## 8. 进度板

- [x] 0.1 · 薄核骨架 + PBR 子集
- [x] 0.2 · EngineSurface / FramePump / 公开面零 wgpu
- [x] 0.3 · FramePerf + Kuikly `onPerf` / Demo HUD·压测页
- [ ] 0.3 · 渠道包（可与 0.4 合并发）
- [x] 0.4 · 三包 + Mesh12/灯/贴图/缓存 + suspend 离屏 + IrGltfLoader + Kuikly Demo GLB（编译）
- [ ] 0.4 · 四端真机冒烟（贴图/法线/点光/GLB）
- [ ] 0.4 · 渠道发版
- [ ] 后置 · 阴影 / IBL / 动画 / `gpuMs` / DRS

---

修订记录：

| 日期 | 变更 |
|---|---|
| 2026-12-29 | 初稿：0.1–0.3 |
| 2026-12-29 | 审讯定 0.4 Content-Complete（ADR 0006）；修正 glTF 同仓三包 |
| 2026-12-29 | 0.4 主实现落地；编译门禁 Android/JS；真机待勾 |
| 2026-12-30 | 入口 README/AGENTS/ADR 索引对齐 tip=0.4；Tokyo H5 彩模 + review r2；真机仍待勾 |
