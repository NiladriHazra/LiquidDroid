// Per-instance geometry is in window pixels. Geometric distances below are
// in density-independent points, including inside isolated Rune layers.
struct Pane {
    rect: vec4f,
    clip: vec4f,
    fade: vec4u,
    // radius, density, opacity, sRGB blend
    geometry: vec4f,
    // Surface: sigma or negative RGB24 minus one, veil, dark, clarity. Loupe: dx, dy, zoom, 2.
    // Action group: circle count, tint, dark, 3.
    material: vec4f,
    // window size, fade stops
    window: vec4f,
    // contact center in physical pixels, release envelope, padding
    contact: vec4f,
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
    var inside=radius-len-min(max(q.x,q.y),0.);
    let group=pane.material.w>2.5;
    // Use Rune's own continuous outline for large, rounded panes. A capsule
    // keeps its circular ends and the magnifier keeps its calibrated mapping.
    let curved=pane.material.w<1.5 && radius>0.5 && radius*CONTINUOUS_K<min(half_size.x,half_size.y);
    if curved { inside=-sd_continuous(local,half_size,radius); }
    let surface_gradient=-vec2f(dpdx(inside),dpdy(inside))*density;
    var merged=vec2f(0.);
    var edge_distance=inside;
    if group {
        // Only the two nearest buttons can contribute, regardless of count.
        // The smooth-min radius stays below the distance to the other
        // outline at the top of a button, so the bridge fits inside the slot.
        let count=clamp(pane.material.x,2.,5.);
        let pitch=max(1.,(half_size.x-radius)*2./(count-1.));
        let x=local.x+half_size.x-radius;
        let first=clamp(floor(x/pitch),0.,count-2.);
        let l=vec2f(x-first*pitch,local.y);
        let r=l-vec2f(pitch,0.);
        let a=length(l);
        let b=length(r);
        let fade=1.-smoothstep(2.*radius,2.58*radius,pitch);
        let k=min(radius*1.24,0.87*(length(vec2f(pitch,radius))-radius))*fade;
        let h=max(k-abs(a-b),0.)/max(k,0.0001);
        // A cubic join keeps both curvature and slope continuous. Fade
        // the refraction vector into the saddle instead of normalizing zero.
        let weight=select(1.-0.5*h*h,0.5*h*h,a<b);
        inside=radius-min(a,b)+(k/6.)*h*h*h;
        merged=mix(l/max(a,0.001),r/max(b,0.001),weight);
        edge_distance=inside/max(length(merged),0.35);
    }
    let clip=clip_alpha_stops(input.px,pane.clip,pane.fade,pane.window.zw);
    let alpha=clamp(0.5+edge_distance*density,0.,1.)*pane.geometry.z*clip;
    if alpha<=0. {return vec4f(0.);}
    // The analytical gradient avoids four finite-difference distance samples.
    let axial=select(vec2f(0.,1.),vec2f(1.,0.),q.x>=q.y);
    let analytic=sign(local)*select(axial,outward/max(len,0.0001),len>0.0001);
    let curved_normal=surface_gradient*inverseSqrt(max(dot(surface_gradient,surface_gradient),0.0001));
    let normal=select(select(analytic,curved_normal,curved),merged,group);
    // Magnifier slots use [offset.x, offset.y, zoom, 2]. Sample the live
    // source without changing interior color, contrast or text polarity.
    if pane.material.w>1.5 && !group {
        let zoom=clamp(pane.material.z,1.1,4.);
        let rim=clamp(min(half_size.x,half_size.y)*0.19,0.5,5.);
        let t=1.-clamp(inside/rim,0.,1.);
        let t2=t*t;
        let focus=pane.rect.xy+pane.rect.zw*0.5+pane.material.xy*density;
        let src=focus+(local-normal*(t2*rim*0.36))*(density/zoom);
        let uv=clamp(src,vec2f(0.5),pane.window.xy-vec2f(0.5))/pane.window.xy;
        let bg=read_source(uv);
        if t<=0. {return bg*alpha;}
        let line=1.-smoothstep(0.,1.5/density,abs(inside-0.5/density));
        let f=dot(normal,vec2f(-0.6,-0.8));
        let enc=pane.geometry.w>0.5;
        var c=bg.rgb/max(bg.a,0.0001);
        if !enc {c=sqrt(max(c,vec3f(0.)));}
        c*=1.-t2*0.055-(1.-f*f)*0.22*line;
        let glint=clamp((0.17+0.66*max(f,0.)+0.45*f*f)*line+t2*t2*0.08,0.,1.);
        c=clamp(mix(c,vec3f(1.),glint),vec3f(0.),vec3f(1.));
        if !enc {c*=c;}
        let coverage=alpha*max(bg.a,glint);
        return vec4f(c*coverage,coverage);
    }
    let dark=pane.material.z;
    let clear=select(pane.material.w,0.83,group);
    let tinted=pane.material.x<0. && !group;
    let veil=pane.material.y;
    // A rounded entry face has a very steep slope only at the lip. Evaluate
    // its sag without subtracting two nearly equal numbers at the flat center.
    let half_short=min(half_size.x,half_size.y);
    let small=1.-smoothstep(24.,65.,half_short);
    let bevel=max(0.5,min(0.87*half_short,mix(23.,31.,clear)));
    let t=1.-clamp(edge_distance/bevel,0.,1.);
    let t2=t*t;
    let sag=t2/(1.+sqrt(max(0.,1.-t2)));
    let roll=mix(sag,t2,0.19+0.23*small);
    let corner=smoothstep(-bevel,0.,min(q.x,q.y));
    let sweep=mix(0.52,0.80,clear)+0.08*small;
    let peak=select(mix(bevel*sweep,min(bevel*sweep,radius*0.65),corner),
                    min(12.,radius*0.50),group);

    // Reflected light and refraction travel together during a press. The
    // envelope ends inside the rim so the outer silhouette stays stationary.
    var spot=0.;
    var front=0.;
    if pane.contact.z>0.001 {
        let delta=(pane.contact.xy-input.px)/density;
        let reach=clamp(55.+half_short*0.55,58.,108.);
        let weight=clamp(1.-dot(delta,delta)/(reach*reach),0.,1.);
        spot=pane.contact.z*weight*weight;
        front=spot*clamp(0.5-dot(normal,delta)/reach,0.,1.);
    }
    let inward=normal*(peak*roll*(1.+front*0.17)*density);
    // A scrolled or partially covered pane has only its clipped region
    // available. Never reach a stale texel left from the preceding capture.
    let crop_min=max(max(pane.rect.xy,pane.clip.xy),vec2f(0.))+0.5;
    let crop_max=max(crop_min,min(min(pane.rect.xy+pane.rect.zw,pane.clip.zw),pane.window.xy)-0.5);
    let inv=1./pane.window.xy;
    let uv=clamp(input.px-inward,crop_min,crop_max)*inv;
    let bg=read_source(uv);
    var rgb=bg.rgb;
    // The center remains a single filtered read. A subpoint spectrum is
    // visible only on glancing rays, with no separation on the text layer.
    if t>0.52 {
        let amount=min(0.73,peak*roll*mix(0.016,0.038,clear));
        let split=normal*(density*amount)*inv;
        let r=read_source(clamp(uv+split,crop_min*inv,crop_max*inv));
        let b=read_source(clamp(uv-split,crop_min*inv,crop_max*inv));
        let dispersed=vec3f(r.r,bg.g*0.74+0.13*(r.g+b.g),b.b);
        rgb=mix(rgb,dispersed,smoothstep(0.52,0.79,t)*0.82);
    }
    if group {
        let tap=vec2f(1.6*density)/pane.window.xy;
        let diagonal=vec2f(tap.x,-tap.y);
        let lo=crop_min*inv;
        let hi=crop_max*inv;
        rgb=0.4*rgb+0.15*(read_source(clamp(uv+tap,lo,hi)).rgb+read_source(clamp(uv-tap,lo,hi)).rgb
            +read_source(clamp(uv+diagonal,lo,hi)).rgb+read_source(clamp(uv-diagonal,lo,hi)).rgb);
    }
    let opaque=smoothstep(0.98,1.,bg.a);
    let encoded=pane.geometry.w>0.5;
    if !encoded {rgb=sqrt(max(rgb,vec3f(0.)));}
    let y=dot(rgb,vec3f(0.2126,0.7152,0.0722));
    let polish=t2*(3.-2.*t);
    let saturation=mix(1.20+0.1*dark,1.06,clear)+0.04*polish;
    rgb=mix(vec3f(y),rgb,saturation);
    var milk=mix(vec3f(1.),vec3f(0.092,0.096,0.115),dark);
    // Keep the middle registers and pin the brightest values progressively
    // on a large dark pane. Small controls need a little more transmission.
    let density_loss=dark*y*(0.54-0.20*small);
    let scatter=(1.-dark)*(0.285-0.13*small)*(1.-y);
    var lift=veil+(1.-veil)*mix(density_loss+scatter,0.025*(1.-y),clear)*(1.-0.38*polish);
    if tinted {
        let packed=u32(-pane.material.x)-1u;
        milk=vec3f(vec3u(packed>>16u,(packed>>8u)&255u,packed&255u))/255.;
        lift=0.86;
        // Transmit the scene's detail through pigment without bleaching it.
        rgb=rgb*0.64+milk*(0.36*y);
    }
    var c=mix(rgb,milk,lift);
    // A curved, broad reflection sweeps along flat edges too. The opposite
    // edge catches a weaker light. Spatial falloff is in points with a
    // subpixel floor so a hairline doesn't disappear at 1x.
    let radial=local/max(half_size,vec2f(1.));
    let ray=normal+radial*0.38;
    let facing=dot(ray,vec2f(-0.555,-0.832))*inverseSqrt(max(dot(ray,ray),0.001));
    let axis=facing*facing;
    let light=axis*axis*(0.78+0.18*facing);
    let aa=0.76/density;
    let line=1.-smoothstep(0.,0.66+aa,abs(inside-0.50));
    let lip=1.-smoothstep(0.,2.9+aa,inside);
    let shade=1.-smoothstep(0.,1.35+aa,inside);
    let shine=t2*t2;
    let shade_weight=(1.-axis)*(0.26*shade+0.05*shine);
    c*=1.-shade_weight;
    let reflection=(0.125+light*1.01)*line+(0.04+0.34*light)*lip+shine*0.047;
    let glint=clamp(reflection*(1.-0.26*dark)*select(1.,0.52,tinted)
                 +spot*select(0.14,0.085,tinted)+front*(0.29*shine+0.23*line),0.,1.);
    c=mix(c,vec3f(1.),glint);
    // An isolated layer may be transparent. Never paint opaque black into it.
    let backing=max(lift,glint);
    c=mix(mix(milk,vec3f(1.),glint),c,opaque);
    c=clamp(c,vec3f(0.),vec3f(1.));
    if !encoded { c=c*c; }
    let coverage=alpha*mix(backing,1.,opaque);
    return vec4f(c*coverage,coverage);
}
