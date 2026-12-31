# 审查发现面（review_heuristics.md）· kmp-scene-3d

> **SoT**：本文件。Skill **不复述**卡片全文。
> **定级**：写结论前仍须 Read [`severity.md`](severity.md)。
> **规范对照来源**：`AGENTS.md`「硬规则」· `CONTEXT.md` 术语与 _Avoid_ · 命中 ADR · 编码 skill `project.yaml` 的 `rules[]`。

## 读码顺序

1. **范围**：对齐 `docs/plans/<task-id>.md`（强制检查表第 1 条）
2. **按 diff 开卡**：用下方路由表打开 1～3 张卡（深度发现）
3. **硬规则对照**：`AGENTS.md` 硬规则 1–7 + `CONTEXT.md` 命中术语的 _Avoid_ + 命中 ADR（强制检查表第 4～5 条）
4. **meta 最后**：`CHANGELOG.md`、写权限、规范候选、端态缺口

禁止颠倒成「先填报告格式、再扫一眼 diff」。

## diff 路由

| diff 信号（路径 / 符号） | 打开卡 |
|--------------------------|--------|
| `public fun` / `public class` / `api ` / 返回类型含 `wgpu` / `Engine(` 新构造 / 公开默认值 | 卡 A 契约与硬规则 |
| `Renderer` / `RenderPass` / `RenderPipeline` / `BindGroup` / WGSL / `group(0)` / `group(1)` / `ModelPass` / `FullscreenPass` | 卡 B 渲染主路径 |
| `Engine.start` / `stop` / `FramePump` / `renderToSurface` / `renderOffscreen` / `suspend` / `EngineSurfaces` | 卡 C 生命周期与并发 |
| `GpuResourceCache` / `createBuffer` / `createTexture` / `destroy` / `dirty` / surface 重建 | 卡 D GPU 资源 |
| `expect` / `actual` / `iosMain` / `jsMain` / `androidMain` / `ohos` / `JNI` / `external fun` | 卡 E 多端一致 |
| `GltfLoadOptions` / `IrGltfLoader` / `bakeWorldTransforms` / `skipOutlineMaterials` / Draco / KTX2 / `Mesh.skinned` | 卡 F 资产路径 |
| 矩阵 / 坐标 / `Y-up` / 单位 / `ColorSpace` / `exposureEv` / `renderScale` | 卡 G 量纲与约定 |
| `FramePerfSample` / `gpuMs` / `NaN` / `drawCalls` / `truncatedLights` | 卡 H 可观测诚实 |

无路由命中时仍做卡 A 轻扫（公开面是否泄漏 wgpu）。

---

## 卡 A · 契约与硬规则

**何时打开**：动了公开 API、模块依赖、默认值。

**必问**：

1. 公开签名 / 返回类型是否出现 `wgpu` 类型（`Device` / `TextureView` / `Surface`）？→ `P0-arch-violation`
2. 主核 `kmp-scene-3d/build.gradle.kts` 是否新增 glTF / Draco / Kuikly / UI 框架依赖（非 `implementation` 的 wgpu 除外）？→ `P0-arch-violation`
3. 默认行为与 ADR 是否一致（`bakeWorldTransforms` 默认 false；`Scene.maxLights` 默认 32；`gpuMs` 缺支持为 NaN）？不一致且行为错 → `P0-api-contract`；仅文档 → `P1-doc-drift`
4. 新术语是否已在 `CONTEXT.md`？未登记者提案「文档影响」，不改文件。

**勿报**：内部私有 API 的参数顺序、命名风格。

---

## 卡 B · 渲染主路径

**何时打开**：动 Renderer / pipeline / shader。

**必问**：

1. 主路径是否只走 wgpu 细 API（无 `ModelPass` / `FullscreenPass` 糖）？→ 违反 = `P0-arch-violation`
2. shader 的 `group(N)` 绑定与 Kotlin 侧 bind group 索引是否一致（skinned 双 pipeline：group(1) joint UBO；阴影 VS 同步）？错位且可达 → `P0-silent-fail`
3. 新增通道是否接入 `Renderer` 的调度（影 → OPAQUE → MASK → BLEND → 后处理），还是旁路自绘？旁路导致功能整条不生效 → `P0-silent-fail`
4. 改了 WGSL 字符串却未改对应的 pipeline layout / 反之？→ `P0-build-break`（编译期校验缺失时）或 `P0-silent-fail`

**勿报**：着色微调且无功能失效证据。

---

## 卡 C · 生命周期与并发

**何时打开**：动 Engine / FramePump / Surface / 离屏。

**必问**：

1. `start` / `stop` 与 `renderToSurface` 交错是否安全？宿主覆盖 FramePump 后自调渲染是否被文档禁止？→ `P1-concurrency`
2. `renderOffscreen` 失败路径是否抛类型化异常而非返回空 `rgbaBytes`？空当成功 → `P0-silent-fail`
3. 一 Surface 一 Engine 粒度是否被破坏（进程单例 / 多 Surface 共用）？→ `P0-api-contract`
4. Surface 丢失 / 重建后缓存是否失效？→ `P1-gpu-resource`

---

## 卡 D · GPU 资源

**何时打开**：动缓存、buffer / texture 创建销毁。

**必问**：

1. 每帧路径是否有 `create*` / `destroy` 未走 `GpuResourceCache`？→ `P1-gpu-resource` / `P1-perf-regression`
2. dirty 上传是否只在内容变化时发生？
3. 应用退出 / `stop` 后资源是否释放（库场景可容忍，但需登记）？

---

## 卡 E · 多端一致

**何时打开**：动平台源集、expect/actual、JNI。

**必问**：

1. `expect` 是否每个 target 都有 `actual`（含 ohos）？→ 缺 = `P0-build-break`
2. `commonMain` 是否用了平台专属 API？→ `P0-build-break`
3. 某端诚实抛错的路径是否在 README 能力表标 ◐ / ✗？未标 → `P1-multiplatform-gap`
4. Android JNI（`kmp-ktx2-native`）签名与 Kotlin `external fun` 是否一致？→ 不一致 = `P0-crash`

---

## 卡 F · 资产路径

**何时打开**：动 glTF / IR / 桥包。

**必问**：

1. 主核是否新增 glb 解析 / Draco 依赖？→ `P0-arch-violation`
2. 加载失败是否抛类型化异常，而非静默空场景？→ `P0-silent-fail`
3. `bakeWorldTransforms` 默认值与运行时改子节点 TRS 的语义是否一致（烘焙模式下不可改）？→ `P1-doc-drift` 或 `P0-api-contract`
4. `skipOutlineMaterials` 是否按名跳过且不误伤其它材质？

---

## 卡 G · 量纲与约定

**何时打开**：矩阵 / 坐标 / 单位 / 色彩。

**必问**：

1. 右手 Y-up 是否被局部改成 Y-down？→ 已论证渲染错 = `P0-api-contract`
2. 弧度 / 角度、毫米 / 米、sRGB / linear 是否只在一处转换？可疑未证 → `P1-unlisted` + 待补桶
3. `exposureEv` 与后处理曝光是否同源？

---

## 卡 H · 可观测诚实

**何时打开**：动 FramePerfSample / gpuMs / 统计字段。

**必问**：

1. 缺 `TIMESTAMP_QUERY` / 导出时 `gpuMs` 是否为 NaN 而非假数？假数 → `P0-silent-fail`（能力表宣称 ✗ 却报值）
2. `frameMs` 是否被当成 GPU 完成时间写入文档？→ `P1-doc-drift`
3. `truncatedLights` 是否在截断时真的非空？

---

## 样例速查

- **正**：公开 `fun render(device: Device)` 透出 wgpu → `P0-arch-violation`
- **反**：KDoc 写「默认烘焙」而代码默认 false → `P1-doc-drift`，不是 P0
- **正**：iOS 路径 `Ktx2BasisDecoder` 抛错但 README 标 ✓ → `P1-multiplatform-gap`（文档 + 行为）
- **反**：怀疑某端可能 NaN 但无复现 → `P1-unlisted`，不要硬塞 P0
