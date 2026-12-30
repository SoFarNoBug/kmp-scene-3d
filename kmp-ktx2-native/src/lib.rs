//! kmp_ktx2_native · KTX2 Basis Universal transcoder (Wave 5 M0 Android).

use basisu::{DecodeFlags, TargetFormat, Transcoder};

#[cfg(target_os = "android")]
mod android_jni;

/// Transcode a KTX2 (or .basis) Basis Universal buffer to tightly packed RGBA8 level 0.
///
/// Returns `(width, height, rgba_bytes)` where `rgba_bytes.len() == width * height * 4`.
pub fn transcode_ktx2_rgba8(bytes: &[u8]) -> Result<(u32, u32, Vec<u8>), String> {
    if bytes.is_empty() {
        return Err("empty KTX2/Basis buffer".into());
    }
    let tex = Transcoder::new(bytes).map_err(|e| format!("basisu open: {e:?}"))?;
    let (width, height) = tex.base_dimensions();
    if width < 1 || height < 1 {
        return Err(format!("bad dimensions {width}x{height}"));
    }
    if !tex.supports(TargetFormat::Rgba32) {
        return Err(format!(
            "source {:?} does not support Rgba32",
            tex.source_format()
        ));
    }
    let rgba = tex
        .transcode(0, TargetFormat::Rgba32, DecodeFlags::NONE)
        .map_err(|e| format!("basisu transcode: {e:?}"))?;
    let expected = (width as usize)
        .checked_mul(height as usize)
        .and_then(|n| n.checked_mul(4))
        .ok_or_else(|| "dimension overflow".to_string())?;
    if rgba.len() != expected {
        return Err(format!(
            "RGBA size mismatch: got {} want {expected} ({width}x{height})",
            rgba.len()
        ));
    }
    Ok((width, height, rgba))
}
