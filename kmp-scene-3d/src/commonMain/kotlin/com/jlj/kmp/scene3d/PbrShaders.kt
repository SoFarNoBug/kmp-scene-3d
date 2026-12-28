package com.jlj.kmp.scene3d

/**
 * Simple metallic-roughness WGSL (directional + ambient + Environment color boost).
 * Bindings: group0 = frame, group1 = model, group2 = material.
 */
object PbrShaders {
    val VERTEX_WGSL: String = """
struct Frame {
    view_proj: mat4x4f,
    camera_pos: vec3f,
    _pad0: f32,
    light_dir: vec3f,
    light_intensity: f32,
    light_color: vec3f,
    ambient: f32,
    env_color: vec3f,
    _pad1: f32,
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
};

@vertex
fn vs_main(
    @location(0) position: vec3f,
    @location(1) normal: vec3f,
    @location(2) uv: vec2f,
) -> VOut {
    var o: VOut;
    let world = model.model * vec4f(position, 1.0);
    o.world_pos = world.xyz;
    o.normal = normalize((model.normal_mat * vec4f(normal, 0.0)).xyz);
    o.uv = uv;
    o.position = frame.view_proj * world;
    return o;
}
""".trimIndent()

    val FRAGMENT_WGSL: String = """
struct Frame {
    view_proj: mat4x4f,
    camera_pos: vec3f,
    _pad0: f32,
    light_dir: vec3f,
    light_intensity: f32,
    light_color: vec3f,
    ambient: f32,
    env_color: vec3f,
    _pad1: f32,
};
struct Material {
    base_color: vec4f,
    metallic: f32,
    roughness: f32,
    _pad: vec2f,
};
@group(0) @binding(0) var<uniform> frame: Frame;
@group(2) @binding(0) var<uniform> material: Material;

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

@fragment
fn fs_main(
    @location(0) world_pos: vec3f,
    @location(1) normal: vec3f,
    @location(2) uv: vec2f,
) -> @location(0) vec4f {
    let n = normalize(normal);
    let v = normalize(frame.camera_pos - world_pos);
    // light_dir = travel direction; L points toward the light
    let l = normalize(-frame.light_dir);
    let h = normalize(v + l);
    let n_dot_l = max(dot(n, l), 0.0);
    let n_dot_v = max(dot(n, v), 0.0);
    let n_dot_h = max(dot(n, h), 0.0);
    let albedo = material.base_color.rgb;
    let metallic = material.metallic;
    let roughness = max(material.roughness, 0.04);
    let f0 = mix(vec3f(0.04), albedo, metallic);
    let d = distribution_ggx(n_dot_h, roughness);
    let g = geometry_smith(n_dot_v, n_dot_l, roughness);
    let f = fresnel_schlick(max(dot(h, v), 0.0), f0);
    let specular = (d * g * f) / max(4.0 * n_dot_v * n_dot_l, 1e-4);
    let kd = (vec3f(1.0) - f) * (1.0 - metallic);
    let radiance = frame.light_color * frame.light_intensity;
    let lo = (kd * albedo / PI + specular) * radiance * n_dot_l;
    let ambient = (frame.env_color + vec3f(frame.ambient)) * albedo;
    var color = ambient + lo;
    // mild tone map for presentability
    color = color / (color + vec3f(1.0));
    return vec4f(color, material.base_color.a);
}
""".trimIndent()
}
