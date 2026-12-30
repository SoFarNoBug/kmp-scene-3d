# 四端门禁登记

## 0.4 Content-Complete（ADR 0006）

| 端 | Kotlin 编译 | GLB/IR 路径 | 备注 |
|---|---|---|---|
| Android | `compileDebugKotlinAndroid`（核/gltf/桥）☑ | Demo via Kuikly | 真机视觉待勾 |
| H5 / JS | `compileKotlinJs`（核/gltf/桥）☑ | — | 真机/浏览器待勾 |
| iOS | `compileKotlinIosSimulatorArm64`（核/gltf/桥）☑ | — | 真机视觉待勾 |
| Ohos | `ohosInclude` + Kuikly `ohos_build.sh` link ☑ | Demo GLB 进 shared | 真机视觉待勾 |

本地：`includeBuild("../kmp-wgpu")` + `includeBuild("../kmp-draco")`。

## 0.1–0.3 历史

| 端 | Kotlin 编译 | PbrSceneSample | 状态 |
|---|---|---|---|
| Android | OK | 离屏 tip | tip 绿 |
| iOS | OK | 离屏 tip | tip 绿 |
| Ohos | 跟 wgpu | — | 壳随 Kuikly |
| H5 | OK | Async tip | tip 绿 |
