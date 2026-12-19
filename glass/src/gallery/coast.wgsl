// Analytic landscape in a normalized image plane.
fn ridge(x:f32)->f32 {
    return 0.52*sin(x)+0.28*sin(2.61*x+0.1)+0.13*cos(x*6.2)+0.05*sin(x*13.73)+0.02*sin(x*34.56);
}
fn below(y:f32)->f32 {return smoothstep(-0.001,0.002,y);}
@fragment fn fs_main(input:RuneShaderIn)->@location(0) vec4f {
    let p=u_rune.params[0];
    let uv=input.uv;
    let x=uv.x;
    let y=uv.y;
    let sx=(x-mix(0.16,0.84,p.x))*p.w;
    let day=1.0-abs(p.y-1.0);
    let sunset=max(0.0,p.y-1.0);
    let air=mix(mix(vec3f(0.42,0.20,0.48),vec3f(0.018,0.28,0.74),day),vec3f(0.035,0.055,0.24),sunset);
    let haze=mix(mix(vec3f(1.0,0.65,0.22),vec3f(0.55,0.94,0.99),day),vec3f(0.98,0.42,0.56),sunset);
    let deep=air*0.38;
    let sun_dist=length(vec2f(sx,y-0.31+0.14*day-0.035*sunset));
    let shine=exp(-abs(sx)*2.65);
    var c=mix(air,haze,smoothstep(-0.09,0.6,y));
    c+=mix(haze,vec3f(1.0),0.7)*(0.38*exp(-sun_dist*3.7)+0.22*exp(-sun_dist*11.0));
    c=mix(c,vec3f(1.,1.,0.94),below(0.065-sun_dist));
    let v=abs(x-0.47);
    let far=0.44-0.08*ridge(9.*x+1.4)-0.24*v;
    let mid=0.52-0.10*ridge(8.*x+4.0)-0.21*v;
    let near=0.62-0.065*ridge(14.*x+5.0)-0.36*v;
    let fade=0.3*exp(-abs(y-0.57)*11.);
    c=mix(c,mix(air,haze,0.38+fade+0.23*shine),below(y-far));
    c=mix(c,mix(deep,haze,0.21+fade+0.16*shine),below(y-mid));
    c=mix(c,mix(deep,haze,0.08+0.3*fade+0.08*shine),below(y-near));
    let water=max(0.0,(y-0.57)/0.43);
    let freq=(p.z*0.43+4.)/(water+0.19);
    let f=sin(freq+sin(8.2*x+freq*0.5)*1.8)+0.52*sin(freq*3.63+21.*x)+0.27*sin(freq*7.1-36.*x);
    let glow=exp(-abs(sx)*(22.-water*15.));
    var sea=mix(haze,mix(deep,air,0.52),0.35+0.65*sqrt(water));
    sea=mix(sea,deep,0.42*below(1.14-y-near+f*0.013));
    sea+=0.048*f+glow*(0.36+0.6*smoothstep(0.04,0.83,f));
    c=mix(c,sea,below(y-0.57));
    let grain=fract(52.9829*fract(dot(floor(uv*vec2f(960,640)),vec2f(0.06711056,0.00583715))))-0.5;
    return rune_from_srgb(vec4f(clamp(c+grain*0.012,vec3f(0.),vec3f(1.)),1.));
}
