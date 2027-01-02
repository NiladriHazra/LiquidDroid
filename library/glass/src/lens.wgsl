// Per-instance geometry is in window pixels. Geometric distances below are
// in density-independent points, including inside isolated Rune layers.
struct Pane {
    rect: vec4f,
    clip: vec4f,
    fade: vec4u,
    // radius, density, opacity, sRGB blend
    geometry: vec4f,
    // Surface: sigma (0 for dual-radius Clear) or negative RGB24 minus one, veil, dark, recipe.
    // Regular Small -1, Medium -2, Clear Large -3, Regular Large -4.
    // Plain 0, thin .38, Clear 1.
    // Loupe: dx, dy, zoom, 2.
    // Action group: circle count, tint, dark, 3.
    // Controls: lift, outward sample range, dark, kind (4..7).
    material: vec4f,
    // window size, fade stops
    window: vec4f,
    // contact center in physical pixels, intensity, dissipation
    contact: vec4f,
    // @web-settings
}
@group(0) @binding(0) var<storage,read> panes: array<Pane>;
@group(0) @binding(1) var source: texture_2d<f32>;
@group(0) @binding(2) var linear_sampler: sampler;
struct Raster {
    @builtin(position) pos: vec4f,
    @location(0) px: vec2f,
    @location(1) @interpolate(flat) slot: u32,
    // @web-incident
}
@vertex fn vs(@builtin(vertex_index) id:u32, @builtin(instance_index) idx:u32) -> Raster {
    let pane=panes[idx];
    let p=vec2f(f32(id&1u),f32(id>>1u));
    let shadow=select(0.,select(17.,57.,pane.material.w < -1.5),pane.material.w < -0.5);
    // The lower rim of a raised lens casts a soft band beyond the thumb.
    let pad=select(vec2f(shadow),vec2f(9.,17.),pane.material.w>=4.);
    let px=pane.rect.xy+pane.rect.zw*p+(2.*p-1.)*pad*pane.geometry.y;
    return Raster(vec4f(px/pane.window.xy*vec2f(2.,-2.)+vec2f(-1.,1.),0.,1.),px,idx /* @web-probe */);
}
fn read_source(uv:vec2f)->vec4f {
    return textureSampleLevel(source,linear_sampler,uv,0.);
}

// @web-light

// Feather a compact highlight over an antialiased silhouette. The strip on
// the far side of the fold has a wider but much fainter footprint.
fn edge_gloss(depth:f32, vertical:f32, pixel:f32)->f32 {
    if depth>=8. { return 0.; }
    let fall=clamp(0.5+(1.-depth)/pixel,0.,1.);
    let direct=select(0.,fall*(1.-0.75*max(0.,depth)),depth<1.);
    let key=direct*clamp((vertical-0.173648)/0.826352,0.,1.);
    let diffuse=clamp((vertical-0.615661)/0.384339,0.,1.)*clamp(1.-depth*0.125,0.,1.);
    return min(1.,key+diffuse/(1.+11.333333*(1.-diffuse)));
}

fn tail(value:f32)->f32 {
    let d=clamp(value,-2.,2.);
    let d2=d*d;
    return clamp(0.5-d*(0.560546-d2*(0.168213-d2*(0.0344543-0.00295448*d2))),0.,1.);
}

fn exterior(distance:f32, large:bool)->f32 {
    return tail(distance/select(4.,24.,large))*select(0.04,0.60,large)*0.30;
}

// Circular sag measured from the inside of the boundary. The factored
// expression retains small changes near the flat part of the lens.
fn rolloff(distance:f32, height:f32)->f32 {
    let v=1.-clamp(distance/max(0.0001,height),0.,1.);
    return v*v/(1.+sqrt(max(0.,1.-v*v)));
}

fn transmission(uv:vec2f, pane:Pane, distance:f32, normal:vec2f, local:vec2f,
                size:vec2f, radius:f32, pixel:f32, opacity:f32)->vec4f {
    let amount=pane.material.x;
    let strength=clamp(amount,0.,1.);
    let reach=pane.material.y;
    let small=pane.material.w<5.5;
    let mask=clamp(0.5+distance/pixel,0.,1.);
    // Two soft edges, four points apart, form the lower return. Keeping
    // this separate from the face avoids a dark slab under transparent glass.
    let edge=abs(local-vec2f(0.,8.))-size+vec2f(radius);
    let offset=length(max(edge,vec2f(0.)))+min(max(edge.x,edge.y),0.)-radius;
    let ring_alpha=select(0.1,mix(0.15,0.40,pane.material.z),small);
    let ring=max(0.,tail(offset*0.23570226)-tail((offset+4.)*0.23570226))*strength*ring_alpha;
    // The one-point reflection straddles the silhouette. At the sides
    // the same arc grows stronger without thickening the top edge.
    let depth=distance+0.66666667;
    let strip=clamp(0.5+depth/pixel,0.,1.)*clamp(0.5+(1.-depth)/pixel,0.,1.);
    let key=strip*select(1.-0.75*max(0.,depth),0.,depth>=1.)*strength
        *max(0.66666667,(abs(normal.x)+0.5)*0.66666667);
    let outside=ring+(1.-ring)*0.34*key;
    if mask<=0. {
        return vec4f(0.,0.,0.,outside*opacity);
    }
    let height=2.*size.y*amount;
    let inner=rolloff(distance,height*select(0.10,0.18,small))*height*select(0.15,0.30,small);
    // The subsurface field is evaluated at the refracted location. Moving
    // inward can only reduce the amount of outward source support needed.
    let outward=reach*rolloff(distance+inner,36.);
    let pad=vec2f(abs(reach)*pane.geometry.y);
    let lower=max(vec2f(0.),max(pane.clip.xy,pane.rect.xy-pad))+0.5;
    let upper=min(pane.window.xy,min(pane.clip.zw,pane.rect.xy+pane.rect.zw+pad))-0.5;
    let source_px=uv+normal*((outward-inner)*pane.geometry.y);
    let bg=read_source(clamp(source_px,lower,max(lower,upper))/pane.window.xy);
    var c=bg.rgb/max(bg.a,0.00001);
    let encoded=pane.geometry.w>0.5;
    if !encoded {c=sqrt(max(c,vec3f(0.)));}
    let luminance=dot(c,vec3f(0.2126,0.7152,0.0722));
    c=(c+vec3f(select(0.,0.1,small)*(1.-luminance)*strength))*(1.-ring);
    c*=max(vec3f(0.),vec3f(1.)-key*0.30*(vec3f(3.)-2.*c));
    // The shoulder facing the light occludes some of the transmitted
    // image. The opposite edge catches a brighter, tighter return. Both
    // are derived from the lens shape, without a second texture sample.
    if distance<max(8.,13.*amount) {
        let under=abs(local-vec2f(0.,7.*amount))-size+vec2f(radius);
        let inset=length(max(under,vec2f(0.)))+min(max(under.x,under.y),0.)-radius;
        c*=1.-0.06*strength*tail(-inset/max(0.001,3.*amount));
        let glint=edge_gloss(max(0.,distance),abs(normal.y),pixel)*strength;
        let y=dot(c,vec3f(0.2126,0.7152,0.0722));
        c+=glint*(0.176*c+vec3f(0.147-0.264*y));
    }
    if !encoded { c*=c; }
    let face=mask*bg.a;
    return vec4f(c*face,face+(1.-face)*outside)*opacity;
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
    let group=pane.material.w==3.;
    // Use Rune's own continuous outline for large, rounded panes. A capsule
    // keeps its circular ends and the magnifier keeps its calibrated mapping.
    let continuous=pane.material.w<=-3. || radius*CONTINUOUS_K<min(half_size.x,half_size.y);
    let curved=pane.material.w<1.5 && radius>0.5 && continuous;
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
    // @web-pair
    let clip=clip_alpha_stops(input.px,pane.clip,pane.fade,pane.window.zw);
    // The analytical gradient avoids four finite-difference distance samples.
    let axial=select(vec2f(0.,1.),vec2f(1.,0.),q.x>=q.y);
    let analytic=sign(local)*select(axial,outward/max(len,0.0001),len>0.0001);
    let curved_normal=surface_gradient*inverseSqrt(max(dot(surface_gradient,surface_gradient),0.0001));
    let normal=select(select(analytic,curved_normal,curved),merged,group /* @web-normal */);
    let pixel=max(abs(normal.x)+abs(normal.y),0.0001)/density;
    if pane.material.w>=4. {
        return transmission(input.px,pane,inside,normal,local,half_size,radius,pixel,pane.geometry.z*clip);
    }
    let alpha=clamp(0.5+edge_distance/pixel,0.,1.)*pane.geometry.z*clip;
    if alpha<=0. {
        if pane.material.w < -0.5 && clip>0. {
            // No under-fill. Transmitted texels never contain the plate's shadow.
            let offset=local-vec2f(0.,8.);
            let oq=abs(offset)-half_size+vec2f(radius);
            var occluder=length(max(oq,vec2f(0.)))+min(max(oq.x,oq.y),0.)-radius;
            if curved { occluder=sd_continuous(offset,half_size,radius); }
            // @web-cast
            return vec4f(0.,0.,0.,exterior(occluder,pane.material.w < -1.5)*pane.geometry.z*clip /* @shadow */);
        }
        return vec4f(0.);
    }
    // Magnifier slots use [offset.x, offset.y, zoom, 2]. Sample the live
    // source without changing interior color, contrast or text polarity.
    if pane.material.w==2. {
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
    // @web-optics
    let deep_clear=pane.material.w == -3.;
    let clear=select(select(max(0.,pane.material.w),1.,deep_clear),0.83,group);
    let tinted=pane.material.x<0. && !group;
    let veil=pane.material.y;
    // A rounded entry face has a very steep slope only at the lip. Evaluate
    // its sag without subtracting two nearly equal numbers at the flat center.
    let half_short=min(half_size.x,half_size.y);
    let small=1.-smoothstep(24.,65.,half_short);
    // A large transparent pane bends like Regular at the rim. Cap travel
    // at its half-width so it cannot sample across the opposite edge.
    let shallow=clear==1. && !deep_clear;
    let bevel=select(min(0.5*half_short,20.),18.,shallow);
    let t=1.-clamp(edge_distance/bevel,0.,1.);
    let t2=t*t;
    let sag=rolloff(edge_distance,bevel);
    let peak=select(select(min(60.,half_short),32.5,shallow),min(12.,radius*0.50),group);

    // Reflected light and refraction travel together during a press. The
    // envelope ends inside the rim so the outer silhouette stays stationary.
    var spot=0.;
    var front=0.;
    if pane.contact.z>0.001 {
        let delta=(pane.contact.xy-input.px)/density;
        let reach=max(0.5,min(1.5*half_short,80.)*(1.+3.*pane.contact.w));
        let d2=dot(delta,delta)/(reach*reach);
        // Approximate the blurred contact disk with a compact Gaussian.
        let weight=exp2(-0.564*d2)*(1.-smoothstep(3.5,5.,d2));
        spot=pane.contact.z*weight;
        front=spot*clamp(0.5-dot(normal,delta)/reach,0.,1.);
    }
    let inward=normal*(peak*sag*(1.+front*0.17)*density);
    // A scrolled or partially covered pane has only its clipped region
    // available. Never reach a stale texel left from the preceding capture.
    let crop_min=max(max(pane.rect.xy,pane.clip.xy),vec2f(0.))+0.5;
    let crop_max=max(crop_min,min(min(pane.rect.xy+pane.rect.zw,pane.clip.zw),pane.window.xy)-0.5);
    let inv=1./pane.window.xy;
    let uv=clamp(input.px-inward,crop_min,crop_max)*inv;
    let bg=read_source(uv);
    var rgb=bg.rgb;
    // Reuse the same four bilinear reads for the softer action group and
    // for the wide component of Clear. Never pay for it on a small thumb.
    if group || (clear==1. && pane.material.x==0. && half_short>28.) {
        let delta=select(vec2f(4.1,1.9),vec2f(1.6),group)*density;
        let tap=delta*inv;
        let diagonal=vec2f(delta.y,-delta.x)*inv;
        let lo=crop_min*inv;
        let hi=crop_max*inv;
        let wide=0.25*(read_source(clamp(uv+tap,lo,hi)).rgb+read_source(clamp(uv-tap,lo,hi)).rgb
            +read_source(clamp(uv+diagonal,lo,hi)).rgb+read_source(clamp(uv-diagonal,lo,hi)).rgb);
        rgb=mix(rgb,wide,select(0.27,0.60,group));
    }
    let opaque=smoothstep(0.98,1.,bg.a);
    let encoded=pane.geometry.w>0.5;
    if !encoded {rgb=sqrt(max(rgb,vec3f(0.)));}
    let y=dot(rgb,vec3f(0.2126,0.7152,0.0722));
    let polish=t2*(3.-2.*t);
    // Work in display space. Grade luminance separately from chroma so a
    // dark face can compress highlights without draining the scene's color.
    let chroma=rgb-vec3f(y);
    var milk=mix(vec3f(1.),vec3f(0.092,0.096,0.115),dark);
    var lift=veil;
    var c:vec3f;
    if tinted {
        let packed=u32(-pane.material.x)-1u;
        milk=vec3f(vec3u(packed>>16u,(packed>>8u)&255u,packed&255u))/255.;
        lift=0.86;
        c=mix(rgb*0.64+milk*(0.36*y),milk,lift);
    } else if group || veil>0.65 {
        // Joining actions and reading panels carry their own fill density.
        let density_loss=dark*y*(0.54-0.20*small);
        let scatter=(1.-dark)*(0.285-0.13*small)*(1.-y);
        lift+= (1.-veil)*mix(density_loss+scatter,0.025*(1.-y),clear)*(1.-0.38*polish);
        c=mix(vec3f(y)+chroma*mix(1.20+0.1*dark,1.06,clear),milk,lift);
    } else {
        // Reduce highlight luminance before applying dark glass saturation.
        // The light coefficients already include the neutral white veil.
        let compact=pane.material.w == -1. || (pane.material.w >= 0. && half_short <= 64.);
        let reduction=y*select(0.65,0.40,compact);
        let gain=1.-reduction;
        let slope=mix(mix(0.504,gain,dark),0.955,clear);
        let black=0.125+0.395*(1.-dark)*(1.-clear);
        let saturation=mix(mix(0.96,gain*(1.3+0.39*reduction),dark),1.06,clear);
        c=vec3f(black+y*slope)+saturation*chroma;
        if pane.material.w == -4. {
            // The wide face scatters more of its incident light. A gentle
            // falloff into the lip leaves only the fine highlight on top.
            let vertical=abs(normal.y);
            let shoulder=mix(0.015,0.050*dark,vertical);
            let light=0.030-0.032*y;
            c+=vec3f(mix(light,-0.009,dark)-shoulder*t2)
                -chroma*(0.032*(1.-dark));
        }
        lift=mix(mix(0.52,0.46,dark),0.125,clear);
        milk=mix(milk,vec3f(1.),clear);
    }
    // A narrow specular lobe over a diffuse return. Brighten the transmitted
    // color rather than drawing an opaque perimeter around the face.
    let reflection=edge_gloss(edge_distance,abs(normal.y),pixel)*select(1.,0.52,tinted);
    let exposed=c*mix(0.912,1.267,clear)+vec3f(mix(0.147,0.20,clear));
    c=mix(c,exposed,reflection);
    let lit=clamp(spot*select(0.14,0.085,tinted)+front*(0.29*t2*t2+0.23*reflection),0.,1.);
    if lit>0. {
        let sat=c-vec3f(dot(c,vec3f(0.2126,0.7152,0.0722)));
        let height=mix(0.40,0.75,dark);
        let gain=1./(1.-mix(height,0.70,clear));
        let dodge=clamp((c+0.5*sat)*gain,vec3f(0.),vec3f(1.2));
        c=mix(c,dodge,lit)+0.035*spot*(sat+vec3f(0.5));
    }
    let glint=max(lit,reflection);
    // An isolated layer may be transparent. Never paint opaque black into it.
    let backing=max(lift,glint);
    c=mix(mix(milk,vec3f(1.),glint),c,opaque);
    c=clamp(c,vec3f(0.),vec3f(1.));
    if !encoded { c=c*c; }
    let coverage=alpha*mix(backing,1.,opaque);
    return vec4f(c*coverage,coverage);
}
