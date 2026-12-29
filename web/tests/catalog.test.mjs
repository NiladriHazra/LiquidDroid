import assert from 'node:assert/strict'
import test from 'node:test'
import {brotliDecompressSync,gunzipSync} from 'node:zlib'
import {readFileSync} from 'node:fs'
import {catalog} from '../build/site/catalog.js'
import {source} from '../build/site/source.js'
import {htmlExample,instructions,rustFile,rustLine,caption} from '../site/examples.js'
import {controlReplay,summarize} from '../build/site/liquiddroid/index.js'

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
test('friendly values match controls',()=>{
  assert.equal(caption(0,'dock'),'Explore')
  assert.equal(caption(2,'page-control'),'Page 3 of 4')
  assert.equal(caption(60,'countdown'),'01:00')
  assert.equal(caption(.125,'slider'),'13%')
  assert.equal(caption('','search'),'All recordings')
  assert.equal(caption(true,'switch'),'On')
})
test('control replays only target live, reversible numeric or Boolean bindings',()=>{
  const actual=catalog.filter(({id})=>controlReplay(id)).map(({id})=>id)
  assert.deepEqual(actual.sort(),['adaptive-slider','dock','scaffold','segments','slider','switch','tab-host','volume-slider'])
  assert.equal(controlReplay('toString'),null)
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
