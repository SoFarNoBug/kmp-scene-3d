# 计划：kmp-wgpu 0.7 Engine substrate + kmp-scene-3d 0.1

- Status: Accepted（审讯 2026-12-28 已确认）
- Repos: `~/Studio/kmp/kmp-wgpu` · `~/Studio/kmp/kmp-scene-3d`（本仓已建文档骨架）

## 1. 目标

1. **`kmp-wgpu` 0.7.0**：Engine substrate（depth + Instance + 细 Present 多 draw 无糖）+ `docs/idl-coverage.md` 骨架；ABI 新版本（拟 3）。
2. **`kmp-scene-3d` 0.1.0**：独立仓薄引擎核；PBR 子集；宿主注入 `GpuSurface`；四端冒烟。
3. **非目标**：Holm 拆光、glTF 实现、~95% IDL、代码生成管线、物理/编辑器、C++。

## 2. 依赖顺序

```text
kmp-wgpu 0.7 substrate（可跑 Sample）
    → kmp-scene-3d KMP 脚手架 + API 骨架
    → Renderer PBR 子集接细 API
    → 四端双仓门禁
```

Scene 实现编码须在 wgpu depth/Instance 可用之后（或同 PR 列车但 wgpu 先绿）。

## 3. kmp-wgpu 0.7 工作项

| # | 项 | 验收 |
|---|---|---|
| W1 | ADR 0009 + Roadmap/CONTEXT/CHANGELOG Unreleased | 文档对齐 |
| W2 | RenderPass depth（+ stencil 可选后置） | 离屏 + Present 均可挂深度 |
| W3 | Vertex Instance step + `instanceCount` draw | Sample 多实例 |
| W4 | 细 Present 多 draw / 多 pipeline 无糖 Sample | `DepthInstanceSample`（名可变） |
| W5 | Native ABI bump + 四端重编产物 | `abi_version` 新值 |
| W6 | `docs/idl-coverage.md` 骨架（✅/🟡/❌） | 不宣称 95% |
| W7 | 渠道包 0.7.0（Maven / tag / npm / ohpm…） | 跟既有发版纪律 |

糖（ModelPass/Fullscreen）保留；guide 注明引擎主路径走 Scene。

## 4. kmp-scene-3d 0.1 工作项

| # | 项 | 验收 |
|---|---|---|
| S0 | 仓文档（CONTEXT/ADR/README） | **已做** |
| S1 | Git 初始化 + KMP 库脚手架（gradle、`com.jlj.kmp.scene3d`） | 编译通过 |
| S2 | `Scene`/`Node`/`Mesh`/`Camera`/`Engine`/`Renderer` API 骨架 | 与 ADR 0002 一致 |
| S3 | 内置几何 + 程序化 Mesh | 无 glTF |
| S4 | PBR 子集材质 + 方向光/ambient + Environment 占位 | 可见明暗/MR |
| S5 | 色域可配置（默认 sRGB/PBR）；Y-up | 文档 + 行为 |
| S6 | 宿主注入 `GpuSurface` 渲染路径 | sample/壳四端 |
| S7 | `GltfLoader` 缝（接口/空） | 无实现也 OK |
| S8 | 依赖 kmp-wgpu 0.7（Central 或 includeBuild） | 版本钉死 |

## 5. 门禁

- **wgpu**：无糖 Sample 证明 depth + Instance。
- **scene**：自仓窗口/壳证明 Scene 图 + PBR 子集。
- **四端**：Android / iOS / Ohos / H5；失败标 BLOCKED。

## 6. 编码放行

文档与建仓目录已落。**Gradle/Kotlin/Rust 实现**须用户对本会话确认闸选 **1** 或 **2**（或「按计划执行」）后再改业务代码；涉及 `kmp-wgpu` 时先 Read 该仓编码 Skill（若适用）/ 按该仓 CONTRIBUTING。

## 7. 修订

| 日期 | 变更 |
|---|---|
| 2026-12-28 | 审讯确认；建 `kmp-scene-3d` 文档仓；本计划 Accepted |
