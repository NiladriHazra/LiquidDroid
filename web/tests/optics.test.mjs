import test from 'node:test'
import assert from 'node:assert/strict'
import {affectedArea,finishSurface,geometry,illuminate} from '../react/surface-light.js'
import {spring,constrainLens} from '../react/surface-lens.js'

test('flicks and immediate reversals stop at the ends of short and long tracks',()=>{
  for(const hz of [25,60,90,120,144])for(const bounce of [.5,1,2]){
    for(const [from,to,reach] of [[0,270,14],[270,0,14],[24,1060,7],[1060,24,7]]){
      for(let held=0;held<10;held++){
        const p=[from],v=[0]
        const dir=Math.sign(to-from)
        let x,dx
        for(let frame=0;frame<2*hz+2*held;frame++){
          const tracking=frame<held
          const target=tracking?to+dir*reach:frame<2*held?from:to
          ;[p[0],v[0]]=spring(p[0],target,v[0],1/hz,bounce,tracking)
          ;[x,dx]=constrainLens(p,v,from,to,reach)
          assert.ok(x>=Math.min(from,to)-reach && x<=Math.max(from,to)+reach)
          assert.ok(Math.abs(dx)<=Math.abs(v[0]))
        }
        assert.equal(x,to)
        assert.equal(dx,0)
        // A resize during capture cannot leave the real spring far away.
        const middle=(from+to)/2
        const [clipped]=constrainLens(p,v,middle,middle,reach)
        assert.ok(Math.abs(clipped-middle)<=reach)
        assert.ok(Math.abs(p[0]-middle)<=2*reach)
        assert.deepEqual(constrainLens(p,v,from,from,0),[from,0])
      }
    }
  }
})

test('repainting one moving glass control matches a full render through a merge and separation',()=>{
  const w=244,h=94,scale=1.25
  const settings={depth:17,zoom:1.07,merge:9,refraction:1.15,dispersion:.37,shine:1.2,
    shadow:.58,frost:8,lightAngle:12,followPointer:false}
  const frame=()=>({width:w,height:h,data:new Uint8ClampedArray(w*h*4)})
  const texture=frame()
  for(let i=0;i<texture.data.length;i++)texture.data[i]=i%4===3?255:(i*143+Math.floor(i/w))%256
  const piece=(x,y,width=54)=>({x,y,w:width,h:52,r:26,shaped:true,color:[16,23,32],alpha:.26})
  let field
  const current=frame()
  for(const [x,y,force] of [[70,20,0],[63,18,.5],[54,19,.95],[54,19,1],[57,19,.8],[72,20,.1],[70,20,0]]){
    const a=piece(1,20),b=piece(x,y),c=piece(175,19)
    if(force)b.contact={x:-.23,y:.57,pressure:force}
    const pieces=[a,b,c]
    const area=field && affectedArea(w,h,field.pieces,pieces,settings.merge*scale)
    if(field){
      assert.ok(area)
      assert.ok(area.right<c.x && area.left>0)
    }
    field=geometry(w,h,scale,pieces,settings,null,null,field,area)
    illuminate(field,texture,current,settings,0,0,0,false,0,0,null,area)
    const fresh=frame()
    const whole=geometry(w,h,scale,pieces,settings)
    illuminate(whole,texture,fresh,settings,0,0,0,false)
    // Transparent pixels can retain invisible color channels on both paths.
    for(let i=0;i<current.data.length;i+=4){
      assert.equal(current.data[i+3],fresh.data[i+3])
      if(!fresh.data[i+3])continue
      for(let j=0;j<3;j++)assert.equal(current.data[i+j],fresh.data[i+j])
    }
  }
})

test('moving lenses keep the same backdrop center at fractional and full resolution',()=>{
  const settings={depth:12,zoom:1,merge:0,refraction:1,dispersion:.7,shine:0,
    shadow:0,frost:0,lightAngle:0,followPointer:false}
  const pixels=(width,height)=>({width,height,data:new Uint8ClampedArray(width*height*4)})
  const texture=pixels(190,144)
  for(let y=0,k=0;y<texture.height;y++)for(let x=0;x<texture.width;x++,k+=4)
    texture.data.set([x,y,0,255],k)
  for(const ratio of [1,1.25,1.6,2]){
    const w=Math.round(128/ratio),h=Math.round(96/ratio)
    const piece={x:0,y:0,w,h,r:h/2,color:[0,0,0],alpha:0}
    const field=geometry(w,h,2/ratio,[piece],settings)
    const frame=pixels(w,h)
    const dirty={top:Math.floor(h*.41),bottom:Math.ceil(h*.59),left:Math.floor(w*.36),right:Math.ceil(w*.64)}
    illuminate(field,texture,frame,settings,0,0,0,false,8,-7,null,dirty,ratio)
    for(let y=dirty.top;y<dirty.bottom;y++)for(let x=dirty.left;x<dirty.right;x++){
      const k=4*(y*w+x)
      assert.ok(Math.abs(frame.data[k]-(94.5+8+(x-(w-1)*.5)*ratio))<=.5001)
      assert.ok(Math.abs(frame.data[k+1]-(71.5-7+(y-(h-1)*.5)*ratio))<=.5001)
      assert.equal(frame.data[k+3],255)
    }
    assert.equal(frame.data[4*((dirty.top-1)*w+dirty.left)+3],0)
  }
})

test('the lifted tab only splits light at the rim and clears on release',()=>{
  const width=184,height=104
  const frame=()=>({width,height,data:new Uint8ClampedArray(width*height*4)})
  const plate=frame()
  for(let i=0;i<plate.data.length;i+=4)plate.data.set([155,155,155,255],i)
  const piece={x:0,y:0,w:width,h:height,r:height/2,color:[0,0,0],alpha:0}
  const draw=(refraction,pressure)=>{
    const settings={depth:20,zoom:1,merge:0,refraction,dispersion:.9,shine:1,
      shadow:.5,frost:0,lightAngle:0,followPointer:false}
    const field=geometry(width,height,2,[piece],settings)
    const chip=frame()
    illuminate(field,plate,chip,settings,0,0,pressure,false,0,0,plate)
    const delta=[]
    for(let y=0;y<height;y++){
      const at=4*(y*width+width/2)
      delta.push(Math.abs(chip.data[at]-chip.data[at+2]))
    }
    return delta
  }
  const raised=draw(1,1)
  assert.ok(Math.max(...raised)>10)
  assert.ok(raised.slice(30,-30).every(d=>d===0))
  assert.ok(draw(0,1).every(d=>d===0))
  assert.ok(draw(1,0).every(d=>d===0))
})

test('a resting Rune lens does not split an already dispersed rail a second time',()=>{
  const w=160,h=88
  const image=()=>({width:w,height:h,data:new Uint8ClampedArray(w*h*4)})
  const source=image()
  for(let y=0,i=0;y<h;y++)for(let x=0;x<w;x++,i+=4)
    source.data.set([(x%7)*37,(y%9)*31,(x+y)%2*215,255],i)
  const paint=(press,refraction,dispersion)=>{
    const settings={navigation:true,depth:16,zoom:1,merge:0,refraction,dispersion,
      shine:0,shadow:0,frost:0,lightAngle:0}
    const piece={x:0,y:0,w,h,r:h/2,color:[0,0,0],alpha:0}
    const field=geometry(w,h,2,[piece],{...settings,refraction:press*refraction})
    const chip=image()
    illuminate(field,source,chip,settings,0,0,press,false,0,0,source)
    return chip.data
  }
  const resting=paint(0,1,0)
  assert.deepEqual(paint(0,1,.8),resting)
  assert.deepEqual(paint(1,0,.8),resting)
  assert.notDeepEqual(paint(1,1,.8),paint(1,1,0))
})

test('a sampled button scatters light like a group and keeps its label readable',()=>{
  const w=64,h=42
  const settings={tint:'auto',tintOpacity:.7,depth:16,zoom:1,merge:0,refraction:1,dispersion:0,
    shine:1,shadow:.5,frost:10,lightAngle:0,followPointer:false}
  const plane=()=>({width:w,height:h,data:new Uint8ClampedArray(w*h*4)})
  const source=plane(),face=plane()
  const component=x=>x<=10.31475?x/3294.6:((x/255+.055)/1.055)**2.4
  const luminance=([r,g,b])=>.2126*component(r)+.7152*component(g)+.0722*component(b)
  const render=(rgb,shaped,previous)=>{
    const piece={x:0,y:0,w,h,r:h/2,shaped}
    for(let k=0;k<source.data.length;k+=4)source.data.set([...rgb,255],k)
    const dark=finishSurface(source,piece,w,h,settings,previous)
    illuminate(geometry(w,h,1,[piece],settings),source,face,settings,0,0,0,false)
    const center=(h/2*w+w/2)*4
    const out=face.data.slice(center,center+3)
    const ink=dark?1:0, back=luminance(out)
    assert.ok((Math.max(ink,back)+.05)/(Math.min(ink,back)+.05)>4.5,rgb.join())
    return {out,dark}
  }
  for(const rgb of [[33,139,184],[180,155,132],[35,39,65],[255,255,255],[0,0,0]]){
    const single=render(rgb,false,true)
    assert.deepEqual(single,render(rgb,true,true))
    assert.equal(single.dark,rgb[1]<100)
    if(rgb[1]<245)assert.ok(luminance(single.out)>luminance(rgb))
  }
})

test('a translucent perimeter stays continuous as the stroke fades and keeps holes clear',()=>{
  const w=80,h=60
  const data=new Uint8ClampedArray(w*h*4)
  for (let y=4;y<h-4;y++) for (let x=4;x<w-4;x++) {
    if (x>=34 && x<=46 && y>=23 && y<=37) continue
    data[(y*w+x)*4+3]=y<10 ? 20+3*x : 255
  }
  const ctx={drawImage(){}, getImageData:()=>({data})}
  const doc={createElement:()=>({getContext:()=>ctx})}
  const mask={naturalWidth:w,naturalHeight:h}
  const piece={x:0,y:0,w,h,r:18}
  const field=geometry(w,h,1,[piece],{depth:20,zoom:1,refraction:1},mask,doc)
  const at=(x,y)=>field.distances[y*w+x]
  assert.ok(at(40,30)<0 && at(25,25)>0)
  for(let x=12;x<68;x++){
    assert.ok(at(x,3)<0)
    assert.ok(at(x,4)>.38 && at(x,4)<.55, [x,at(x,4)].join())
    assert.ok(at(x,7)>2)
  }
})

test('light from adjacent colors stays local without covering an untinted or clear surface',()=>{
  const w=320,h=72
  const settings={tint:'auto',tintOpacity:.7,depth:20,zoom:1,merge:0,refraction:1,dispersion:0,
    shine:1,shadow:.5,frost:10,lightAngle:0,followPointer:false}
  const plane=()=>({width:w,height:h,data:new Uint8ClampedArray(w*h*4)})
  const source=plane(),face=plane()
  const piece={x:0,y:0,w,h,r:36}
  // Two identical dark bands. The left one borders warm light, the
  // right one cool light. A global average makes both samples identical.
  for (let y=0;y<h;y++) for (let x=0;x<w;x++) {
    const light = x<160 ? [255,193,120] : [126,211,255]
    const rgb = Math.abs(x%160-80)<24 ? [20,26,40] : light
    source.data.set([...rgb,255],4*(x+y*w))
  }
  const field=geometry(w,h,1,[piece],settings)
  function render(patch){
    const options={...settings,...patch}
    finishSurface(source,piece,w,h,options,false)
    illuminate(field,source,face,options,0,0,0,false)
    return [80,240].map(x=>{
      const i=4*(x+h/2*w)
      return face.data.slice(i,i+3)
    })
  }
  const [left,right]=render({})
  assert.ok(left[0]>right[0]+20 && right[2]>left[2]+20,[left,right].join())
  for(const patch of [{tintOpacity:0},{frost:0},{adaptive:false},{tint:'#123456'}]){
    const [a,b]=render(patch)
    assert.deepEqual(a,b)
    assert.equal(piece.scatter,0)
    assert.equal(piece.diffusion,0)
  }
  assert.deepEqual(render({}),[left,right])
})

test('ink hysteresis and overrides clear stale light on a reused plate',()=>{
  const p={x:0,y:0,w:1,h:1}
  const update=(v,previous,settings={})=>finishSurface({width:1,height:1,data:[v,v,v,255]},p,1,1,
    {tint:'auto',tintOpacity:.7,...settings},previous)
  assert.equal(update(120,true),true)
  assert.equal(update(120,false),false)
  for(const mode of [{adaptive:false},{tintOpacity:0},{tint:'#884411'}]){
    assert.equal(update(55,false),true)
    assert.ok(p.sky>0)
    assert.ok(p.reflection)
    update(50,false,mode)
    assert.equal(p.sky,0)
    assert.equal(p.reflection,null)
  }
  assert.deepEqual(p.color,[136,68,17])
  assert.equal(update(240,true,{adaptive:false}),true)
  assert.equal(p.level,null)
  update(32,false)
  assert.equal(finishSurface(null,p,1,1,{tintOpacity:.7},false),false)
  assert.equal(p.reflection,null)
  assert.equal(p.sky,0)
})
