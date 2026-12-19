// Per-instance geometry is in window pixels. Geometric distances below are
// in density-independent points, including inside isolated Rune layers.
struct Pane {
    rect: vec4f,
    clip: vec4f,
    fade: vec4u,
    // radius, density, opacity, sRGB blend
    geometry: vec4f,
    // sigma, tint, dark, clear
    material: vec4f,
    // window size, fade stops
    window: vec4f,
}
@group(0) @binding(0) var<storage,read> panes: array<Pane>;
@group(0) @binding(1) var source: texture_2d<f32>;
@group(0) @binding(2) var linear_sampler: sampler;
struct Raster {
    @builtin(position) pos: vec4f,
    @location(0) px: vec2f,
    @location(1) @interpolate(flat) slot: u32,
}
@vertex fn vs(@builtin(vertex_index) id:u32, @builtin(instance_index) idx:u32) -> Raster {
    let pane=panes[idx];
    let p=vec2f(f32(id&1u),f32(id>>1u));
    let px=pane.rect.xy+pane.rect.zw*p;
    return Raster(vec4f(px/pane.window.xy*vec2f(2.,-2.)+vec2f(-1.,1.),0.,1.),px,idx);
}
fn read_source(uv:vec2f)->vec4f {
    return textureSampleLevel(source,linear_sampler,uv,0.);
}

@fragment fn fs(input:Raster)->@location(0) vec4f {
    let pane=panes[input.slot];
    let density=pane.geometry.y;
    let half_size=pane.rect.zw*0.5/density;
    let local=(input.px-pane.rect.xy)/density-half_size;
    let radius=clamp(pane.geometry.x,0.,min(half_size.x,half_size.y));
    let q=abs(local)-half_size+vec2f(radius);
    let outward=max(q,vec2f(0.));
    let len=length(outward);
    let inside=radius-len-min(max(q.x,q.y),0.);
    let clip=clip_alpha_stops(input.px,pane.clip,pane.fade,pane.window.zw);
    let alpha=clamp(0.5+inside*density,0.,1.)*pane.geometry.z*clip;
    if alpha<=0. {return vec4f(0.);}
    // The analytical gradient avoids four finite-difference distance samples.
    let axial=select(vec2f(0.,1.),vec2f(1.,0.),q.x>=q.y);
    let normal=sign(local)*select(axial,outward/max(len,0.0001),len>0.0001);
    let dark=pane.material.z;
    let clear=pane.material.w;
    let veil=pane.material.y;
    let bevel=clamp(0.74*min(half_size.x,half_size.y),1.,23.);
    let t=1.-clamp(inside/bevel,0.,1.);
    let t2=t*t;
    let slope=t2*(1.55+1.45*t2);
    // Snell's law for normal incidence into a curved interface, n = 1.5.
    // Evaluate tan(atan(slope) - asin(sin(atan(slope))/n)) algebraically.
    let eta=2./3.;
    let ss=slope*slope;
    let root=sqrt(1.+(1.-eta*eta)*ss);
    let bend=slope*(root-eta)/(root+eta*ss);
    let depth=min(bevel*mix(1.06,1.45,clear),0.78*min(half_size.x,half_size.y));
    let inward=normal*bend*depth*density;
    let uv=(input.px-inward)/pane.window.xy;
    let bg=read_source(uv);
    var rgb=bg.rgb;
    // Only sample separated channels over the curved band.
    if t>0.28 {
        let split=inward/pane.window.xy*0.029;
        rgb=vec3f(read_source(uv+split).r,bg.g,read_source(uv-split).b);
    }
    let opaque=smoothstep(0.98,1.,bg.a);
    let encoded=pane.geometry.w>0.5;
    if !encoded {rgb=sqrt(max(rgb,vec3f(0.)));}
    let luma=dot(rgb,vec3f(0.2126,0.7152,0.0722));
    rgb=mix(vec3f(luma),rgb,mix(1.19,1.06,clear));
    let darken=mix(0.42,0.10,clear)*smoothstep(0.15,0.85,luma);
    let milk=mix(vec3f(1.),vec3f(0.084,0.09,0.11),dark);
    let lift=veil+mix(0.25*(1.-clear)*(1.-luma),darken,dark)*(1.-veil);
    var c=mix(rgb,milk,lift);
    // Faint inner occlusion and a light source reflected along opposite edges.
    let facing=dot(normal,vec2f(-0.661,-0.75));
    let axis=facing*facing;
    let highlight=axis*axis*(0.83+0.17*facing);
    let line=1.-smoothstep(0.,max(0.85,1.4/density),abs(inside-0.47));
    let shine=t2*t2;
    c=c*(1.-(1.-axis)*(0.18*line+0.075*shine));
    let glint=clamp((0.15+1.2*highlight)*line+shine*highlight*0.14,0.,1.);
    c=mix(c,vec3f(1.),glint);
    // An isolated layer can be transparent. Avoid punching an opaque black
    // hole into it when the parent contributes the background on composition.
    let backing=max(lift,glint);
    c=mix(mix(milk,vec3f(1.),glint),c,opaque);
    c=clamp(c,vec3f(0.),vec3f(1.));
    if !encoded { c=c*c; }
    let coverage=alpha*mix(backing,1.,opaque);
    return vec4f(c*coverage,coverage);
}
