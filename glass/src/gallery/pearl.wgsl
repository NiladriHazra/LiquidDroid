// Pearl. Distances are in screen heights. All four folds share a moving
// light source. A rim has a fine crest and a separate, broader reflection.
fn sheen(x: f32) -> f32 {
    return exp2(-x*x);
}

fn hem(dst: vec3f, src: vec3f, dist: f32, glint: vec3f, intensity: f32) -> vec3f {
    let pixel = max(length(vec2f(dpdx(dist),dpdy(dist))), 0.0001);
    let w = max(0.00102*max(1.,pixel*2020.),pixel*0.62);
    let crest = 0.86*sheen(dist/w) + 0.14*sheen(dist/(2.35*w));
    let color = mix(dst, src, 1.-smoothstep(-w,w,dist));
    return mix(color,glint,intensity*crest);
}

@fragment fn fs_main(input: RuneShaderIn) -> @location(0) vec4f {
    let params = u_rune.params[0];
    let night = clamp(params.x,0.,1.);
    let span = mix(0.46,clamp(params.z,0.29,1.45),0.58);
    let x = (input.uv.x-0.5)*span + 0.23 + 0.093*params.w;
    let y = input.uv.y;
    let pearl = mix(vec3f(1.,0.986,0.95),vec3f(0.68,0.74,1.),night);
    let shell = mix(vec3f(0.926,0.89,0.845),vec3f(0.29,0.31,0.493),night);
    let honey = mix(vec3f(0.881,0.703,0.444),vec3f(0.237,0.211,0.339),night);
    let umber = mix(vec3f(0.322,0.205,0.152),vec3f(0.070,0.067,0.122),night);
    let smoke = mix(vec3f(0.422,0.324,0.344),vec3f(0.135,0.137,0.244),night);
    let steel = mix(vec3f(0.359,0.418,0.523),vec3f(0.256,0.305,0.482),night);
    let ink = mix(vec3f(0.088,0.084,0.143),vec3f(0.014,0.019,0.052),night);

    // A bowl of cool blue light below the folds.
    let curl = x-0.477 + 0.256*sheen((y-0.895)*4.92);
    let cool = mix(ink,steel,0.19+0.80*smoothstep(-0.024,0.174,curl));
    let bounce = sheen((y-0.722)*4.6) * smoothstep(-0.038,0.135,curl);
    var rgb = mix(cool,mix(pearl,shell,night),bounce*(0.98-0.58*night));
    let ret = sheen((curl+0.035)*7.94)*(1.-0.62*smoothstep(.675,.944,y));
    var shadow = mix(ink,smoke,0.23*sheen((y-0.67)*6.));
    shadow = mix(shadow,mix(steel,shell,0.715),ret*(0.97-0.485*night));
    let upper = 1.-smoothstep(0.493,0.919,y);
    rgb = hem(rgb,shadow,curl,pearl,0.19+0.76*upper);

    // A pair of counter-turning silk fans. Light pools on the far
    // side of the first fan and deepens under the shadow of its neighbor.
    let fan = x-0.466+0.472*smoothstep(0.443,0.829,y)+0.015*sheen((y-0.674)*17.);
    let high = 1.-smoothstep(0.483,0.834,y);
    let base = mix(ink,smoke,0.12+0.88*high);
    let warmth = mix(vec3f(0.779,0.637,0.494),vec3f(0.20,0.215,0.348),night);
    var silk = mix(base,warmth,high*sheen((y-0.412)*4.9));
    silk = mix(silk,shell,(0.99-0.54*night)*smoothstep(-0.04,0.516,x)*high);
    rgb = hem(rgb,silk,fan,pearl,0.21+0.79*high);
    let lip = y-0.501+0.064*sheen((x-0.073)*8.4)+0.117*sheen((x-0.509)*21.);
    let gap = x-0.456+0.472*smoothstep(0.098,0.481,y)-0.017*sheen((y+0.022)*11.);
    let bowl = mix(umber,smoke,0.26*sheen((lip+0.131)*11.));
    let gleam = smoothstep(0.014,0.446,gap+0.6*lip);
    var shade = mix(bowl,shell,0.06+0.94*gleam);
    shade = mix(shade,honey,0.29*sheen(x*4.8)*sheen(lip*14.)*(1.-night));
    rgb *= 1.-(0.20+0.28*night)*sheen((lip-0.010)*34.);
    rgb = hem(rgb,shade,lip,pearl,0.62+0.37*sheen((x-0.32)*4.5));

    // The champagne ribbon casts an amber reflection across the inner
    // surface. A second grazing line gives its rolled edge a little depth.
    let arc = x - 0.246*sheen((y-0.088)*5.16) + 0.079*sheen((y+0.029)*23.) + 0.024*smoothstep(0.235,0.552,y);
    let rim = gap - 0.047*sheen((y-0.246)*12.2);
    let hit = sheen((rim+0.026)*11.2);
    var inner = mix(mix(umber,shell,0.065),honey,(0.78-0.65*night)*sheen((y-0.359)*9.6));
    inner = mix(inner,shell,hit*(1.-0.29*night));
    inner *= 1.-0.17*sheen((arc-0.021)*14.);
    rgb *= 1.-0.18*sheen((rim-0.028)*17.);
    rgb = hem(rgb,inner,rim,pearl,0.86);

    let broad = sheen((arc+0.029)*10.28)*(0.83+0.17*smoothstep(0.,0.264,x));
    let flank = 0.26+0.62*smoothstep(0.079,0.242,y);
    var front = mix(umber,honey,flank);
    front = mix(front,shell,broad*(0.93-0.28*night));
    let crown = sheen((y+0.036)*12.);
    front = mix(front,mix(shell,ink,night),crown*0.22);
    front = mix(front,pearl,0.17*sheen((arc+0.02)*37.));
    front *= 1.-(0.33+0.11*night)*sheen(arc*139.);
    front = mix(front,pearl,0.74*sheen((arc+0.009)*768.));
    rgb = hem(rgb,front,arc,pearl,0.42);

    let cell = floor(input.uv / max(fwidth(input.uv),vec2f(0.00001)));
    let noise = fract(52.982*fract(dot(cell,vec2f(0.06711,0.00584))))-0.5;
    return rune_from_srgb(vec4f(clamp(rgb+vec3f(noise/102.),vec3f(0.),vec3f(1.)),1.));
}
