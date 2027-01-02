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
    // Return the rail edge at a grazing angle. Ease the magnification
    // along the straight side so the return cannot duplicate the caption.
    let fold=min(27.,short*0.93)*slope*vertical*smoothstep(0.19,0.43,slope);
    let bend=0.38*min(bevel*1.18,short*1.12)*(0.39*u*u+0.61*curve);
    let end=min(short*0.39,10.)*curve*(1.-vertical);
    // Near a tangent, a narrow band looks past the end of the lens.
    // Show the lettering approaching from just outside that boundary.
    let tangent=(1.-vertical)*(1.-smoothstep(0.,min(4.,short*0.17),inside));
    let turn=tangent*min(25.,short*0.77);
    let shift=clamp((fold-bend-end*0.5+turn)*lift*power,-16.,16.);
    let zoom=mix(1.,max(1.+0.166*min(1.,power),pane.lens.y),lift);
    let at=input.px+(normal*shift-local*(1.-1./zoom))*dp;
    let pad=vec2f(16.*dp);
    let low=max(max(pane.rect.xy-pad,pane.clip.xy),vec2f(0.))+0.5;
    let high=max(low,min(min(pane.rect.xy+pane.rect.zw+pad,pane.clip.zw),pane.window.xy)-0.5);
    let inv=1./pane.window.xy;
    let src=read_source(clamp(at,low,high)*inv);
    var rgb=src.rgb/max(0.00001,src.a);
    let spread=slope*lift*(1.42+4.5*pane.lens.z)*power;
    if spread>0.15 {
        let delta=normal*spread*dp;
        let red=read_source(clamp(at+delta,low,high)*inv);
        let blue=read_source(clamp(at-delta,low,high)*inv);
        rgb.r=red.r/max(0.00001,red.a);
        rgb.b=blue.b/max(0.00001,blue.a);
    }
    let encoded=pane.geometry.w>0.5;
    if !encoded { rgb=sqrt(max(rgb,vec3f(0.))); }
    // Separate the dark outer lip from the thin, chromatic inner
    // reflection. Its width is expressed in points and integrates one
    // display pixel at low resolution. Keep the center free of pigment.
    let side=normal.x*normal.x;
    let crest=inside-(1.48+0.09*side);
    let width=0.42+0.31/dp;
    let split=0.21+0.11*side+0.36*pane.lens.z;
    let light=lift*pane.lens.w*mix(0.212,0.267,dark)*(1.-0.19*side-0.64*max(0.,normal.x));
    let color=light*max(vec3f(0.),1.-abs(vec3f(crest)+vec3f(split,0.,-split))/width);
    let shade=min(0.87,lift*pane.lighting.y*(mix(0.77,1.42,dark)+side*0.35)
        *clamp((1.36-inside)*2.,0.,1.));
    let horizon=slope-0.46+0.11*side;
    let distance=lift*(0.018+0.033*pane.lens.z);
    let weight=lift*clamp(1.-(slope-0.71)*3.8,0.,1.)*(0.46+0.54*vertical);
    let returned=(0.08+0.44*pane.lens.z)*weight*pane.lighting.y;
    let fringe=clamp((vec3f(horizon)+vec3f(-distance,0.,distance))*32.,vec3f(0.),vec3f(1.));
    let shine=clamp(lift*0.04*pane.lens.w*vertical*max(0.,1.-abs(horizon)*37.),0.,0.9);
    // At rest absorb light in the transmitted color space. Protect
    // selected text against bright and dark patches of a photograph.
    let rest=1.-lift;
    let tint=mix(0.16,0.33,dark)*rest;
    let graded=rgb*(1.+lift*mix(0.072,0.165,dark))*(1.+rest*0.19)-rest*mix(0.247,0.165,dark);
    let level=dot(graded,vec3f(0.213,0.715,0.072));
    let guard=rest*mix(max(0.,0.502-level),min(0.,0.427-level),dark);
    // A transparent backing still transmits the page through the lens.
    // Return premultiplied light, including on partially covered pixels.
    let sky=mix(vec3f(0.98,0.99,1.),vec3f(0.045,0.09,0.18),dark);
    // As the lens moves in front of the ink, protect the extremes from
    // the resting contrast clamp. Otherwise the first raised frame paints
    // white glyphs gray, and black glyphs disappear into the bright rail.
    let luma=dot(rgb,vec3f(0.213,0.715,0.072));
    let ink=select(0.,smoothstep(0.53,0.81,mix(1.-luma,luma,dark)),lift>0.01);
    let surface=mix(max(vec3f(0.),graded+guard),rgb,ink);
    let body=mix(sky,surface,src.a)+color;
    let gleam=clamp(max(max(color.r,color.b),color.g),0.,1.);
    let coverage=1.-(1.-src.a)*(1.-tint)*(1.-shade)*(1.-shine)*(1.-gleam);
    var c=mix(body*(1.-shade)*(1.-0.92*returned*fringe),vec3f(1.),shine);
    c=clamp(c,vec3f(0.),vec3f(1.));
    if !encoded { c=c*c; }
    let opacity=alpha*coverage;
    return vec4f(c*opacity,opacity);
}

// Liquid Home Optics.kt in logical points. The face is a single transmitted
// sample. Only the curved lip pays for the directional color separation.
if pane.material.y <= -1. && pane.material.w <= 0. {
    let depth=select(pane.material.x,0.68,pane.material.w==WEB_PAIR);
    let power=-1.-pane.material.y;
    let dp=pane.geometry.y;
    let short=min(half_size.x,half_size.y);
    let rail=pane.material.w==WEB_RAIL || pane.material.w==WEB_PAIR;
    let bevel=max(0.01,select(min(min(pane.lens.x*0.70,radius*0.84),short*0.70),
        min(min(pane.lens.x,radius*1.05),short*0.86),rail));
    let u=1.-clamp(edge_distance/bevel,0.,1.);
    let lip=u*u/(1.+sqrt(max(0.,1.-u*u)));
    let rel=(pane.contact.xy-input.px)/dp;
    let touch=pane.contact.z*(1.-smoothstep(0.,135.,length(rel)));
    let angle=pane.lighting.x-select(2.09,1.691,rail);
    let ray=vec2f(cos(angle),sin(angle))+rel*(touch*0.022);
    let reflected=dot(normal,ray/max(length(ray),0.001));
    let spec=reflected*reflected*reflected*reflected;
    let focus=max(0.,1.-abs(edge_distance-0.67)*1.34);
    let rim=exp(-max(edge_distance,0.)/1.48);
    let control=pane.material.w == -0.25 || pane.material.w == -1.25;
    let travel=select(min(pane.lens.x*0.63*power,short*0.86),
        min(pane.lens.x*1.52,short*1.12)*power,control);
    let edge_ray=select(lip,0.24*u*u+0.62*lip,control);
    let excursion=select(edge_ray*travel,(0.39*u*u+0.61*lip)*min(bevel*1.18,short*1.12)*power,rail);
    let bend=normal*(excursion+touch*select(1.,min(1.,power),rail));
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
    let v=clamp(local.y/max(2.*half_size.y,0.01)+0.5,0.,1.);
    if rail {
        rgb=web_rail(pane,input.incident,rgb,v,sample_at,crop_min,crop_max);
    }
    let y=dot(rgb,vec3f(0.213,0.715,0.072));
    rgb=clamp(mix(vec3f(y),rgb,pane.lighting.z)*pane.lighting.w,vec3f(0.),vec3f(1.));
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
    if rail {
        c=rgb;
    } else if pane.coat.y>=0. {
        if control {
            let density=clamp(pane.coat.y/0.7,0.,1.42);
            c=mix(rgb,c,density);
        }
    } else {
        c=mix(c,pane.tint.rgb,pane.tint.a*(0.46+depth*0.18));
    }
    var shade=(0.06+0.046*power)*lip*(1.-spec);
    let glow=(0.15*lip+0.32*rim+0.60*focus)*
        (0.11+spec*0.74+0.19*abs(normal.y))*(0.48+power*0.86);
    let inner=(0.05+0.11*power)*lip*max(-reflected,0.);
    var shine=clamp((glow+inner+0.13*touch+rim*touch*0.37)*pane.lens.w,0.,0.98);
    if rail {
        let along=local.x/max(2.*half_size.x,1.);
        let energy=spec*(0.68-0.15*along*reflected+0.012*reflected);
        let edge=clamp((0.6-edge_distance)*dp+0.5,0.,1.);
        let peak=edge*energy*mix(0.59,0.315,dark)*min(1.,pane.lens.w);
        let halo=exp(-max(0.,edge_distance)/2.25);
        let diffuse=halo*(0.028+0.086*energy+touch*0.13)+0.046*max(-reflected,0.)*lip;
        shine=clamp(peak+diffuse*pane.lens.w,0.,1.);
        shade=(1.-spec)*(0.064*halo+0.17*edge)*pane.lighting.y;
    } else if control {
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
