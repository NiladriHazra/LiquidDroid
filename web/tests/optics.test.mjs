import test from 'node:test'
import assert from 'node:assert/strict'
import {affectedArea,geometry,illuminate} from '../react/surface-light.js'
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
