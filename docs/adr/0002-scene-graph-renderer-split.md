# 场景图对外 · Renderer 强分离

审讯（2026-12-28）定：公开结构为 **保留模式场景图**（`Scene` / `Node` / `Mesh` / `Camera` / `Material`…），心智第一参照 **flutter_scene**；**Renderer / 资源 /（预留）物理** 不进 Node，经明确边界注入或隶属 `Engine`——分层纪律参照 **Filament**。three.js 仅作社区习惯对照，不当 SoT。

**拒绝**：首波以 ECS 为一等公民（可日后内部演进，另 ADR）；Scene 内部委托 `ModelPass`；核 POM 依赖 Kuikly 或其它 UI 产品仓。

扩展靠 Material / Light / Environment / 未来 `GltfLoader` 缝与 Renderer 替换点，而不是先上全量 ECS。
