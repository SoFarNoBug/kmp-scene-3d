package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/30
 * @Author: sofarnobug
 * @Description: HDR 中间缓冲 → Surface 的 fullscreen tone map / blit（ADR 0007 Wave C）。
 */
object PostProcessShaders {
    val VERTEX_WGSL: String = """
struct VOut {
    @builtin(position) position: vec4f,
    @location(0) uv: vec2f,
};
@vertex
fn vs_main(@builtin(vertex_index) vid: u32) -> VOut {
    // Oversized triangle (-1,-1)/(3,-1)/(-1,3) covers full NDC.
    // Old form (-1,-1)/(1,-1)/(-1,1) only fills one diagonal half → black wedge.
    var o: VOut;
    let u = f32((vid << 1u) & 2u);
    let v = f32(vid & 2u);
    o.position = vec4f(u * 2.0 - 1.0, v * 2.0 - 1.0, 0.0, 1.0);
    o.uv = vec2f(u, 1.0 - v);
    return o;
}
""".trimIndent()

    val FRAGMENT_WGSL: String = """
struct Post {
    exposure: f32,
    contrast: f32,
    saturation: f32,
    tone_map: f32,
};
@group(0) @binding(0) var src_tex: texture_2d<f32>;
@group(0) @binding(1) var src_samp: sampler;
@group(0) @binding(2) var<uniform> post: Post;

fn aces_tonemap(x: vec3f) -> vec3f {
    let a = 2.51;
    let b = 0.03;
    let c = 2.43;
    let d = 0.59;
    let e = 0.14;
    return clamp((x * (a * x + b)) / (x * (c * x + d) + e), vec3f(0.0), vec3f(1.0));
}

fn pbr_neutral(x: vec3f) -> vec3f {
    let start = 0.8;
    let y = max(x - vec3f(start), vec3f(0.0));
    return min(x, vec3f(1.0)) - y * y * 0.5;
}

@fragment
fn fs_main(@location(0) uv: vec2f) -> @location(0) vec4f {
    var c = textureSample(src_tex, src_samp, uv).rgb;
    let exp2 = exp2(post.exposure);
    c = c * exp2;
    if (post.tone_map > 0.5 && post.tone_map < 1.5) {
        c = aces_tonemap(c);
    } else if (post.tone_map > 1.5) {
        c = pbr_neutral(c);
    } else {
        c = clamp(c, vec3f(0.0), vec3f(1.0));
    }
    let luma = dot(c, vec3f(0.2126, 0.7152, 0.0722));
    c = mix(vec3f(luma), c, post.saturation);
    c = (c - vec3f(0.5)) * post.contrast + vec3f(0.5);
    return vec4f(clamp(c, vec3f(0.0), vec3f(1.0)), 1.0);
}
""".trimIndent()
}
