// Translucent blue glass satin ribbon on cool ice — LiquidDroid gallery backdrop.
fn pal(a: vec3f, b: vec3f, c: vec3f, t1: f32, t2: f32) -> vec3f { return mix(mix(a, b, t1), c, t2); }
fn fold(bg: vec3f, d: f32, g: f32, body: vec3f, deep: vec3f, rim_c: vec3f, a: f32, dk: f32, calm: f32) -> vec3f {
    let aa = max(fwidth(d), 0.0012);
    let m = smoothstep(-aa, aa, d);
    let ao = exp(-max(-d, 0.0) * 26.0) * (1.0 - m) * calm;
    let base = bg * mix(1.0, mix(0.87, 0.56, dk), ao);
    let b = (d - 0.085) * 9.0;
    let fill = mix(deep, body, 0.26 + 0.74 * exp(-max(d, 0.0) * 5.2)) + (rim_c - body) * (0.18 * exp(-b * b) * (0.35 + 0.65 * g));
    let e = exp(-select(d, -d * 1.65, d < 0.0) * 24.0);
    let e2 = e * e;
    let rim = (0.76 * e2 * e2 + 0.22 * e) * (0.28 + 0.72 * g) * calm;
    return mix(mix(base, fill, m * a), rim_c, clamp(rim, 0.0, 0.94));
}
@fragment fn fs_main(input: RuneShaderIn) -> @location(0) vec4f {
    let p = u_rune.params[0];
    let uv = input.uv + vec2f(0.12*u_rune.params[0].w,0.);
    let dk = clamp(p.x, 0.0, 1.0);
    let t1 = clamp(p.y, 0.0, 1.0);
    let t2 = clamp(p.y - 1.0, 0.0, 1.0);
    let s = (uv.x - 0.5) * mix(1.0, clamp(p.z, 0.45, 2.2), 0.35);
    let y = uv.y;
    let ice_hi = mix(pal(vec3f(0.92, 0.96, 1.00), vec3f(0.89, 0.97, 0.98), vec3f(0.90, 0.91, 0.99), t1, t2),
                     pal(vec3f(0.04, 0.08, 0.16), vec3f(0.03, 0.10, 0.15), vec3f(0.06, 0.05, 0.16), t1, t2), dk);
    let ice_lo = mix(pal(vec3f(0.75, 0.87, 0.98), vec3f(0.68, 0.89, 0.95), vec3f(0.73, 0.78, 0.95), t1, t2),
                     pal(vec3f(0.07, 0.18, 0.36), vec3f(0.05, 0.22, 0.32), vec3f(0.12, 0.10, 0.31), t1, t2), dk);
    let glass = mix(pal(vec3f(0.18, 0.50, 0.93), vec3f(0.08, 0.57, 0.83), vec3f(0.28, 0.38, 0.88), t1, t2),
                    pal(vec3f(0.10, 0.32, 0.74), vec3f(0.05, 0.38, 0.60), vec3f(0.18, 0.22, 0.64), t1, t2), dk);
    let accent = pal(vec3f(0.05, 0.70, 1.00), vec3f(0.03, 0.84, 0.82), vec3f(0.62, 0.34, 0.98), t1, t2) * mix(1.0, 0.86, dk);
    let deep = glass * mix(vec3f(0.46, 0.60, 0.84), vec3f(0.30, 0.42, 0.68), dk);
    let rim_c = mix(mix(vec3f(0.97, 0.99, 1.00), vec3f(0.84, 0.95, 1.00), dk), accent, 0.16);
    let sheen = exp(-3.2 * (s + 0.18) * (s + 0.18) - 2.6 * (y - 0.12) * (y - 0.12));
    var c = mix(ice_hi, ice_lo, smoothstep(-0.15, 1.05, y + 0.26 * s)) + mix(vec3f(0.04, 0.05, 0.06), vec3f(0.02, 0.05, 0.10), dk) * sheen;
    let tilt = s / (1.0 + 0.8 * s * s);
    let calm = smoothstep(0.16, 0.28, y);
    let g1 = exp(-2.4 * (s - 0.18) * (s - 0.18));
    let g2 = exp(-2.8 * (s + 0.28) * (s + 0.28));
    let g3 = exp(-2.1 * (s - 0.34) * (s - 0.34));
    let d1 = y - (0.59 - 0.27 * g1 - 0.10 * tilt);
    let d2 = y - (0.65 - 0.24 * g2 + 0.14 * tilt);
    let d3 = y - (0.87 - 0.29 * g3 - 0.09 * tilt);
    c = fold(c, d1, g1, mix(glass, ice_lo, 0.35), mix(deep, glass, 0.35), rim_c, 0.74, dk, calm);
    let b2 = (d2 - 0.052) * 16.5;
    let band = exp(-b2 * b2) * (0.45 + 0.55 * smoothstep(-0.55, 0.35, s));
    c = fold(c, d2, g2, mix(glass, accent, 0.78 * band), deep, rim_c, 0.86, dk, calm);
    c = fold(c, d3, g3, mix(glass, ice_lo, 0.22), deep * 0.82, rim_c, 0.72, dk, calm);
    let px = floor(uv / max(fwidth(uv), vec2f(1e-5)));
    let dither = fract(52.9829189 * fract(dot(px, vec2f(0.06711056, 0.00583715)))) - 0.5;
    return rune_from_srgb(vec4f(clamp(c + vec3f(dither * 0.006), vec3f(0.0), vec3f(1.0)), 1.0));
}
