import assert from 'node:assert/strict'
import {runInNewContext} from 'node:vm'
import {spawnSync} from 'node:child_process'
import {copyFileSync,mkdirSync,mkdtempSync,readFileSync,readdirSync,rmSync,writeFileSync} from 'node:fs'
import {tmpdir} from 'node:os'
import {dirname,join} from 'node:path'
import test from 'node:test'

// Exercise both build paths with tiny generated bindings. Never read or modify build/.
test('validate the npm download before switching the served site', {skip:process.platform==='win32'}, t=>{
  const root=mkdtempSync(join(tmpdir(),'liquiddroid-pack-'))
  t.after(()=>rmSync(root,{recursive:true,force:true}))
  const cwd=join(root,'web')
  const put=(name,data='fixture',mode=0o644)=>{
    const path=join(cwd,name)
    mkdirSync(dirname(path),{recursive:true})
    writeFileSync(path,data,{mode})
  }
  for(const name of ['static/Roboto.ttf','static/Roboto-OFL.txt','static/Inter-Regular.ttf','static/Inter-Medium.ttf','static/Inter-SemiBold.ttf','site/index.html','site/mark.svg','static/lagoon.svg','static/glacier.webp','static/grouped.svg','../gallery/art/rune_pearl_light.png',
    '../gallery/art/rune_pearl_dark.png','../docs/licenses/LICENSE','../LICENSE','NOTICES.md',
    'soft.js','spectrum.js','index.js','index.d.ts','src/lib.rs','src/lists.rs','src/pickers.rs','src/overlays.rs',
    'src/binding.rs','react/react.js','react/react.d.ts','react/surface.js','react/surface.d.ts',
    'react/surface-core.js','react/surface-core.d.ts','react/surface-light.js','react/surface-lens.js','react/projection.js'])put(name)
  put('site/collection.js','export const collection=[],category=()=>{},preset=()=>{},searchTerms=()=>{}')
  put('site/examples.js','export const instructions={}')
  put('src/pickers.rs','mod palette;\nmod wheel;\nmod calendar;\nmod duration;')
  put('src/pickers/wheel.rs','const PITCH: u32 = 38;')
  put('src/pickers/calendar.rs','const DAYS: u32 = 7;')
  put('src/pickers/palette.rs','const WHEEL: u32 = 120;')
  put('src/pickers/duration.rs','const STEP: u32 = 5;')
  for(const name of ['pack.mjs','build.mjs','package.json'])copyFileSync(new URL('../'+name,import.meta.url),join(cwd,name))
  put('src/scenes.rs','const NAMES: &[] = [];')
  put('../tools/components/catalog.mjs','export const components=[]')
  put('react/names.mjs','export const reactNames={},reactInitialValues={}')
  put('notices.mjs','export function notices(){}')
  put('../bin/wasm-bindgen',`#!/bin/sh
set -eu
if [ "$1" = --version ]; then echo 'wasm-bindgen 0.2.130'; exit 0; fi
while [ "$1" != --out-dir ]; do shift; done
cd "$2"
mkdir -p snippets/rune-ab/src/platform/web
cat >snippets/rune-ab/src/platform/web/bridge.js <<'BRIDGE'
const instanceId = nextBridgeId++;
listen(a11y, 'focusin', flushA11y);
function applyA11yItem(h, el, item, tag, origin) {
    const semEl = el, semTag = tag;
    if (item.i) semEl.id = item.i; else semEl.removeAttribute('id');
    return item;
}
function focusA11y(h, json) {
    const f = json ? JSON.parse(json) : null;
    return f;
}
BRIDGE
echo "$REPORT" >rune_bg.wasm
cat >snippets/rune-ab/src/platform/web/platform.js <<'PLATFORM'
export function styleInlineCanvas(canvas, specHeight, fitHeight) {
    const props = [
        ['width', '100%'],
    ];
}
export function resolveUrl(url, base) { return new URL(url, base).href; }
PLATFORM
echo fixture >rune.js
`,0o755)
  put('../bin/npm',`#!/usr/bin/env node
const fs=require('node:fs')
const mode=process.env.REPORT
const filename='package.tgz'
const out=process.argv[process.argv.indexOf('--pack-destination')+1]
fs.writeFileSync(require('node:path').join(out,filename),mode)
if(mode==='fail')process.exit(1)
const files=fs.readdirSync('.',{recursive:true}).filter(path=>!path.match(/\\.(gz|br)$/)).map(path=>({path}))
const record={filename,files:mode==='missing'?[]:files}
console.log(JSON.stringify(mode==='array'?[record]:{'liquiddroid-web':record}))
`,0o755)
  const run=(flag,report)=>spawnSync(process.execPath,['build.mjs',flag],{
    cwd,encoding:'utf8',env:{...process.env,PATH:join(root,'bin')+':'+process.env.PATH,
      WASM_BINDGEN:join(root,'bin/wasm-bindgen'),REPORT:report}
  })
  const read=name=>readFileSync(join(cwd,'build/site',name),'utf8')
  const first=run('--bind-only','array')
  assert.equal(first.status,0,first.stderr)
  assert.match(read('source.js'),/mod calendar \{.*const DAYS: u32 = 7;/)
  assert.match(read('source.js'),/mod wheel \{.*const PITCH: u32 = 38;/)
  assert.match(read('source.js'),/mod palette \{.*const WHEEL: u32 = 120;/)
  assert.match(read('source.js'),/mod duration \{.*const STEP: u32 = 5;/)
  put('site/index.html','changed')
  put('index.js','changed')
  for(const [flag,report] of [['--bind-only','fail'],['--site-only','missing']]){
    const result=run(flag,report)
    assert.notEqual(result.status,0)
    if(report==='missing')assert.match(result.stderr,/Packaging missed/)
    assert.deepEqual(readdirSync(join(cwd,'build')),['site'])
    assert.equal(read('index.html'),'fixture')
    assert.equal(read('liquiddroid/index.js'),'fixture')
    assert.equal(read('liquiddroid-web.tgz'),'array')
  }
  const next=run('--site-only','object')
  assert.equal(next.status,0,next.stderr)
  assert.equal(read('index.html'),'changed')
  assert.equal(read('liquiddroid/index.js'),'changed')
  assert.equal(read('liquiddroid/rune_bg.wasm').trim(),'array')
  assert.equal(read('liquiddroid/surface-light.js'),'fixture')
  assert.equal(read('liquiddroid/surface-lens.js'),'fixture')
  assert.equal(read('liquiddroid/projection.js'),'fixture')
  assert.equal(read('liquiddroid/Roboto.ttf'),'fixture')
  assert.equal(read('liquiddroid/licenses/Roboto-OFL.txt'),'fixture')
  const bridge=read('liquiddroid/snippets/rune-ab/src/platform/web/bridge.js')
  assert.equal(bridge.split("function liquidId(").length,2)
  // Run the packaged mirror and focus adapters against the same IDREFs.
  const instance = runInNewContext(bridge+';({applyA11yItem,focusA11y})',{
    nextBridgeId:1, listen(){}, a11y:{}, canvas:{}, flushA11y(){}
  })
  const one={instanceId:1}, two={instanceId:2}
  const day={}, other={}, grid={}
  const entry={i:'day-16',ct:'calendar',ow:'calendar day-16'}
  const item=instance.applyA11yItem(one,day,entry,'button')
  instance.applyA11yItem(two,other,entry,'button')
  instance.applyA11yItem(one,grid,{i:'calendar'},'div')
  assert.notEqual(day.id,other.id)
  assert.equal(item.ct,grid.id)
  assert.equal(item.ow,grid.id+' '+day.id)
  assert.equal(instance.focusA11y(one,JSON.stringify(entry)).ct,grid.id)
  assert.equal(entry.ct,'calendar')
  assert.equal(bridge.split("'liquiddroid-scene'").length,2)
  const resolver=read('liquiddroid/snippets/rune-ab/src/platform/web/platform.js')
  assert.equal(resolver.split('function liquidNeedsWidth(').length,2)
  for (const weight of ['Regular','Medium','SemiBold']){
    const font='Inter-'+weight+'.ttf'
    assert.equal(read('liquiddroid/'+font),'fixture')
    assert.equal(resolver.split(font).length,3)
    assert.ok(resolver.includes("new URL('../../../../../"+font+"', import.meta.url)"))
  }
  assert.equal(read('liquiddroid-web.tgz'),'object')
})
