# 开发者文档 · kmp-scene-3d（维护者 / 编码与构建 AI）

给**维护本仓的人**（改引擎/Kotlin、改 GPU 提交路径、改 glTF 桥、跑编译门与狗粮、发版的人与 AI）。
不是维护者？想在自己的项目里用引擎 → [docs/guide.md](docs/guide.md)；路人 → [README.md](README.md)；术语 → [CONTEXT.md](CONTEXT.md)。

## 1. 架构一眼看懂

```text
UI 层 / 宿主（KuiklyScene3d、原生壳、Compose MP …）
   │  EngineSurfaces.create(...)（suspend，各端原生 Surface/CAMetalLayer/OHNativeWindow/HTMLCanvasElement）
   ▼
Engine（门面：一 Surface 一 Engine；拥有帧循环、DRS、Perf 窗、离屏 Renderer）
   ├─ FramePump（默认 FixedStepFramePump 16ms，可替换 HostDrivenFramePump / 自定义 vsync）
   ├─ Scene 图 + Camera + Lights/Environment/Shadows/AnimationPlayer
   └─ Renderer（每帧：视锥粗筛/MeshLod → 阴影 Pass（CSM/点/聚光）→ 主 Pass（PBR lit / 蒙皮 / BLEND 排序）
        → [HDR RGBA16_FLOAT + tone map blit] → present）
        │  内部只经 GpuCompatTypes.kt / GpuCompatRuntime.kt（私有兼容壳）
        ▼
kmp-wgpu 0.9（implementation；公开面零 wgpu 类型）
```

- 核是**纯 Kotlin**：场景图 / PBR / 灯影 / 后处理调度都在 Kotlin，不在 Rust 里再起一套 native 场景图。
- 图形后端只经 `kmp-wgpu` 细 API（Renderer 主路径**禁止**用 `ModelPass` / `FullscreenPass`）；`EngineSurface` 是唯一公开可画目标（包装 0.9 画布）。
- `glSafeMode`：后端名含 `gl`（Android GLES、鸿蒙 GLES 等）时跳过 HDR 与实时阴影，直接 LDR 出屏，并用 GL 安全着色路径。
- GPU 缓存跨帧复用（mesh / texture / pipeline / skin UBO 等）；`destroyGpuCache()` 在切换设备或销毁时清理。
- 资产路径分离：主核只定义 `GltfLoader` / `Ktx2Decoder` 接口 + `NoOp*` 占位；真实现与 Draco/KTX2 在 `kmp-scene-3d-gltf`（经 `kmp-gltf`、`kmp-draco`、`kmp-ktx2-native`）。

## 2. 仓库布局

| 路径 | 职责 |
|---|---|
| `kmp-scene-3d/` | 引擎核模块（包 `com.jlj.kmp.scene3d`）：`Engine` / `EngineSurface` / `Renderer` / `GpuCompatTypes` / `GpuCompatRuntime` / `Scene` / `Node` / `Mesh` / `Material` / `Light` / `Camera` / `Animation` / `Skin` / `PostProcess` / `Pick` / `FramePerf` / `Shadow*` / `CullLodInstance` / `Ktx2` / `GltfLoader` / `PbrSceneSample` |
| `kmp-gltf/` | glTF / GLB 解析 → IR（`com.jlj.kmp.gltf`） |
| `kmp-scene-3d-gltf/` | 桥包（`com.jlj.kmp.scene3d.gltf`）：`IrGltfLoader`（IR→Scene、Draco、切线生成、蒙皮/动画）、`Ktx2BasisDecoder`、`Ktx2BasisNative`（四端 actual，仅 Android 接原生） |
| `kmp-ktx2-native/` | Rust Basis transcoder（仅 Android arm64-v8a；`build-android.sh` → gltf jniLibs） |
| `ohosInclude/` | 鸿蒙 KBA `includeBuild` composite（主 settings 无 `ohosArm64`） |
| `.codebuddy/` | 编码工作流：`agents-guide.md`、hooks（轻量编码闸 / compile-verify 留戳）、coding / code-review skill |
| `docs/` | `guide.md`（接入）· `runbook.md`（构建/狗粮/排障细则）· `roadmap.md`（版本板）· `device-check-list.md`（真机门禁）· `adr/`（决策）· `plans/` · `reviews/` |
| `AGENTS.md` | 维护者 AI 的路由 + 硬规则 |

## 3. 构建与编译门

前置：**JDK 17**；`settings.gradle.kts` 旁路 `includeBuild("../kmp-wgpu")` + `includeBuild("../kmp-scene-3d")` 内的同仓模块 + `includeBuild("../kmp-draco")`；`kmp-wgpu` 的 `implementation` 不进公开面。

改 Kotlin 源码必过全 target 编译门（与 `.codebuddy/workflow.json` / coding skill 一致）：

```bash
./gradlew compileDebugKotlinAndroid compileKotlinJs \
  compileKotlinIosArm64 compileKotlinIosSimulatorArm64 --console=plain
```

CodeBuddy 留戳包装（改了源码没留戳会被工作流拦）：

```bash
sh .codebuddy/hooks/run-hook.sh .codebuddy/hooks/compile-verify-stamp.mjs run \
  --reason "<一句>" -- \
  ./gradlew compileDebugKotlinAndroid compileKotlinJs \
  compileKotlinIosArm64 compileKotlinIosSimulatorArm64 --console=plain
```

仅文档改动可 `compile-verify-stamp.mjs skip --reason "..."`（有源码改动会被拒）。

| 改了什么 | 还要做什么 |
|---|---|
| `Renderer` / `GpuCompat*.kt` / GPU 提交路径 | 全 target 编译门 + 四端狗粮（尤其 `lights` / `perf` / `ibl` / `models`），见 §4 |
| `kmp-wgpu` 原生层（Rust） | 不在本仓编：去 `kmp-wgpu` 跑对应 `build-*.sh` 并在下游同步产物 |
| `kmp-ktx2-native/`（Rust/JNI） | `cd kmp-ktx2-native && ./build-android.sh` → `kmp-scene-3d-gltf/src/androidMain/jniLibs/arm64-v8a/libkmp_ktx2_native.so` |
| 鸿蒙专属 / KBA | 经 `../KuiklyScene3d/ohos_build.sh` 或 `ohosInclude` 约定验证 |
| `kmp-scene-3d-gltf` 解析/贴图 | 全 target 编译门 + `models` 页（SittingBox / LittlestTokyo）+ H5 `npm run h5-smoke` |

## 4. 狗粮与验证

本仓**没有**四端 App；真机 / 浏览器验证以同伴仓 [KuiklyScene3d](../KuiklyScene3d) 的 Demo 为准：

- 页面：`lights`（Dir / Spot / Point + Shadows ON/OFF）· `models`（SittingBox / **Tokyo**）· `ibl`（studio ON/OFF）· `perf`（S0 / S1_9 / S1_36）· `home`。
- Android：`cd ../KuiklyScene3d && ./gradlew :androidApp:installDebug`，runbook 见 [KuiklyScene3d Android runbook](../KuiklyScene3d/docs/specs/kuikly-dev-android/runbook.md)。
- H5：`cd ../KuiklyScene3d && PATH=/opt/homebrew/bin:$PATH npm run h5-smoke`（全量 rebuild + Playwright 双 oracle，产物 `build/h5-smoke/`）。
- iOS / 鸿蒙：见 [KuiklyScene3d iOS](../KuiklyScene3d/docs/specs/kuikly-dev-ios/runbook.md) / [Ohos](../KuiklyScene3d/docs/specs/kuikly-dev-ohos/runbook.md) runbook（iOS 用 `linkPodDebugFrameworkIosSimulatorArm64` + Xcode；鸿蒙 `./ohos_build.sh` + `ohosApp/runOhosApp.sh`）。
- 引擎层离屏冒烟：`PbrSceneSample.run()`（`suspend`，有像素断言）。
- 门禁记录：[docs/device-check-list.md](docs/device-check-list.md)（绿/勾选以它为准，冒烟绿 ≠ 真机表已勾）。

## 5. 编码规则（硬约定摘录）

1. 引擎核 **Kotlin**；禁止把场景图下沉成 Rust/C++ 第二套绑定（除非新 ADR 推翻）。
2. Renderer 主路径只走 wgpu 细 API；**禁止**包 `ModelPass` / `FullscreenPass` 糖。
3. 公开面用 `EngineSurface` / `EngineSurfaces`；禁止 `api` 透出 `kmp-wgpu*`；核不创建 OS 窗口；一 Surface 一 Engine。
4. 零 Kuikly 或其它 UI 框架必选依赖；UI 适配另仓（`KuiklyScene3d`）。
5. 右手 Y-up；`ColorSpace` 默认可配置（默认 `SrgbPbr`：albedo sRGB 意图、光照线性）。
6. `GltfLoadOptions.bakeWorldTransforms` 默认 **false**（保层次）；主核不解析 glb，失败抛类型化 `GltfLoadException`。
7. 身份 / 边界变更先改 `CONTEXT.md` + ADR，再改代码。
8. 样例/冒烟入口保持在 `PbrSceneSample`；新增公开 API 同步补 `docs/guide.md` 与 `CHANGELOG.md`。

## 6. 发布与下游本地联调

- 产物坐标：`io.github.sofarnobug:kmp-scene-3d`（核）· `io.github.sofarnobug:kmp-scene-3d-gltf`（唯一对外 glTF 坐标；0.4 过渡期曾见 `kmp-gltf`，不再单独发）。版本号在 `gradle.properties`（`MAVEN_VERSION`）；当前分支已推 origin，未发渠道。
- 下游本地联调：下游 `settings.gradle.kts` 用 `includeBuild("../kmp-wgpu")`（或下游 `kmp.wgpu.local=true` 机制）与 `../kmp-scene-3d`；鸿蒙走 `ohosInclude`。
- 发版前：全 target 编译门 + 狗粮 + `CHANGELOG.md` 条目 + 同步下游依赖版本（`kmp-scene-3d` 0.x 与 `kmp-wgpu` 0.9 的版本配对）。

## 7. 相关文档

| 文档 | 用途 |
|---|---|
| [docs/guide.md](docs/guide.md) | 接入方 API 指南（全部公开 API 与用法） |
| [docs/runbook.md](docs/runbook.md) | 构建/狗粮/GLES/Basis 操作细则与排障表 |
| [docs/device-check-list.md](docs/device-check-list.md) | 0.5 / 0.4 端态门禁 |
| [docs/roadmap.md](docs/roadmap.md) · [CHANGELOG.md](CHANGELOG.md) | 版本板与已落地/BLOCKED |
| [docs/adr/](docs/adr/) | ADR 0001–0007（`0007` = 0.5 目标） |
| [CONTEXT.md](CONTEXT.md) | 术语与边界 |
| [KuiklyScene3d/CONTRIBUTING.md](../KuiklyScene3d/CONTRIBUTING.md) | 四端起服 / UI 狗粮总入口 |
