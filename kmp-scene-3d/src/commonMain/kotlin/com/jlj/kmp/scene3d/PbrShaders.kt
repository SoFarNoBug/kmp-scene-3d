package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: PBR 子集 WGSL（ADR 0006）：TBN、baseColor+法线贴图、前向灯（≤8）。
 * Bind group：0=frame，1=model，2=material（ubo + base 贴图/采样器 + 法线贴图/采样器）。
 */
object PbrShaders {
    const val MAX_LIGHTS: Int = 8

    val VERTEX_WGSL: String = """
struct Frame {
    view_proj: mat4x4f,
    camera_pos: vec3f,
    ambient: f32,
    env_color: vec3f,
    light_count: f32,
    lights: array<vec4f, ${MAX_LIGHTS * 3}>,
};
struct Model {
    model: mat4x4f,
    normal_mat: mat4x4f,
};
@group(0) @binding(0) var<uniform> frame: Frame;
@group(1) @binding(0) var<uniform> model: Model;

struct VOut {
    @builtin(position) position: vec4f,
    @location(0) world_pos: vec3f,
    @location(1) normal: vec3f,
    @location(2) uv: vec2f,
    @location(3) tangent: vec3f,
    @location(4) bitangent: vec3f,
};

@vertex
fn vs_main(
    @location(0) position: vec3f,
    @location(1) normal: vec3f,
    @location(2) uv: vec2f,
    @location(3) tangent: vec4f,
) -> VOut {
    var o: VOut;
    let world = model.model * vec4f(position, 1.0);
    o.world_pos = world.xyz;
    let n = normalize((model.normal_mat * vec4f(normal, 0.0)).xyz);
    let t = normalize((model.normal_mat * vec4f(tangent.xyz, 0.0)).xyz);
    o.normal = n;
    o.tangent = t;
    o.bitangent = cross(n, t) * tangent.w;
    o.uv = uv;
    o.position = frame.view_proj * world;
    return o;
}
""".trimIndent()

    val FRAGMENT_WGSL: String = """
struct Frame {
    view_proj: mat4x4f,
    camera_pos: vec3f,
    ambient: f32,
    env_color: vec3f,
    light_count: f32,
    lights: array<vec4f, ${MAX_LIGHTS * 3}>,
};
struct Material {
    base_color: vec4f,
    metallic: f32,
    roughness: f32,
    /** >0.5 才走法线贴图+TBN；否则用顶点法线（对齐 Holm ModelPass，避免坏切线把光照打没）。 */
    has_normal_map: f32,
    /** >0.5 时翻背向法线（glTF doubleSided）。 */
    double_sided: f32,
};
@group(0) @binding(0) var<uniform> frame: Frame;
@group(2) @binding(0) var<uniform> material: Material;
@group(2) @binding(1) var base_tex: texture_2d<f32>;
@group(2) @binding(2) var base_samp: sampler;
@group(2) @binding(3) var normal_tex: texture_2d<f32>;
@group(2) @binding(4) var normal_samp: sampler;

const PI: f32 = 3.14159265359;

fn distribution_ggx(n_dot_h: f32, roughness: f32) -> f32 {
    let a = roughness * roughness;
    let a2 = a * a;
    let d = n_dot_h * n_dot_h * (a2 - 1.0) + 1.0;
    return a2 / (PI * d * d + 1e-5);
}

fn geometry_schlick_ggx(n_dot_x: f32, roughness: f32) -> f32 {
    let r = roughness + 1.0;
    let k = (r * r) / 8.0;
    return n_dot_x / (n_dot_x * (1.0 - k) + k + 1e-5);
}

fn geometry_smith(n_dot_v: f32, n_dot_l: f32, roughness: f32) -> f32 {
    return geometry_schlick_ggx(n_dot_v, roughness) * geometry_schlick_ggx(n_dot_l, roughness);
}

fn fresnel_schlick(cos_theta: f32, f0: vec3f) -> vec3f {
    return f0 + (vec3f(1.0) - f0) * pow(clamp(1.0 - cos_theta, 0.0, 1.0), 5.0);
}

fn shade_light(
    n: vec3f,
    v: vec3f,
    l: vec3f,
    radiance: vec3f,
    albedo: vec3f,
    metallic: f32,
    roughness: f32,
) -> vec3f {
    let h = normalize(v + l);
    let n_dot_l = max(dot(n, l), 0.0);
    let n_dot_v = max(dot(n, v), 0.0);
    let n_dot_h = max(dot(n, h), 0.0);
    let f0 = mix(vec3f(0.04), albedo, metallic);
    let d = distribution_ggx(n_dot_h, roughness);
    let g = geometry_smith(n_dot_v, n_dot_l, roughness);
    let f = fresnel_schlick(max(dot(h, v), 0.0), f0);
    let specular = (d * g * f) / max(4.0 * n_dot_v * n_dot_l, 1e-4);
    let kd = (vec3f(1.0) - f) * (1.0 - metallic);
    return (kd * albedo / PI + specular) * radiance * n_dot_l;
}

@fragment
fn fs_main(
    @location(0) world_pos: vec3f,
    @location(1) normal: vec3f,
    @location(2) uv: vec2f,
    @location(3) tangent: vec3f,
    @location(4) bitangent: vec3f,
) -> @location(0) vec4f {
    let base_sample = textureSample(base_tex, base_samp, uv);
    let albedo = material.base_color.rgb * base_sample.rgb;
    let alpha = material.base_color.a * base_sample.a;
    let metallic = material.metallic;
    let roughness = max(material.roughness, 0.04);

    let v = normalize(frame.camera_pos - world_pos);
    var n: vec3f;
    if (material.has_normal_map > 0.5) {
        let n_map = textureSample(normal_tex, normal_samp, uv).xyz * 2.0 - 1.0;
        let tbn = mat3x3f(normalize(tangent), normalize(bitangent), normalize(normal));
        n = normalize(tbn * n_map);
    } else {
        n = normalize(normal);
    }
    if (material.double_sided > 0.5 && dot(n, v) < 0.0) {
        n = -n;
    }

    var lo = vec3f(0.0);
    let count = i32(frame.light_count);
    for (var i = 0; i < ${MAX_LIGHTS}; i++) {
        if (i >= count) { break; }
        let a = frame.lights[i * 3];
        let b = frame.lights[i * 3 + 1];
        let c = frame.lights[i * 3 + 2];
        let kind = a.w;
        let col = b.xyz;
        let intensity = b.w;
        var l: vec3f;
        var atten = 1.0;
        if (kind < 0.5) {
            l = normalize(-a.xyz);
        } else {
            let to_light = a.xyz - world_pos;
            let dist = length(to_light);
            l = to_light / max(dist, 1e-4);
            let range = max(c.x, 0.001);
            let x = clamp(dist / range, 0.0, 1.0);
            atten = (1.0 - x) * (1.0 - x);
        }
        lo += shade_light(n, v, l, col * intensity * atten, albedo, metallic, roughness);
    }

    // 对齐 Holm ModelPass：无 Reinhard；环境项 = albedo * ambient（无 IBL 时靠灯 + 微环境）
    let ambient = (frame.env_color + vec3f(frame.ambient)) * albedo;
    let color = ambient + lo;
    return vec4f(color, alpha);
}
""".trimIndent()
}
