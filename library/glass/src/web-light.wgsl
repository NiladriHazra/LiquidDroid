// Web-only automatic tint. The same 45 probes as the software rail,
// evaluated at the vertices so a large pane does not incur 45 lookups per
// fragment. The flat result carries mean incident RGB and luma deviation.
const WEB_RAIL = -1.375;
const WEB_PAIR = -1.4375;

// A capsule and its independent circular button. Blend signed distances
// before computing the edge light. A gap of exactly merge reaches the
// saddle at the midpoint. Its normal goes smoothly to zero there.
fn web_pair(p:vec2f, half_size:vec2f, pane:Pane) -> vec3f {
    let end=half_size.x-58.-pane.material.x-half_size.y;
    let a=p-vec2f(clamp(p.x,half_size.y-half_size.x,end),0.);
    let b=p-vec2f(half_size.x-29.,0.);
    let rail=half_size.y-length(a);
    let search=29.-length(b);
    let k=pane.coat.z*2.;
    let t=clamp(0.5+0.5*(search-rail)/max(k,0.0001),0.,1.);
    let distance=mix(rail,search,t)+k*t*(1.-t);
    let slope=mix(a/max(length(a),0.001),b/max(length(b),0.001),t);
    return vec3f(slope,distance);
}

fn web_color(source_color:vec3f, pane:Pane) -> vec3f {
    if pane.geometry.w>0.5 { return source_color; }
    return sqrt(max(source_color,vec3f(0.)));
}

fn web_incident(pane:Pane) -> vec4f {
    if (pane.material.w!=WEB_RAIL && pane.material.w!=WEB_PAIR) || pane.coat.y<=0. { return vec4f(0.); }
    let lo=max(max(pane.rect.xy,pane.clip.xy),vec2f(0.))+0.5;
    let hi=max(lo,min(min(pane.rect.xy+pane.rect.zw,pane.clip.zw),pane.window.xy)-0.5);
    let weights=vec3f(0.213,0.715,0.072);
    var colors=vec3f(0.);
    var moments=vec2f(0.);
    for (var j=1; j<6; j++) {
        for (var i=1; i<10; i++) {
            let local=vec2f(f32(i)/10.,f32(j)/6.);
            let uv=clamp(pane.rect.xy+local*pane.rect.zw,lo,hi)/pane.window.xy;
            let color=web_color(read_source(uv).rgb,pane);
            let grey=vec3f(dot(color,weights));
            let grade=clamp(mix(grey,color,pane.lighting.z)*pane.lighting.w,vec3f(0.),vec3f(1.));
            let luma=sqrt(dot(grade*grade,weights));
            moments+=vec2f(luma,luma*luma);
            colors+=color;
        }
    }
    let mean=moments/45.;
    let variation=clamp(sqrt(max(0.,mean.y-mean.x*mean.x))/0.345,0.,1.);
    return vec4f(colors/45.,variation);
}

// Accumulate transmitted and reflected light before the final color grade.
// The short, sharp path along the rim stays separate from the diffuse field.
fn web_rail(pane:Pane, incident:vec4f, transmitted:vec3f, v:f32, at:vec2f, lo:vec2f, hi:vec2f) -> vec3f {
    let amount=pane.coat.y;
    if amount<0. { return mix(transmitted,pane.tint.rgb,0.47*pane.tint.a); }
    if amount==0. { return transmitted; }
    let color=incident.rgb;
    let weights=vec3f(0.213,0.715,0.072);
    let level=sqrt(dot(color*color,weights))*pane.lighting.w;
    let dark=pane.material.z>0.5;
    let dye=select(vec3f(0.988,0.992,1.),vec3f(0.031,0.067,0.125),dark);
    if dark!=(level<0.47) {
        return mix(transmitted,dye,min(0.93,amount*select(1.08,0.96,dark)));
    }
    let contrast=incident.a;
    let absorption=select(0.16,0.32+max(0.,pane.lighting.z-1.5)*0.12,dark);
    let density=amount*(absorption+select(0.245,0.32,dark)*contrast);
    let neutral=vec3f(dot(color,vec3f(1./3.)));
    let chroma=(color-neutral)*amount*(0.064+0.37*contrast);
    var reflected=density*dye+chroma;
    if dark {
        let sky=amount*(max(0.,1.-level/0.588)*0.574/max(1.,pane.lighting.w)
            +0.235*max(0.,1.-level/0.682));
        return mix((1.-density)*transmitted+reflected,vec3f(0.62,0.635,0.847),sky*(0.83+0.34*v));
    }
    let haze=amount*contrast*0.37;
    reflected+=color*haze+amount*0.63*min(0.49,1.-level)*(1.-0.14*contrast);
    let frost=clamp((pane.coat.x-1.)/6.,0.,1.);
    let mixed=clamp((contrast-0.18)*1.8,0.,1.)*frost;
    let scatter=amount*mixed;
    let diffusion=amount*(1.-mixed)*frost*clamp(contrast*40.,0.,1.);
    var field=transmitted;
    if diffusion+scatter>0.001 {
        let r=min(16.,pane.coat.x)*pane.geometry.y;
        let dx=vec2f(1.14,0.35)*r;
        let dy=vec2f(-0.36,1.04)*r;
        let inv=1./pane.window.xy;
        let broad=0.25*(read_source(clamp(at+dx,lo,hi)*inv).rgb+read_source(clamp(at-dx,lo,hi)*inv).rgb
            +read_source(clamp(at+dy,lo,hi)*inv).rgb+read_source(clamp(at-dy,lo,hi)*inv).rgb);
        let white=(0.553-0.38*dot(transmitted,weights))*scatter;
        field=transmitted*(1.-0.9*scatter-diffusion)+white+(scatter+diffusion)*web_color(broad,pane);
    }
    reflected=reflected*(1.-mixed)+scatter*((neutral-color)*0.25-0.0157);
    return field*(1.-(density+haze)*(1.-mixed))+reflected;
}
