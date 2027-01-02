import assert from 'node:assert/strict'
import test from 'node:test'
import {brotliDecompressSync,gunzipSync} from 'node:zlib'
import {readFileSync} from 'node:fs'
import {catalog} from '../build/site/catalog.js'
import {source} from '../build/site/source.js'
import {htmlExample,instructions,rustFile,rustLine,caption} from '../site/examples.js'
import {reactExample} from '../site/snippets.js'
import {controlReplay,optics,summarize} from '../build/site/liquiddroid/index.js'

test('each Android example has one live preview, an integrator example and all three code tabs',()=>{
  const ids=catalog.map(({id})=>id)
  const file=readFileSync(new URL('../index.d.ts',import.meta.url),'utf8')
  const types=[...file.split('\n').find(line=>line.startsWith('export type Component =')).matchAll(/"([a-z-]+)"/g)].map(m=>m[1])
  assert.equal(new Set(ids).size,51)
  assert.deepEqual(types,ids)
  assert.deepEqual(Object.keys(instructions).sort(),[...ids].sort())
  for(const example of catalog){
    const {id}=example
    assert.ok(rustLine(source[rustFile(id)],id)>=0,id+' Rust')
    assert.ok(example.code.trim(),id+' Compose')
    const sample=htmlExample(example)
    assert.ok(sample.includes("component: '"+id+"'"),id+' web')
    assert.ok(sample.includes('./liquiddroid/index.js'))
    assert.ok(sample.includes('surface.close()'))
  }
})
test('user settings travel with the snippet, local files stay private',()=>{
  const sample=htmlExample(catalog[0],{appearance:'light',quality:'full',opaque:true,reducedMotion:true,art:'lagoon'})
  for(const key of ['appearance','quality','opaque','reducedMotion','backdrop'])assert.ok(sample.includes(key+':'))
  assert.ok(!htmlExample(catalog[0],{art:'file'}).includes('backdrop:'))
})
test('automatic tint retains the public lens layout and rejects non-finite opacity',()=>{
  const auto=optics({tint:'auto',tintOpacity:.4})
  assert.equal(auto.length,16)
  assert.deepEqual([...auto.slice(2,6)],[0,0,0,0])
  assert.deepEqual([...optics({tint:'#00ff00',tintOpacity:.5}).slice(2,6)],[0,1,0,.5])
  for(const tint of ['auto','#00ff00']){
    for(const tintOpacity of [Infinity,NaN,Number.MAX_VALUE,'0.5'])assert.throws(()=>optics({tint,tintOpacity}),TypeError)
  }
})
test('friendly values match controls',()=>{
  assert.equal(caption(0,'dock'),'Explore')
  assert.equal(caption(2,'page-control'),'Page 3 of 4')
  assert.equal(caption(60,'countdown'),'01:00')
  assert.equal(caption(.125,'slider'),'13%')
  assert.equal(caption('','search'),'All recordings')
  assert.equal(caption(true,'switch'),'On')
})
test('Mobile recordings, live sample captions and copied React state agree',()=>{
  const mobile={galleryStyle:'mobile'}
  const values={app:false,stepper:2,slider:.3,'adaptive-slider':.5,'volume-slider':.3,select:1,
    editor:'Morning on the coast','wallpaper-layer':0,scaffold:-1,calendar:'2027-06-16','date-time':'2027-06-16T09:30',
    'month-year':'2027-06',wheel:4,time:'09:30',color:'#fe6250','color-well':'#5e30eb'}
  for(const [id,value] of Object.entries(values)){
    const item=catalog.find(x=>x.id===id)
    const react=reactExample(item,mobile,'pearl')
    assert.ok(react.includes('galleryStyle="mobile"'),id)
    assert.ok(react.includes('useState('+JSON.stringify(value)+')'),id)
    assert.ok(htmlExample(item,mobile).includes('galleryStyle: "mobile"'),id)
  }
  assert.equal(caption(0,'dock','mobile'),'Home')
  assert.equal(caption(2,'dock','mobile'),'Audio')
  assert.equal(caption(1,'tab-host','mobile'),'Saved')
  assert.equal(caption(2,'page-control','mobile'),'Big Sur')
  assert.equal(caption('1,0,3,2','reorder','mobile'),'Carmel · Monterey · Morro Bay · Big Sur')
  assert.equal(caption(.5,'adaptive-slider','mobile'),'Auto')
  assert.equal(caption(0,'dock'),'Explore')
})

test('control replays only target live controls with reversible state',()=>{
  const actual=catalog.filter(({id})=>controlReplay(id)).map(({id})=>id)
  assert.deepEqual(actual.sort(),['adaptive-slider','color','dock','scaffold','segments','slider','switch','tab-host','volume-slider'])
  assert.equal(controlReplay('toString'),null)
  assert.match(controlReplay('tab-host','mobile'),/Library and Saved/)
  assert.match(controlReplay('scaffold','mobile'),/tracks/)
  assert.match(controlReplay('adaptive-slider','mobile'),/three/)
  assert.match(controlReplay('tab-host','compact'),/four tabs/)
})
test('timing reports nearest-rank percentiles and rates from the raw intervals',()=>{
  const input=[50,...Array(19).fill(10)]
  const out=summarize(input)
  assert.equal(out.median,10)
  assert.equal(out.p95,10)
  assert.equal(out.duration,240)
  assert.equal(out.callbacksPerSecond,20000/240)
  assert.equal(out.longFrames,1)
  assert.equal(input[0],50)
  input[1]=15
  assert.equal(out.intervals[1],10)
  for(const bad of [[],[Infinity],[0],[-1],[NaN]])assert.throws(()=>summarize(bad),TypeError)
})

test('Brotli and gzip clients receive the same valid Wasm as uncompressed clients',()=>{
  const asset = suffix=>readFileSync(new URL('../build/site/liquiddroid/rune_bg.wasm'+suffix,import.meta.url))
  const raw=asset('')
  assert.ok(WebAssembly.validate(raw))
  assert.ok(brotliDecompressSync(asset('.br')).equals(raw))
  assert.ok(gunzipSync(asset('.gz')).equals(raw))
})
