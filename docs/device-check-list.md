# 四端门禁登记（0.1 / 依赖 wgpu 0.7 tip）

| 端 | Kotlin 编译 | PbrSceneSample | 窗口壳 | 状态 |
|---|---|---|---|---|
| Android | `compileDebugKotlinAndroid` OK | 离屏 tip | 待补 | tip 绿 |
| iOS | `compileKotlinIosArm64` OK | 离屏 tip | 待补 | tip 绿 |
| Ohos | 跟 wgpu / 无本仓独立 task | — | 待补 | 文档诚实：壳未建 |
| H5 | `compileKotlinJs` OK | Async tip | 待补 | tip 绿 |

依赖：本地 `includeBuild("../kmp-wgpu")`；wgpu native 0.7 tip 已四端重编。
