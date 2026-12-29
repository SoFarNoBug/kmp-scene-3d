# 0.1 MVP：PBR 子集 · 宿主注入 Surface · 资产与色域

与 `kmp-wgpu` **0.7** Engine substrate（depth + Instance 等）同波验收。审讯（2026-12-28）锁定本波 MVP：

## Status

Accepted for **0.1.x** · 2026-12-28  
**第 1 条（Present / 帧泵）已被 [ADR 0004](0004-engine-public-api-hides-wgpu-0.2.md) 取代（0.2）。** 下列 2–7 与非本波范围在 0.2 仍适用，除非被更新 ADR 覆盖。

1. ~~**Present**：宿主创建 `GpuSurface`（`kmp-wgpu-surface`）并注入；核不创建 OS 窗口。帧泵宿主负责。~~ → 见 ADR 0004。
2. **资产**：内置几何 + 程序化 `Mesh`；`GltfLoader` 仅扩展缝，**无** glTF 实现（后继 `kmp-gltf`）。
3. **着色**：PBR 子集（baseColor / metallic-roughness 等）一步到位观感；**1× 方向光 + ambient + `Environment` 极简 IBL 占位**（完整预过滤 IBL / 阴影后置）。
4. **色域**：可配置 `ColorSpace`；**默认** sRGB/PBR 约定；可强制非 sRGB。与 ModelPass 旧约定分述，勿混。
5. **坐标**：右手 **Y-up**。
6. **提交**：只走 wgpu **细 API**；不包 ModelPass。糖可留在 wgpu 作兼容/Demo。（0.2：细 API 仅引擎 **implementation** 内使用，不进公开签名。）
7. **门禁**：四端同发同验收；Scene 自带 sample/壳；wgpu 另有无糖 Sample。某端不行标 BLOCKED。（0.2：按新公开面 **重验**；0.1 勾选仅历史。）

**非本波**：阴影、完整 IBL 烘焙、多灯产品目录、物理、编辑器、IDL~95%、代码生成绑定。
