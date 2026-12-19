// A folded film photographed against a warm strip light. Each signed distance
// controls transmission, a narrow polished edge and a wider reflected streak.
fn gauss(x: f32) -> f32 { return exp2(-1.442695*x*x); }
fn film(bg: vec3f, d: f32, s: f32, lo: vec3f, mid: vec3f, hi: vec3f, opacity:f32)->vec3f {
    let aa=max(0.0008, fwidth(d)*0.72);
    let edge=smoothstep(-aa,aa,d);
    let spread=1.0/(0.38+0.68*s);
    let x=abs(d)*spread;
    let transmitted=bg*(1.0-0.18*gauss(d*16.));
    let reflected=mix(lo,mid,0.12+0.86*gauss((x-0.24)*4.8));
    let glint=gauss((x-0.054)*25.)*s+0.5*gauss((x-0.13)*14.)*(1.-s);
    let inside=mix(reflected,hi,clamp(glint,0.,1.));
    var c=mix(transmitted,inside,opacity*edge);
    c=mix(c,hi,(0.30+0.48*s)*gauss((d-0.001)*335.));
    return c+(hi*0.13)*gauss(d*45.);
}
@fragment fn fs_main(input:RuneShaderIn)->@location(0) vec4f {
    let p=u_rune.params[0];
    let uv=input.uv;
    let aspect=clamp(p.z,0.34,1.9);
    let x=(uv.x-0.5)*aspect+0.1*p.w;
    let y=uv.y;
    let cool=clamp(p.x,0.,1.);
    let milk=mix(vec3f(1.,0.969,0.9),vec3f(0.71,0.84,0.98),cool);
    let gold=mix(vec3f(0.96,0.801,0.613),vec3f(0.31,0.50,0.75),cool);
    let umber=mix(vec3f(0.459,0.322,0.208),vec3f(0.095,0.112,0.2),cool);
    let slate=mix(vec3f(0.22,0.197,0.218),vec3f(0.028,0.04,0.086),cool);
    let blue=mix(vec3f(0.52,0.56,0.69),vec3f(0.26,0.37,0.54),cool);
    let sky=mix(umber,gold,0.24+0.64*gauss((x+y*0.34-0.25)*5.));
    var c=mix(sky,slate,smoothstep(0.15,0.98,y));
    c=mix(c,milk,0.58*gauss((x-0.16+0.3*y)*10.));
    c=mix(c,blue,0.8*gauss((x+0.35-y*0.29)*8.)*smoothstep(0.45,0.92,y));
    let a=y-0.18+0.60*x-0.83*x*x;
    let b=y-0.407-0.51*x+1.22*x*x;
    let h=0.215-0.64*(y-0.48)-0.21*gauss((y-0.804)*6.);
    let j=x-h;
    let d=x+0.12-0.33*gauss((y-0.28)*3.6);
    let e=y-0.708+0.45*x+0.83*x*x;
    c=film(c,a,0.13+0.85*gauss(x*5.8),umber,gold,milk,0.72);
    c=film(c,b,gauss((x+0.18)*5.4),slate,mix(blue,gold,0.61),milk,0.86);
    c=film(c,d,gauss((y-0.26)*5.6),slate,gold,milk,0.61);
    c=film(c,e,gauss((x-0.09)*6.2),blue,slate,milk,0.87);
    c=film(c,j,gauss((y-0.62)*4.9),mix(umber,blue,0.75),milk,milk,0.66);
    let caustic=gauss((j+0.035)*27.)*gauss((y-0.47)*5.);
    c+=milk*0.35*caustic;
    c=mix(c,milk,0.45*gauss((y-0.068)*9.0)*(1.-cool));
    c=mix(c,slate,0.45*gauss(y*7.)*cool);
    let px=floor(uv/max(fwidth(uv),vec2f(0.00001)));
    let grain=fract(52.9829189*fract(dot(px,vec2f(0.06711056,0.00583715))))-0.5;
    return rune_from_srgb(vec4f(clamp(c+vec3f(grain*0.014),vec3f(0.),vec3f(1.)),1.));
}
