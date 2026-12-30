//! JNI: com.jlj.kmp.scene3d.gltf.AndroidKtx2BasisNative

use std::sync::Mutex;

use jni::objects::{JByteArray, JClass};
use jni::sys::jbyteArray;
use jni::JNIEnv;

use crate::transcode_ktx2_rgba8;

static LAST_ERROR: Mutex<Option<String>> = Mutex::new(None);

fn set_last_error(msg: Option<String>) {
    if let Ok(mut slot) = LAST_ERROR.lock() {
        *slot = msg;
    }
}

fn clear_last_error() {
    set_last_error(None);
}

#[no_mangle]
pub extern "system" fn Java_com_jlj_kmp_scene3d_gltf_AndroidKtx2BasisNative_nativeLastError(
    env: JNIEnv,
    _class: JClass,
) -> jni::sys::jstring {
    let msg = LAST_ERROR
        .lock()
        .ok()
        .and_then(|slot| slot.clone())
        .unwrap_or_default();
    match env.new_string(msg) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

/// Returns layout: LE u32 width + LE u32 height + tightly packed RGBA8 level0.
/// On failure returns null and stores message in [`nativeLastError`].
#[no_mangle]
pub extern "system" fn Java_com_jlj_kmp_scene3d_gltf_AndroidKtx2BasisNative_nativeTranscodeKtx2ToRgba(
    env: JNIEnv,
    _class: JClass,
    bytes: jbyteArray,
) -> jbyteArray {
    clear_last_error();
    let result = (|| -> Result<Vec<u8>, String> {
        let arr = unsafe { JByteArray::from_raw(bytes) };
        let data = env
            .convert_byte_array(&arr)
            .map_err(|e| format!("byte array: {e}"))?;
        let (w, h, rgba) = transcode_ktx2_rgba8(&data)?;
        let mut out = Vec::with_capacity(8 + rgba.len());
        out.extend_from_slice(&w.to_le_bytes());
        out.extend_from_slice(&h.to_le_bytes());
        out.extend_from_slice(&rgba);
        Ok(out)
    })();
    match result {
        Ok(buf) => match env.byte_array_from_slice(&buf) {
            Ok(arr) => arr.into_raw(),
            Err(e) => {
                set_last_error(Some(format!("byte_array_from_slice: {e}")));
                std::ptr::null_mut()
            }
        },
        Err(msg) => {
            set_last_error(Some(msg));
            std::ptr::null_mut()
        }
    }
}
