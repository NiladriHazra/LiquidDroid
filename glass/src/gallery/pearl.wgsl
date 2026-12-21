// Pearl. Two overlapping folds carry the reflection of a wide strip light.
// Work in screen heights, with modest horizontal compression on wide windows.
fn silk_band(v: f32) -> f32 {
    return exp2(-v*v);
}

// A narrow highlight with a softer skirt. Resolve the crest down to one
// physical pixel even as the reflected edge turns toward the viewer.
fn silk_edge(d: f32, width: f32) -> f32 {
    let aa = max(fwidth(d), 0.00001);
    let core = silk_band(d / max(width, aa * 0.72));
    return 0.78*core + 0.22*silk_band(d / (5.*width));
}

@fragment fn fs_main(input: RuneShaderIn) -> @location(0) vec4f {
    let params = u_rune.params[0];
    let night = clamp(params.x, 0., 1.);
    let span = mix(0.46, clamp(params.z, 0.29, 1.45), 0.58);
    let x = (input.uv.x - 0.5)*span + 0.093*params.w;
    let y = input.uv.y;
    let light = mix(vec3f(1.0, 0.991, 0.957), vec3f(0.71, 0.86, 1.0), night);
    let frost = mix(vec3f(0.925, 0.869, 0.831), vec3f(0.287, 0.432, 0.640), night);
    let amber = mix(vec3f(0.905, 0.737, 0.497), vec3f(0.224, 0.413, 0.646), night);
    let bronze = mix(vec3f(0.355, 0.261, 0.218), vec3f(0.076, 0.121, 0.205), night);
    let steel = mix(vec3f(0.332, 0.395, 0.496), vec3f(0.129, 0.253, 0.416), night);
    let ink = mix(vec3f(0.087, 0.079, 0.149), vec3f(0.019, 0.029, 0.073), night);

    // A deep, concave silver return at the lower right. A grazing ray
    // reflects back onto the left wall just before the crease disappears.
    let turn = silk_band((y - 0.883)*6.55);
    let rim = x - 0.228 + 0.274*turn;
    let height = smoothstep(0.35, 0.94, y);
    let satin = mix(bronze, ink, height);
    let left = mix(satin, steel, 0.42*silk_band((rim+0.048)*8.8));
    let right = mix(ink, mix(steel, frost,0.22), 0.14 + 0.71*smoothstep(-0.036, 0.316, rim+0.79*(0.975-y)));
    var rgb = mix(left, right, smoothstep(-0.005, 0.005, rim));
    rgb = mix(rgb, light, silk_edge(rim, 0.0012)*(0.77-0.63*turn));

    // The underside of a long rolled lip, warm in the bowl and cooler
    // where it thins out over the navy field.
    let tail = y - 0.628 + 0.487*x - 0.039*silk_band((x+0.076)*10.7);
    let belly = y - 0.472 + 0.039*silk_band((x+0.138)*9.3)
                          - 0.029*silk_band((x-0.116)*9.9)
                          + 0.061*silk_band((x-0.261)*15.);
    let side = smoothstep(-0.224, 0.265, x);
    let lining = mix(bronze, frost, 0.37 + 0.57*side);
    let underside = mix(lining, light, (0.18+0.32*side)*silk_band((belly-0.073)*11.));
    let tip = silk_band((x-0.117)*8.5);
    rgb *= 1. - 0.16*silk_band((tail-0.021)*30.);
    rgb = mix(rgb, underside, 1.-smoothstep(-0.147, 0.013, tail));
    rgb = mix(rgb, light, silk_edge(tail, 0.00113)*(0.08+0.77*tip));

    // This gently asymmetric curl runs through the Clear pane. Its highlight
    // remains narrow enough to reveal how much each glass surface bends it.
    let spill = silk_band((x - 0.193 + 0.42*belly)*8.15);
    let pocket = silk_band((belly + 0.085)*9.0);
    let wall = mix(mix(bronze, amber, 0.28), bronze, 0.82*pocket);
    let reflected = (0.17 + 0.24*silk_band(belly*20.))*(1.-spill);
    let lower = mix(wall, light, reflected + 0.98*spill);
    rgb = mix(rgb, lower, 1. - smoothstep(-0.0026, 0.0026, belly));
    rgb = mix(rgb, light, silk_edge(belly, 0.00163)*(0.74+0.25*side));
    rgb += frost*(0.108*silk_band((belly-0.009)*59.));

    // A soft shell of champagne rolls over the upper surface. Leave the
    // central hot spot broad so it survives refraction and backdrop blur.
    let fall = y - 0.327 + 0.234*x - 0.035*silk_band((x+0.103)*10.)
                         + 0.124*silk_band((x-0.297)*9.1);
    let arc = x + 0.22 - 0.335*silk_band((y-0.102)*5.62);
    let sweep = silk_band((arc+0.082)*8.3);
    let crown = silk_band((arc-0.166)*9.6);
    let top = mix(bronze, amber, 0.20+0.67*silk_band((x+0.20)*6.));
    var shell = mix(top, light, 0.035+0.92*sweep);
    shell = mix(shell, frost, 0.92*crown);
    shell = mix(shell, light, 0.49*silk_band((fall+0.032)*21.));
    let seam = 1. - smoothstep(-0.002, 0.002, fall);
    rgb *= 1. - 0.27*silk_band((fall-0.015)*26.);
    rgb = mix(rgb, shell, seam);
    rgb = mix(rgb, light, silk_edge(fall, 0.00145)*(0.35+0.61*sweep));
    rgb = mix(rgb, frost, (1.-night)*0.33*silk_band((y-0.043)*13.));
    rgb *= 1. - night*(0.59*silk_band((y-0.04)*11.) + 0.26*silk_band((y-0.458)*15.));

    // Static sub-code-value dither on long gradients.
    let cell = floor(input.uv / max(fwidth(input.uv), vec2f(0.00001)));
    let stipple = fract(dot(cell, vec2f(0.75487767, 0.56984029))) - 0.5;
    return rune_from_srgb(vec4f(clamp(rgb+vec3f(stipple/180.), vec3f(0.), vec3f(1.)), 1.));
}
