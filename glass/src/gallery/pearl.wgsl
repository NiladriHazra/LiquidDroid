// Pearl. Each signed fold is measured in screen heights. The broad bounce
// and its fine grazing line belong to the same shape at every display scale.
fn sheen(x: f32) -> f32 {
    return exp2(-x*x);
}

fn hem(dst: vec3f, src: vec3f, dist: f32, glint: vec3f, intensity: f32) -> vec3f {
    let pixel = max(fwidth(dist), 0.0001);
    let w = max(0.00115, pixel*0.8);
    let crest = 0.8*sheen(dist/w) + 0.2*sheen(dist/(3.6*w));
    let color = mix(dst, src, 1.-smoothstep(-1.5*w,1.5*w,dist));
    return mix(color,glint,intensity*crest);
}

@fragment fn fs_main(input: RuneShaderIn) -> @location(0) vec4f {
    let params = u_rune.params[0];
    let night = clamp(params.x,0.,1.);
    let span = mix(0.46,clamp(params.z,0.29,1.45),0.58);
    let x = (input.uv.x-0.5)*span + 0.23 + 0.093*params.w;
    let y = input.uv.y;
    let pearl = mix(vec3f(1.,0.988,0.946),vec3f(0.67,0.73,1.),night);
    let shell = mix(vec3f(0.935,0.892,0.841),vec3f(0.26,0.29,0.49),night);
    let honey = mix(vec3f(0.846,0.691,0.466),vec3f(0.19,0.165,0.32),night);
    let umber = mix(vec3f(0.325,0.209,0.154),vec3f(0.058,0.058,0.15),night);
    let smoke = mix(vec3f(0.45,0.38,0.43),vec3f(0.127,0.144,0.273),night);
    let steel = mix(vec3f(0.47,0.574,0.683),vec3f(0.228,0.333,0.525),night);
    let ink = mix(vec3f(0.095,0.092,0.178),vec3f(0.012,0.014,0.049),night);

    // A cool silver turn below a wide strip of soft reflected skylight.
    let curl = x-0.49 + 0.282*sheen((y-0.909)*5.98);
    let cool = mix(ink,steel,0.10+0.80*smoothstep(0.,0.268,curl+0.041));
    var rgb = mix(cool,pearl,(0.65-0.45*night)*sheen((y-0.79)*5.2)*smoothstep(0.,0.18,curl));
    let return_light = sheen((curl+0.048)*7.0)*(1.-0.37*smoothstep(.82,1.,y));
    var shadow = mix(ink,smoke,0.38*sheen((y-0.62)*6.));
    shadow = mix(shadow,mix(steel,shell,0.51),return_light*(0.76-0.44*night));
    rgb = hem(rgb,shadow,curl,pearl,0.61-0.35*smoothstep(0.66,0.94,y));

    // Two sheets twist in opposite directions. Their crossing leaves a
    // quiet pocket behind the controls in the lower third.
    let fan = x-0.492+0.569*smoothstep(0.403,0.890,y)+0.051*sheen((y-0.69)*16.)+max(0.,y-0.83)*0.61;
    let high = 1.-smoothstep(0.415,0.86,y);
    let base = mix(ink,smoke,0.04+0.83*high);
    let silk = mix(base,shell,(0.91-0.45*night)*sheen((x-0.37)*5.8)*high);
    rgb = hem(rgb,silk,fan,pearl,0.90*high);
    let lip = y-0.491+0.058*sheen((x-0.097)*8.4)+0.087*sheen((x-0.503)*14.5);
    let gap = x-0.5+0.54*smoothstep(0.096,0.529,y);
    let bowl = mix(umber,smoke,0.31*sheen((lip+0.16)*12.));
    let bounce = sheen((gap-0.302+0.38*lip)*5.7);
    let shade = mix(bowl,shell,0.18+0.76*bounce);
    rgb *= 1.-0.22*sheen((lip-0.015)*27.);
    rgb = hem(rgb,shade,lip,pearl,0.52+0.38*sheen((x-0.28)*5.));

    // A champagne ribbon curls towards the lens. The inner face gradually
    // warms as it approaches the left edge.
    let arc = x-0.302*sheen((y-0.067)*5.4)+0.039-0.05*y+4.2*pow(max(0.,y-0.414),1.5);
    let rim = x-0.470+0.550*smoothstep(0.116,0.530,y)-0.015*sheen((y-0.251)*12.);
    let hit = sheen((rim+0.042)*9.8);
    var inner = mix(umber,honey,(0.73-0.54*night)*sheen((y-0.347)*9.));
    inner = mix(inner,mix(pearl,shell,night),hit*(0.95-0.13*night));
    inner *= 1.-0.22*sheen((arc-0.031)*17.);
    rgb *= 1.-0.27*sheen((rim-0.029)*17.);
    rgb = hem(rgb,inner,rim,pearl,0.78);

    let broad = sheen((arc+0.037)*9.3);
    var front = mix(umber,honey,0.07+0.78*smoothstep(0.,0.335,y));
    front = mix(front,mix(pearl,shell,night),broad*(0.85-0.48*night));
    let gloss = sheen((arc+0.009)*95.);
    front = mix(front,pearl,0.24*gloss);
    rgb = hem(rgb,front,arc,pearl,0.71);
    let crown = sheen((y+0.016)*12.);
    rgb = mix(rgb,mix(shell,ink,night),crown*0.56);

    // Fine, static grain prevents visible quantization on broad gradients.
    let cell = floor(input.uv / max(fwidth(input.uv),vec2f(0.00001)));
    let noise = fract(52.982*fract(dot(cell,vec2f(0.06711,0.00584))))-0.5;
    return rune_from_srgb(vec4f(clamp(rgb+vec3f(noise/89.),vec3f(0.),vec3f(1.)),1.));
}
