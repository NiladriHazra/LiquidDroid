// One bounded pass over the rail and its labels. Magnify the face, bend
// type into the curved ends and return the long edge below the horizon.
if pane.material.w == 1.25 && pane.material.y <= -1. {
    let lift=pane.material.x;
    let power=-1.-pane.material.y;
    let dp=pane.geometry.y;
    let short=min(half_size.x,half_size.y);
    let bevel=max(0.01,min(pane.lens.x,0.86*short));
    let u=1.-clamp(inside/bevel,0.,1.);
    let curve=u*u/(1.+sqrt(max(0.,1.-u*u)));
    let slope=sqrt(curve);
    let vertical=normal.y*normal.y;
    let fold=lift*min(26.,short*0.86)*slope*vertical*smoothstep(0.18,0.52,slope);
    let bend=0.2*min(bevel*1.56,short*1.12)*(0.18*u*u+0.82*curve);
    let return_ray=curve*(1.-vertical)*min(10.,short*0.43);
    let shift=clamp((fold-(bend+return_ray)*lift)*power,-16.,16.);
    let zoom=mix(1.,max(1.105,pane.lens.y),lift);
    let at=input.px+(normal*shift-local*(1.-1./zoom))*dp;
    let pad=vec2f(16.*dp);
    let low=max(max(pane.rect.xy-pad,pane.clip.xy),vec2f(0.))+0.5;
    let high=max(low,min(min(pane.rect.xy+pane.rect.zw+pad,pane.clip.zw),pane.window.xy)-0.5);
    let inv=1./pane.window.xy;
    let src=read_source(clamp(at,low,high)*inv);
    var rgb=src.rgb;
    let spread=curve*(1.14*lift+4.5*pane.lens.z)*power;
    if spread>0.15 {
        let delta=normal*spread*dp;
        rgb.r=read_source(clamp(at+delta,low,high)*inv).r;
        rgb.b=read_source(clamp(at-delta,low,high)*inv).b;
    }
    let encoded=pane.geometry.w>0.5;
    if !encoded { rgb=sqrt(max(rgb,vec3f(0.))); }
    let facing=pane.lighting.x-2.09;
    let light=dot(normal,vec2f(cos(facing),sin(facing)));
    let k=light*light;
    let glint=(0.04+0.32*k*k)*max(0.,1.-abs(inside-0.9)*1.4);
    let caustic=0.085*vertical*max(0.,1.-abs(slope-0.43)*21.);
    let shine=clamp((glint+caustic)*pane.lens.w,0.,0.85);
    let band=clamp((slope-0.32-0.06*vertical)*8.,0.,1.)*clamp((1.-slope)*4.,0.,1.);
    let shade=clamp(band*lift*(0.16+0.84*vertical)*pane.lighting.y*0.72,0.,0.63);
    let seam=clamp(1.-inside,0.,1.)*(0.35-0.15*k)*lift;
    let sky=mix(vec3f(0.35,0.18,0.07),vec3f(0.02,0.03,0.14),dark);
    let tint=mix(0.14,0.32,dark)*(1.-lift);
    let body=mix(rgb,sky,tint);
    let transmission_factor=(1.-shade)*(1.-seam);
    // A transparent backdrop still transmits the page through the lens.
    let coverage=1.-(1.-src.a)*(1.-tint)*transmission_factor*(1.-shine);
    var c=mix(body*transmission_factor,vec3f(1.),shine);
    if !encoded { c=c*c/max(coverage,0.001); }
    let opacity=alpha*mix(0.82,1.,lift);
    return vec4f(c*opacity,coverage*opacity);
}

// Liquid Home Optics.kt in logical points. The face is a single transmitted
// sample. Only the curved lip pays for the directional color separation.
if pane.material.y <= -1. && pane.material.w <= 0. {
    let depth=pane.material.x;
    let power=-1.-pane.material.y;
    let dp=pane.geometry.y;
    let short=min(half_size.x,half_size.y);
    let bevel=max(0.01,min(min(pane.lens.x*0.70,radius*0.84),short*0.70));
    let u=1.-clamp(edge_distance/bevel,0.,1.);
    let lip=u*u/(1.+sqrt(max(0.,1.-u*u)));
    let rel=(pane.contact.xy-input.px)/dp;
    let touch=pane.contact.z*(1.-smoothstep(0.,135.,length(rel)));
    let angle=pane.lighting.x-2.09;
    let ray=vec2f(cos(angle),sin(angle))+rel*(touch*0.022);
    let reflected=dot(normal,ray/max(length(ray),0.001));
    let spec=reflected*reflected*reflected*reflected;
    let focus=max(0.,1.-abs(edge_distance-0.67)*1.34);
    let rim=exp(-max(edge_distance,0.)/1.48);
    let control=pane.material.w == -0.25 || pane.material.w == -1.25;
    let travel=select(min(pane.lens.x*0.63*power,short*0.86),
        min(pane.lens.x*1.52,short*1.12)*power,control);
    let edge_ray=select(lip,0.24*u*u+0.62*lip,control);
    let bend=normal*(edge_ray*travel+touch);
    let crop_min=max(max(pane.rect.xy,pane.clip.xy),vec2f(0.))+0.5;
    let crop_max=max(crop_min,min(min(pane.rect.xy+pane.rect.zw,pane.clip.zw),pane.window.xy)-0.5);
    let sample_at=clamp(input.px-(bend+local*(1.-1./pane.lens.y))*dp,crop_min,crop_max);
    let inv=1./pane.window.xy;
    let base=read_source(sample_at*inv);
    var rgb=base.rgb;
    if u>0. && pane.lens.z>0.001 {
        let split=normal*lip*dp*4.5*pane.lens.z;
        let red=read_source(clamp(sample_at+split,crop_min,crop_max)*inv).r;
        let blue=read_source(clamp(sample_at-split,crop_min,crop_max)*inv).b;
        rgb=mix(rgb,vec3f(red,rgb.g,blue),lip);
    }
    let encoded=pane.geometry.w>0.5;
    if !encoded { rgb=sqrt(max(rgb,vec3f(0.))); }
    let y=dot(rgb,vec3f(0.213,0.715,0.072));
    rgb=clamp(mix(vec3f(y),rgb,pane.lighting.z)*pane.lighting.w,vec3f(0.),vec3f(1.));
    let v=clamp(local.y/max(2.*half_size.y,0.01)+0.5,0.,1.);
    let mist=(0.033+0.084*power+0.16*(1.-v)*(1.-v))*(1.-0.40*depth);
    var c=mix(rgb,vec3f(1.),mist);
    // Keep type legible in either polarity, including on a user's photo.
    // The launcher icon recipe at depth zero has no opaque backing layer.
    if dark>0.5 {
        c*=1.-depth*0.19-(0.29+depth*0.70)*max(0.,y-0.44);
        c=mix(c,vec3f(0.018,0.06,0.125),depth*(0.10+0.19*smoothstep(0.19,0.52,y)));
    } else {
        c=mix(c,vec3f(0.985,0.993,1.),depth*(0.67+0.21*max(0.,0.65-y)));
    }
    if control {
        // Reflect ambient light without washing a bright scene to white.
        let coat=mix(vec3f(0.98,0.985,1.),vec3f(0.085,0.115,0.22),dark);
        let protection=mix(max(0.,0.48-y),max(0.,y-0.45),dark);
        c=mix(rgb,coat,clamp(0.07+depth*0.39+protection*0.7,0.,0.88));
        c+=vec3f(0.063,0.074,0.115)*(1.-v)*(1.-v);
    }
    c=mix(c,pane.tint.rgb,pane.tint.a*(0.46+depth*0.18));
    let shade=(0.06+0.046*power)*lip*(1.-spec);
    let glow=(0.15*lip+0.32*rim+0.60*focus)*
        (0.11+spec*0.74+0.19*abs(normal.y))*(0.48+power*0.86);
    let inner=(0.05+0.11*power)*lip*max(-reflected,0.);
    var shine=clamp((glow+inner+0.13*touch+rim*touch*0.37)*pane.lens.w,0.,0.98);
    if control {
        // A finite strip of light tapers along straight edges. Its return
        // reflection on the lower rim is weaker than the incident one.
        let across=local.x/max(half_size.x,1.);
        let key=clamp(0.63-0.38*across*reflected+0.10*reflected,0.,1.);
        let glint=(0.032+0.42*spec*key)*focus;
        let depth_light=(0.024+0.083*spec*key)*rim+lip*0.066*max(-reflected,0.);
        shine=clamp((glint+depth_light+rim*touch*0.36)*pane.lens.w,0.,0.87);
    }
    c=mix(c*(1.-shade),vec3f(1.),shine);
    let opaque=smoothstep(0.96,1.,base.a);
    let veil=mix(vec3f(1.),vec3f(0.035,0.10,0.18),dark);
    c=mix(mix(veil,vec3f(1.),shine),c,opaque);
    if !encoded { c*=c; }
    let coverage=alpha*mix(max(shine,0.23+0.46*depth),1.,opaque);
    return vec4f(c*coverage,coverage);
}
