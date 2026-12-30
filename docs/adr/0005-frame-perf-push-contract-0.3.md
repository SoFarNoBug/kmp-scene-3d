# 0.3：FramePerf 推送契约

审讯（2026-12-29）定：在 **0.2** Present/帧泵稳定之后，为引擎增加 **opt-in 性能采样**公开面；与 UI 层事件（如 Kuikly `onPerf`）对齐。对标移动端「区分流畅度 vs CPU 提交成本」的做法（Android FrameMetrics / Filament FrameInfo 的分层思想），本波 **不**承诺 GPU 秒表。

## Status

Accepted · 2026-12-29  
版本目标：**0.3**（与 `kuikly-scene-3d` 0.3 同波）。

## Decision

1. **归属**：计量挂在 `Engine` 帧回调内（包住对 `Renderer` 的 Present 提交）；UI 层只透传，不自算第二套 FPS。
2. **投递**：仅 **推送**。公开类型 **`FramePerfSample`**；引擎 **`perfListener`**。约 **1 秒**汇总一次。不提供拉取历史 API（另波）。
3. **字段**：`fps`（窗内成功提交次数折算）、`frameMs`（提交段 CPU 墙钟均值；文档须注明可能含等 GPU 阻塞，**不是** GPU 完成时间）、`drawCalls`、三角形近似。后两者取窗内 **最后一次成功提交** 的快照。
4. **开销**：仅当 `perfListener != null`（或等价「有人听」）时统计；无人听为零额外记账。
5. **非目标（本波）**：GPU timestamp / Query；FrameInfo 历史与动态分辨率；压测场景 API（场景留各 UI Demo）。
6. **版本**：`kmp-scene-3d` **0.3** 引入本契约；0.2 行为不变。

## Consequences

- Kuikly 等 UI 层用 `onPerf` 透传 `FramePerfSample`（或等价 map），约 1Hz，禁止每帧打穿声明式 UI。
- Demo：主页可叠 HUD；压测页（S0 空场 / S1 可切 9·36 立方体）验证数字随负载变化；精美展示与更多场景见 [roadmap](../roadmap.md)。
- **Roadmap（明确后置）**：见 [roadmap §5](../roadmap.md#5-后置adr-0005-明确划出) — `gpuMs`（依赖 `kmp-wgpu` Query）；历史拉取；DRS；高面/resize/lifecycle 压测；精美主页；滑条调 N；始终后台统计或独立 `reportPerf` Attr。
