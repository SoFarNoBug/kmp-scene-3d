# runbook · kmp-scene-3d（操作细则）

> 本文件是 [CONTRIBUTING.md](../CONTRIBUTING.md)（开发者文档）的操作细则：编译门命令 / 依赖旁路 / Basis so / 经外部宿主工程狗粮与排障表。  
> 本仓**无**四端 App；Present 真机验证由外部宿主工程承担。

## 前置

| 项 | 约定 |
|---|---|
| JDK | **17** |
| 旁路 | `settings.gradle.kts` → `includeBuild("../kmp-wgpu")` + `includeBuild("../kmp-draco")` |
| GPU | `kmp-wgpu` + `kmp-wgpu-surface`（implementation；勿 `api` 透出） |
| UI 狗粮 | 外部宿主工程（另行维护；本仓零 UI 框架必选依赖） |

## 编译门（改源码必过）

全 target（与 `.codebuddy/workflow.json` / coding skill 一致）：

```bash
./gradlew compileDebugKotlinAndroid compileKotlinJs \
  compileKotlinIosArm64 compileKotlinIosSimulatorArm64 --console=plain
```

CodeBuddy 留戳包装：

```bash
sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/compile-verify-stamp.mjs run \
  --reason "<一句>" -- \
  ./gradlew compileDebugKotlinAndroid compileKotlinJs \
  compileKotlinIosArm64 compileKotlinIosSimulatorArm64 --console=plain
```

| 改了什么 | 另跑 |
|---|---|
| `kmp-ktx2-native/`（Rust/JNI） | `kmp-ktx2-native/build-android.sh` → `kmp-scene-3d-gltf/.../jniLibs` |
| Ohos 专属 / KBA | 经宿主工程的鸿蒙构建脚本或本仓 `ohosInclude` 约定 |
| `kmp-wgpu-native` | **在 kmp-wgpu 仓**编各端 so/wasm；本仓 Gradle 不编 Rust |

仅文档：`compile-verify-stamp.mjs skip --reason "..."`（有源码改动会被拒）。

## 模块地图

| 路径 | 用途 |
|---|---|
| `kmp-scene-3d/` | 引擎核（Scene / Engine / Renderer） |
| `kmp-gltf/` | IR 解析（ADR 0006） |
| `kmp-scene-3d-gltf/` | `IrGltfLoader` 桥（0.5 起对外唯一 glTF 坐标） |
| `kmp-ktx2-native/` | Android Basis transcoder |
| `docs/device-check-list.md` | 端态门禁登记 |
| `docs/adr/0007-*.md` | tip 0.5 目标 |

## 经外部宿主工程狗粮（真机 / H5）

引擎行为变更（灯/影/IBL/蒙皮/glSafe/排序…）须在外部宿主 Demo 工程点全矩阵，勿只编译绿：

- Android：在宿主工程装 Debug 包到真机（无独立 UI 仓时，按宿主工程 Android runbook 起服）。
- H5：在宿主工程跑浏览器冒烟（`npm run h5-smoke` 等价门禁）。
- 必点页面：`lights` Dir/Spot/Point + Shadows ON/OFF · `models` SittingBox/**Tokyo** · `perf` S0/S1_9/**S1_36** · `ibl` ON/OFF。

## GLES / glSafe（Android 常见）

| 现象 | 说明 |
|---|---|
| backend 含 `gl` | Renderer `glSafeMode`：跳 HDR/实时影；`FRAGMENT_WGSL_GL_SAFE` |
| `gpuMs=NaN` | 无 TIMESTAMP_QUERY → 诚实 NaN（H5 同） |
| 关影 / Spot / Point 黑屏 | 先查 UI 是否 remount；再查本仓着色 / UBO；UI 大红字看 `RENDER_FAILED` |

## Basis（Android）

```bash
cd kmp-ktx2-native
./build-android.sh
# → ../kmp-scene-3d-gltf/src/androidMain/jniLibs/arm64-v8a/libkmp_ktx2_native.so
```

其它端 Basis：**BLOCKED**（诚实抛错）；勿假装全端可用。见 [kmp-ktx2-native/README.md](../kmp-ktx2-native/README.md)。

## 硬规则（排障时别踩）

1. 核内禁止 glTF/Draco 依赖；真 glb 走 `kmp-scene-3d-gltf`。  
2. Renderer 主路径只用 wgpu **细 API**；禁止包 `ModelPass` / `FullscreenPass`。  
3. 公开面不透 wgpu；一 Surface 一 Engine。  
4. 改身份 / 边界先改 CONTEXT + ADR，再改代码。

## 相关文档

| 文档 | 用途 |
|---|---|
| [AGENTS.md](../AGENTS.md) | AI 路由 |
| [CONTEXT.md](../CONTEXT.md) | 术语 |
| [docs/roadmap.md](roadmap.md) | 版本板 |
| [docs/device-check-list.md](device-check-list.md) | 门禁表 |
| 外部宿主工程文档（另行维护） | 四端起服 / 真机与浏览器狗粮 |
