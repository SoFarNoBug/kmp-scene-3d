# 四端门禁登记

编译 / 旁路 / 狗粮入口：[docs/runbook.md](runbook.md)。UI 真机矩阵见 [KuiklyScene3d Android runbook](../../KuiklyScene3d/docs/specs/kuikly-dev-android/runbook.md)。

## 0.5 完整渲染引擎（ADR 0007）— 不升 tip 前

| 项 | Android | iOS | Ohos | H5 / JS | 备注 |
|---|---|---|---|---|---|
| Kotlin 编译 | 待勾 | 待勾 | 跟壳 | 待勾 | 核 / gltf / 桥 |
| `FramePerfSample.gpuMs` 有限正数 | 待勾 | 待勾 | 待勾 | **BLOCKED** | 无 TIMESTAMP_QUERY → 诚实 NaN；H5 wasm 缺 Query 导出 |
| 蒙皮动画变形 | 待勾 | 待勾 | 待勾 | 待勾 | 非蒙皮回归须绿 |
| IBL studio / cube 观感 | 待勾 | 待勾 | 待勾 | 待勾 | 弱布光 glb 优于纯 ambient |
| 点/聚光接触影 | 待勾 | 待勾 | 待勾 | 待勾 | `pointEnabled`/`spotEnabled` 可关 |
| Basis `KHR_texture_basisu` 出图 | 待勾 | **BLOCKED** | **BLOCKED** | **BLOCKED** | 仅 Android `kmp-ktx2-native` M0 |
| FXAA / bloom | — | — | — | — | 非本波；不挡 tip 叙事外增强 |

本地：`includeBuild("../kmp-wgpu")` + `includeBuild("../kmp-draco")`；Basis：`kmp-ktx2-native/build-android.sh` → gltf `jniLibs`。

Demo 对照页（KuiklyScene3d `scene3dDemo`）：`perf`（gpuMs）· `lights`（Dir/Spot/Point + Shadows ON/OFF）· `ibl`（studio ON/OFF）· `models`（IBL + Anim 若有）。截图时同机位开/关各一张。

## 0.4 Content-Complete（ADR 0006）

| 端 | Kotlin 编译 | GLB/IR 路径 | 备注 |
|---|---|---|---|
| Android | `compileDebugKotlinAndroid`（核/gltf/桥）☑ | Demo via Kuikly | 真机视觉待勾 |
| H5 / JS | `compileKotlinJs`（核/gltf/桥）☑ | — | 真机/浏览器待勾 |
| iOS | `compileKotlinIosSimulatorArm64`（核/gltf/桥）☑ | — | 真机视觉待勾 |
| Ohos | `ohosInclude` + Kuikly `ohos_build.sh` link ☑ | Demo GLB 进 shared | 真机视觉待勾 |

## 0.1–0.3 历史

| 端 | Kotlin 编译 | PbrSceneSample | 状态 |
|---|---|---|---|
| Android | OK | 离屏 tip | tip 绿 |
| iOS | OK | 离屏 tip | tip 绿 |
| Ohos | 跟 wgpu | — | 壳随 Kuikly |
| H5 | OK | Async tip | tip 绿 |
