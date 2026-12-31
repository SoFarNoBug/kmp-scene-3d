package com.jlj.kmp.scene3d

/**
 * @CreateDate: 2026/12/29
 * @Author: sofarnobug
 * @Description: PBR WGSL（ADR 0006/0007）：TBN、前向灯、CSM/点/聚光影、IBL cube、蒙皮。
 * group(0)=Frame+Shadow+IBL；group(1)=Model+Joints；group(2)=Material 贴图。
 */
object PbrShaders {
    const val MAX_LIGHTS: Int = 32
    const val MAX_SHADOW_CASCADES: Int = ShadowCascades.MAX_CASCADES
    const val MAX_JOINTS: Int = Skin.MAX_JOINTS
    /** 本波上限：1 盏聚光 2D 影 + 1 盏点光 cube 影。 */
    const val MAX_SPOT_SHADOWS: Int = 1
    const val MAX_POINT_SHADOWS: Int = 1

    private val JOINTS_DECL: String = """
struct Joints { mats: array<mat4x4f, $MAX_JOINTS>, };
@group(1) @binding(1) var<uniform> joints: Joints;
""".trimIndent()

    private val MODEL_DECL: String = """
struct Model {
    model: mat4x4f,
    normal_mat: mat4x4f,
};
@group(1) @binding(0) var<uniform> model: Model;
""".trimIndent()

    val VERTEX_WGSL: String = """
struct Frame {
    view_proj: mat4x4f,
    camera_pos: vec3f,
    ambient: f32,
    env_color: vec3f,
    light_count: f32,
    lights: array<vec4f, ${MAX_LIGHTS * 3}>,
};
@group(0) @binding(0) var<uniform> frame: Frame;
$MODEL_DECL
$JOINTS_DECL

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

    val VERTEX_SKINNED_WGSL: String = """
struct Frame {
    view_proj: mat4x4f,
    camera_pos: vec3f,
    ambient: f32,
    env_color: vec3f,
    light_count: f32,
    lights: array<vec4f, ${MAX_LIGHTS * 3}>,
};
@group(0) @binding(0) var<uniform> frame: Frame;
$MODEL_DECL
$JOINTS_DECL

struct VOut {
    @builtin(position) position: vec4f,
    @location(0) world_pos: vec3f,
    @location(1) normal: vec3f,
    @location(2) uv: vec2f,
    @location(3) tangent: vec3f,
    @location(4) bitangent: vec3f,
};

fn skin_mat(j: vec4f, w: vec4f) -> mat4x4f {
    let i0 = i32(j.x);
    let i1 = i32(j.y);
    let i2 = i32(j.z);
    let i3 = i32(j.w);
    return joints.mats[i0] * w.x + joints.mats[i1] * w.y + joints.mats[i2] * w.z + joints.mats[i3] * w.w;
}

@vertex
fn vs_main(
    @location(0) position: vec3f,
    @location(1) normal: vec3f,
    @location(2) uv: vec2f,
    @location(3) tangent: vec4f,
    @location(4) joint_ids: vec4f,
    @location(5) weights: vec4f,
) -> VOut {
    var o: VOut;
    let sm = skin_mat(joint_ids, weights);
    let local = sm * vec4f(position, 1.0);
    let world = model.model * local;
    o.world_pos = world.xyz;
    let n4 = model.normal_mat * (sm * vec4f(normal, 0.0));
    let t4 = model.normal_mat * (sm * vec4f(tangent.xyz, 0.0));
    let n = normalize(n4.xyz);
    let t = normalize(t4.xyz);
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
struct Shadow {
    cascade_count: f32,
    pcf_radius: f32,
    depth_bias: f32,
    enabled: f32,
    light_vp: array<mat4x4f, $MAX_SHADOW_CASCADES>,
    splits: vec4f,
    // xy = spotEnabled/pointEnabled flags; zw unused
    flags: vec4f,
    spot_vp: mat4x4f,
    point_near_far: vec4f,
};
struct Material {
    base_color: vec4f,
    metallic: f32,
    roughness: f32,
    has_normal_map: f32,
    double_sided: f32,
    has_mr_map: f32,
    has_ao_map: f32,
    has_emissive_map: f32,
    alpha_mode: f32,
    alpha_cutoff: f32,
    emissive0: f32,
    emissive1: f32,
    emissive2: f32,
};
@group(0) @binding(0) var<uniform> frame: Frame;
@group(0) @binding(1) var<uniform> shadow: Shadow;
@group(0) @binding(2) var shadow_map: texture_depth_2d_array;
@group(0) @binding(3) var shadow_samp: sampler_comparison;
@group(0) @binding(4) var env_cube: texture_cube<f32>;
@group(0) @binding(5) var env_samp: sampler;
@group(0) @binding(6) var spot_shadow_map: texture_depth_2d;
@group(0) @binding(7) var spot_shadow_samp: sampler_comparison;
@group(0) @binding(8) var point_shadow_map: texture_depth_cube;
@group(0) @binding(9) var point_shadow_samp: sampler_comparison;
@group(2) @binding(0) var<uniform> material: Material;
@group(2) @binding(1) var base_tex: texture_2d<f32>;
@group(2) @binding(2) var base_samp: sampler;
@group(2) @binding(3) var normal_tex: texture_2d<f32>;
@group(2) @binding(4) var normal_samp: sampler;
@group(2) @binding(5) var mr_tex: texture_2d<f32>;
@group(2) @binding(6) var mr_samp: sampler;
@group(2) @binding(7) var ao_tex: texture_2d<f32>;
@group(2) @binding(8) var ao_samp: sampler;
@group(2) @binding(9) var emi_tex: texture_2d<f32>;
@group(2) @binding(10) var emi_samp: sampler;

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

fn pick_cascade(view_z: f32) -> i32 {
    let c = i32(shadow.cascade_count);
    if (view_z < shadow.splits.x) { return 0; }
    if (c > 1 && view_z < shadow.splits.y) { return 1; }
    if (c > 2 && view_z < shadow.splits.z) { return 2; }
    return max(c - 1, 0);
}

fn sample_dir_shadow(world_pos: vec3f, view_z: f32) -> f32 {
    // textureSampleCompare 须在 uniform 控制流中调用；array index 亦须 uniform。
    // 故：UBO 门控可早退；片元相关 UV/cascade 用 select，并对每层 cascade 用循环索引采样。
    if (shadow.enabled < 0.5) { return 1.0; }
    let cascade = pick_cascade(view_z);
    let dims = textureDimensions(shadow_map);
    let texel = vec2f(1.0 / f32(dims.x), 1.0 / f32(dims.y));
    let radius = max(shadow.pcf_radius, 0.0);
    let max_c = i32(shadow.cascade_count);
    var result = 1.0;
    for (var c = 0; c < ${MAX_SHADOW_CASCADES}; c++) {
        if (c >= max_c) { break; }
        let lp = shadow.light_vp[c] * vec4f(world_pos, 1.0);
        let ndc = lp.xyz / max(lp.w, 1e-5);
        let uv = vec2f(ndc.x * 0.5 + 0.5, 1.0 - (ndc.y * 0.5 + 0.5));
        let inside = uv.x >= 0.0 && uv.x <= 1.0 && uv.y >= 0.0 && uv.y <= 1.0 &&
            ndc.z >= 0.0 && ndc.z <= 1.0;
        let z = ndc.z - shadow.depth_bias;
        var sum = 0.0;
        var count = 0.0;
        for (var dy = -1; dy <= 1; dy++) {
            for (var dx = -1; dx <= 1; dx++) {
                let o = vec2f(f32(dx), f32(dy)) * texel * radius;
                sum += textureSampleCompare(shadow_map, shadow_samp, uv + o, c, z);
                count += 1.0;
            }
        }
        let s = select(1.0, sum / max(count, 1.0), inside);
        result = select(result, s, c == cascade);
    }
    return result;
}

fn sample_spot_shadow(world_pos: vec3f) -> f32 {
    if (shadow.flags.x < 0.5) { return 1.0; }
    let lp = shadow.spot_vp * vec4f(world_pos, 1.0);
    let ndc = lp.xyz / max(lp.w, 1e-5);
    let uv = vec2f(ndc.x * 0.5 + 0.5, 1.0 - (ndc.y * 0.5 + 0.5));
    let inside = uv.x >= 0.0 && uv.x <= 1.0 && uv.y >= 0.0 && uv.y <= 1.0 &&
        ndc.z >= 0.0 && ndc.z <= 1.0;
    let z = ndc.z - shadow.depth_bias;
    let s = textureSampleCompare(spot_shadow_map, spot_shadow_samp, uv, z);
    return select(1.0, s, inside);
}

fn sample_point_shadow(world_pos: vec3f, light_pos: vec3f) -> f32 {
    if (shadow.flags.y < 0.5) { return 1.0; }
    let to_frag = world_pos - light_pos;
    let dist = length(to_frag);
    let near = max(shadow.point_near_far.x, 0.01);
    let far = max(shadow.point_near_far.y, near + 0.01);
    // 线性深度 → [0,1]（与 cube 深度 pass 一致）
    let z = (dist - near) / (far - near) - shadow.depth_bias;
    return textureSampleCompare(point_shadow_map, point_shadow_samp, normalize(to_frag), z);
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
    if (material.alpha_mode > 0.5 && material.alpha_mode < 1.5) {
        if (alpha < material.alpha_cutoff) { discard; }
    }

    var metallic = material.metallic;
    var roughness = max(material.roughness, 0.04);
    if (material.has_mr_map > 0.5) {
        let mr = textureSample(mr_tex, mr_samp, uv);
        roughness = max(roughness * mr.g, 0.04);
        metallic = metallic * mr.b;
    }
    var ao = 1.0;
    if (material.has_ao_map > 0.5) {
        ao = textureSample(ao_tex, ao_samp, uv).r;
    }
    var emissive = vec3f(material.emissive0, material.emissive1, material.emissive2);
    if (material.has_emissive_map > 0.5) {
        emissive = emissive * textureSample(emi_tex, emi_samp, uv).rgb;
    }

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

    let view_z = length(frame.camera_pos - world_pos);
    let dir_shadow = sample_dir_shadow(world_pos, view_z);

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
        var shadow_vis = 1.0;
        if (kind < 0.5) {
            l = normalize(-a.xyz);
            shadow_vis = dir_shadow;
        } else if (kind < 1.5) {
            let to_light = a.xyz - world_pos;
            let dist = length(to_light);
            l = to_light / max(dist, 1e-4);
            let range = max(c.x, 0.001);
            let x = clamp(dist / range, 0.0, 1.0);
            atten = (1.0 - x) * (1.0 - x);
            if (c.y > 0.5) {
                shadow_vis = sample_point_shadow(world_pos, a.xyz);
            }
        } else {
            // kind: 2=聚光；≥2.5=带影聚光（保留 c.xyz=锥轴）
            let to_light = a.xyz - world_pos;
            let dist = length(to_light);
            l = to_light / max(dist, 1e-4);
            let range = max(c.w, 0.001);
            let x = clamp(dist / range, 0.0, 1.0);
            atten = (1.0 - x) * (1.0 - x);
            let spot_dir = normalize(c.xyz);
            let cos_outer = 0.40;
            let cos_inner = 0.70;
            let cd = dot(-l, spot_dir);
            let spot = smoothstep(cos_outer, cos_inner, cd);
            atten = atten * spot;
            if (kind > 2.5) {
                shadow_vis = sample_spot_shadow(world_pos);
            }
        }
        let rad = col * intensity * atten * shadow_vis;
        lo += shade_light(n, v, l, rad, albedo, metallic, roughness);
    }

    // IBL：漫反射用 irradiance（env_color）；镜面用 cube 反射采样
    let r = reflect(-v, n);
    let mip = roughness * 4.0;
    let spec_ibl = textureSampleLevel(env_cube, env_samp, r, mip).rgb * frame.env_color;
    let f0 = mix(vec3f(0.04), albedo, metallic);
    let n_dot_v = max(dot(n, v), 0.0);
    let fresnel = fresnel_schlick(n_dot_v, f0);
    let kd = (vec3f(1.0) - fresnel) * (1.0 - metallic);
    let ambient = (kd * frame.env_color * albedo + fresnel * spec_ibl) * ao + vec3f(frame.ambient) * albedo * ao;
    let color = ambient + lo + emissive;
    return vec4f(color, alpha);
}
""".trimIndent()

    /**
     * GLES Present 安全片元：不声明 / 不采样 depth-compare 与 env cube。
     * Mali/ANGLE 上 `textureSampleCompare` + `textureSampleLevel(cube)` 常导致直射光与 IBL 全灭，只剩 ambient 标量。
     * 绑定组 layout 仍可含 shadow/IBL 槽（未使用条目合法）；此处只用 frame UBO + material。
     */
    val FRAGMENT_WGSL_GL_SAFE: String = """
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
    has_normal_map: f32,
    double_sided: f32,
    has_mr_map: f32,
    has_ao_map: f32,
    has_emissive_map: f32,
    alpha_mode: f32,
    alpha_cutoff: f32,
    emissive0: f32,
    emissive1: f32,
    emissive2: f32,
};
@group(0) @binding(0) var<uniform> frame: Frame;
@group(2) @binding(0) var<uniform> material: Material;
@group(2) @binding(1) var base_tex: texture_2d<f32>;
@group(2) @binding(2) var base_samp: sampler;
@group(2) @binding(3) var normal_tex: texture_2d<f32>;
@group(2) @binding(4) var normal_samp: sampler;
@group(2) @binding(5) var mr_tex: texture_2d<f32>;
@group(2) @binding(6) var mr_samp: sampler;
@group(2) @binding(7) var ao_tex: texture_2d<f32>;
@group(2) @binding(8) var ao_samp: sampler;
@group(2) @binding(9) var emi_tex: texture_2d<f32>;
@group(2) @binding(10) var emi_samp: sampler;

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
    if (material.alpha_mode > 0.5 && material.alpha_mode < 1.5) {
        if (alpha < material.alpha_cutoff) { discard; }
    }

    var metallic = material.metallic;
    var roughness = max(material.roughness, 0.04);
    if (material.has_mr_map > 0.5) {
        let mr = textureSample(mr_tex, mr_samp, uv);
        roughness = max(roughness * mr.g, 0.04);
        metallic = metallic * mr.b;
    }
    var ao = 1.0;
    if (material.has_ao_map > 0.5) {
        ao = textureSample(ao_tex, ao_samp, uv).r;
    }
    var emissive = vec3f(material.emissive0, material.emissive1, material.emissive2);
    if (material.has_emissive_map > 0.5) {
        emissive = emissive * textureSample(emi_tex, emi_samp, uv).rgb;
    }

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
        } else if (kind < 1.5) {
            let to_light = a.xyz - world_pos;
            let dist = length(to_light);
            l = to_light / max(dist, 1e-4);
            let range = max(c.x, 0.001);
            let x = clamp(dist / range, 0.0, 1.0);
            atten = (1.0 - x) * (1.0 - x);
        } else {
            let to_light = a.xyz - world_pos;
            let dist = length(to_light);
            l = to_light / max(dist, 1e-4);
            let range = max(c.w, 0.001);
            let x = clamp(dist / range, 0.0, 1.0);
            atten = (1.0 - x) * (1.0 - x);
            let spot_dir = normalize(c.xyz);
            let cos_outer = 0.40;
            let cos_inner = 0.70;
            let cd = dot(-l, spot_dir);
            let spot = smoothstep(cos_outer, cos_inner, cd);
            atten = atten * spot;
        }
        let rad = col * intensity * atten;
        lo += shade_light(n, v, l, rad, albedo, metallic, roughness);
    }

    // 无 cube：镜面 IBL 退回 env_color（irradiance / 纯色），保证金属在 GLES 上仍可见。
    let spec_ibl = frame.env_color;
    let f0 = mix(vec3f(0.04), albedo, metallic);
    let n_dot_v = max(dot(n, v), 0.0);
    let fresnel = fresnel_schlick(n_dot_v, f0);
    let kd = (vec3f(1.0) - fresnel) * (1.0 - metallic);
    let ambient = (kd * frame.env_color * albedo + fresnel * spec_ibl) * ao + vec3f(frame.ambient) * albedo * ao;
    let color = ambient + lo + emissive;
    return vec4f(color, alpha);
}
""".trimIndent()

    /** 深度-only 阴影 pass：仅 position；group0=light VP，group1=model+joints。 */
    val SHADOW_VERTEX_WGSL: String = """
struct LightVp { light_vp: mat4x4f, };
$MODEL_DECL
$JOINTS_DECL
@group(0) @binding(0) var<uniform> light: LightVp;
@vertex
fn vs_main(@location(0) position: vec3f) -> @builtin(position) vec4f {
    let world = model.model * vec4f(position, 1.0);
    return light.light_vp * world;
}
""".trimIndent()

    val SHADOW_VERTEX_SKINNED_WGSL: String = """
struct LightVp { light_vp: mat4x4f, };
$MODEL_DECL
$JOINTS_DECL
@group(0) @binding(0) var<uniform> light: LightVp;
fn skin_mat(j: vec4f, w: vec4f) -> mat4x4f {
    let i0 = i32(j.x);
    let i1 = i32(j.y);
    let i2 = i32(j.z);
    let i3 = i32(j.w);
    return joints.mats[i0] * w.x + joints.mats[i1] * w.y + joints.mats[i2] * w.z + joints.mats[i3] * w.w;
}
@vertex
fn vs_main(
    @location(0) position: vec3f,
    @location(1) normal: vec3f,
    @location(2) uv: vec2f,
    @location(3) tangent: vec4f,
    @location(4) joint_ids: vec4f,
    @location(5) weights: vec4f,
) -> @builtin(position) vec4f {
    let sm = skin_mat(joint_ids, weights);
    let local = sm * vec4f(position, 1.0);
    let world = model.model * local;
    return light.light_vp * world;
}
""".trimIndent()

    /** 点光 cube 深度：输出线性深度到 dummy color（depth attachment 仍写）。 */
    val POINT_SHADOW_VERTEX_WGSL: String = """
struct LightVp { light_vp: mat4x4f, light_pos_near_far: vec4f, };
$MODEL_DECL
$JOINTS_DECL
@group(0) @binding(0) var<uniform> light: LightVp;
struct VOut {
    @builtin(position) position: vec4f,
    @location(0) world_pos: vec3f,
};
@vertex
fn vs_main(@location(0) position: vec3f) -> VOut {
    var o: VOut;
    let world = model.model * vec4f(position, 1.0);
    o.world_pos = world.xyz;
    o.position = light.light_vp * world;
    return o;
}
""".trimIndent()

    val POINT_SHADOW_FRAGMENT_WGSL: String = """
struct LightVp { light_vp: mat4x4f, light_pos_near_far: vec4f, };
@group(0) @binding(0) var<uniform> light: LightVp;
@fragment
fn fs_main(@location(0) world_pos: vec3f) -> @location(0) vec4f {
    let dist = length(world_pos - light.light_pos_near_far.xyz);
    let near = max(light.light_pos_near_far.w, 0.01);
    // far 塞在 light_vp 未用；用常量远平面近似（CPU 写入 near，far 在 .w 高 16bit 不划算）
    // 简化：depth 附件由光栅写；此处返回占位
    return vec4f(dist / 50.0, 0.0, 0.0, 1.0);
}
""".trimIndent()

    val SHADOW_FRAGMENT_WGSL: String = """
@fragment
fn fs_main() -> @location(0) vec4f {
    return vec4f(0.0);
}
""".trimIndent()
}
