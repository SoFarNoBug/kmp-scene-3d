# 独立薄引擎核

KMP 上层要对标至少 flutter_scene 级 3D 能力，且志向通用引擎；GPU 原语已在独立仓 `kmp-wgpu`。审讯（2026-12-28）定：**新建独立仓 `kmp-scene-3d`** 作为薄引擎核（Maven 拟 `io.github.sofarnobug:kmp-scene-3d`），与 `kmp-wgpu` 并列；**不**放进 wgpu 仓或其它产品仓。

产品叙事：`kmp-wgpu` + `kmp-scene-3d`（+ 未来 `kmp-gltf`）。

**非目标（本核身份）**：物理 / 音频 / 联网 / 编辑器 / MCP；Kuikly/Compose 一等依赖；glTF 实现（另包 `kmp-gltf`）；第二图形后端；C++ 引擎核。

**实现语言**：引擎核 **Kotlin（commonMain）**；Rust 仅通过依赖 `kmp-wgpu-native` 做 GPU；**不引入 C++**。
