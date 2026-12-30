# kmp-ktx2-native（Rust）

Crate：`kmp_ktx2_native`（`cdylib` + `rlib`）  
内核：纯 Rust [`basisu`](https://crates.io/crates/basisu)（Basis Universal transcoder）。

## 职责（Wave 5 · Android M0）

- 输入：KTX2 / `.basis` 超压缩缓冲
- 输出：level0 紧密打包 RGBA8 + `(width, height)`
- Android：`android_jni.rs` → `com.jlj.kmp.scene3d.gltf.AndroidKtx2BasisNative`
- **不**解析 glTF；**不**上传 GPU

## 构建

Host 编译检查：

```bash
cd kmp-ktx2-native
cargo check
```

Android arm64-v8a（需 NDK + `cargo-ndk`）：

```bash
./build-android.sh
# → ../kmp-scene-3d-gltf/src/androidMain/jniLibs/arm64-v8a/libkmp_ktx2_native.so
```

`ANDROID_NDK_HOME` 未设时脚本会尝试 `$HOME/Library/Android/sdk/ndk/<最新>`。

## JNI 约定

- `nativeTranscodeKtx2ToRgba(ByteArray): ByteArray?`
  - 成功：前 8 字节小端 `width(u32) + height(u32)`，其后 RGBA8
  - 失败：返回 `null`，Kotlin 侧读 `nativeLastError()` 后抛 `GltfLoadException`
