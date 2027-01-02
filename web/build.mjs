// No bundler or CDN. The same standalone ESM distribution powers the gallery.
import {execFileSync} from 'node:child_process'
import {createHash} from 'node:crypto'
import {brotliCompressSync, gzipSync, constants} from 'node:zlib'
import {mkdirSync,cpSync,copyFileSync,writeFileSync,readFileSync,readdirSync,rmSync,renameSync,existsSync,constants as fsConstants} from 'node:fs'
import {dirname,resolve,join,relative} from 'node:path'
import {homedir} from 'node:os'
import {fileURLToPath} from 'node:url'
import {notices} from './notices.mjs'
import {packSite} from './pack.mjs'
import {reactNames,reactInitialValues} from './react/names.mjs'
import {components} from '../tools/components/catalog.mjs'

const here = dirname(fileURLToPath(import.meta.url))
process.chdir(here)
const live = resolve('build/site')
const siteOnly = process.argv.includes('--site-only')
const out = resolve('build/site-next')
const pkg = join(out,'liquiddroid')
const wasm = resolve('target/wasm32-unknown-unknown/release/liquiddroid_web.wasm')
const faces=['Inter-Regular.ttf','Inter-Medium.ttf','Inter-SemiBold.ttf']
const cli = process.env.WASM_BINDGEN || 'wasm-bindgen'
const run = (cmd,args) => execFileSync(cmd,args,{stdio:'inherit'})
const src = path => readFileSync(path,'utf8')
const distribution = process.argv.includes('--distribution')
if (siteOnly) {
  // Reuse the bindings without mutating the running preview as we refresh it.
  const bindings=join(live,'liquiddroid')
  if (!existsSync(join(bindings,'rune_bg.wasm'))) throw new Error('Run the full build first')
  rmSync(out,{recursive:true,force:true})
  cpSync(bindings,pkg,{recursive:true,preserveTimestamps:true,mode:fsConstants.COPYFILE_FICLONE})
} else {
  const version = execFileSync(cli,['--version'],{encoding:'utf8'}).trim()
  if (version!=='wasm-bindgen 0.2.130') throw new Error('Install wasm-bindgen-cli 0.2.130 for the pinned Rust bindings')
  if (!process.argv.includes('--bind-only')) {
    // Rust panic locations can include absolute checkout and registry paths.
    const flags=process.env.CARGO_ENCODED_RUSTFLAGS?.split('\x1f') ||
      process.env.RUSTFLAGS?.trim().split(/\s+/) || []
    // Rune's CPU fallback spends most of its time blending neighboring pixels.
    // Retain a scalar build for hosts without WebAssembly SIMD support.
    if (!process.argv.includes('--scalar') && !flags.some(flag=>flag.includes('simd128'))) {
      flags.push('-Ctarget-feature=+simd128')
    }
    flags.push('--remap-path-prefix='+homedir()+'=/builder',
      '--remap-path-prefix='+resolve('..')+'=/liquiddroid')
    process.env.CARGO_ENCODED_RUSTFLAGS=flags.filter(Boolean).join('\x1f')
    run('cargo',['build','--target-dir','target','--locked','--release','--target','wasm32-unknown-unknown'])
  }
  rmSync(out,{recursive:true,force:true})
  mkdirSync(pkg,{recursive:true})
  run(cli,['--remove-name-section','--remove-producers-section','--target','web','--out-name','rune','--out-dir',pkg,wasm])
}
if (!existsSync(join(pkg,'rune_bg.wasm'))) throw new Error('Run the full build first')
// Rune intentionally coalesces rapid control changes in its DOM mirror. A
// scene swap replaces the *entire* control tree. Expose the existing consumer
// flush on this one canvas without changing Rune's scrolling or idle policies.
// Only the generated, MIT-licensed bridge in the distribution is adapted.
{
  const snippets = join(pkg,'snippets')
  const hosts = readdirSync(snippets).filter(name=>/^rune-[0-9a-f]+$/.test(name))
  if (hosts.length !== 1) throw Error('Expected one Rune host in the generated bindings')
  const bridge = join(snippets,hosts[0],'src/platform/web/bridge.js')
  const original = src(bridge)
  const anchor = "listen(a11y, 'focusin', flushA11y);"
  const addition = "listen(canvas, 'liquiddroid-scene', flushA11y);"
  const idAnchor = "if (item.i) semEl.id = item.i; else semEl.removeAttribute('id');"
  // Rune keys are local to an app. A page can mount several copies of
  // that app, each with its own calendar, tabs, list and focus proxies.
  // Apply the same mapping to both ends of aria-controls and aria-owns.
  const focus = 'const f = json ? JSON.parse(json) : null;'
  const scopedFocus = 'const f = json ? liquidRefs(h, JSON.parse(json)) : null;'
  const itemStart = 'function applyA11yItem(h, el, item, tag, origin) {'
  const helpers = String.raw`// LiquidDroid adaptation. Map semantic IDs without changing Rune's cached records.
function liquidId(h, key) {
    const clean = key.replace(/[^a-zA-Z0-9-]/g, c => '_' + c.charCodeAt(0).toString(16) + '_');
    return clean + '--ld-' + h.instanceId;
}
function liquidRefs(h, item) {
    if (!item?.ct && !item?.ow) return item;
    const map = ids => ids?.replace(/\S+/g, key => liquidId(h, key));
    return {...item, ct:map(item.ct), ow:map(item.ow)};
}

`+itemStart+'\n    item = liquidRefs(h, item);'
  // Unnamed focusable controls need a stable path through geometry-only
  // refreshes. Custom actions share their parent path and have no proxy.
  const scoped = `const needsId = !item.ca && item.p && (semTag === 'button' ||
        ['tab', 'tablist', 'spinbutton', 'button', 'gridcell'].includes(item.o));
    if (item.i || needsId) {
        const id = liquidId(h, item.i || 'ld-node-' + item.p);
        if (semEl.id !== id) semEl.id = id;
    } else semEl.removeAttribute('id');`
  const listen = anchor+"\n        // LiquidDroid adaptation. Refresh only the canvas whose scene was replaced.\n        "+addition
  let code=original
  for (const [before,after] of [[anchor,listen],[itemStart,helpers],[focus,scopedFocus],[idAnchor,scoped]]) {
    if (code.split(after).length===2) continue
    if (code.split(before).length!==2 || !original.includes('const instanceId = nextBridgeId++') ||
        original.includes('Keep tab ids local to this canvas')) {
      throw Error('Rebuild the Rune bindings or review the accessibility bridge before updating the pin')
    }
    code=code.replace(before,after)
  }
  if (code!==original) writeFileSync(bridge,code)
}
// Present literal asset URLs to bundlers as well as native browser imports.
// Limit the rewrite to Rune's own three dynamically requested file names.
{
  const dir=join(pkg,'snippets')
  const host=readdirSync(dir).find(name=>/^rune-[0-9a-f]+$/.test(name))
  const platform=join(dir,host,'src/platform/web/platform.js')
  const original=src(platform)
  let code=original
  // A borrowed canvas can be sized by the host stylesheet or a layout
  // container. Rune's unconditional 100% overrides both and can feed a
  // flex item's bitmap width back into its layout on every resize.
  const widthRule="['width', '100%'],"
  const styleStart='export function styleInlineCanvas(canvas, specHeight, fitHeight) {'
  const helper=`// LiquidDroid adaptation. Fill only an otherwise intrinsically sized canvas.
function liquidNeedsWidth(canvas) {
    if (canvas.style.width || canvas.style.inlineSize) return false;
    const css = canvas.computedStyleMap?.().get('width');
    if (css) return String(css) === 'auto';
    // Without Typed OM, distinguish a stylesheet from an intrinsic size
    // before Rune allocates the bitmap, as Rune does for height below.
    const before = getComputedStyle(canvas).width;
    if (before === 'auto') return true;
    const original = canvas.getAttribute('width');
    try {
        canvas.width = canvas.width === 1 ? 2 : 1;
        return getComputedStyle(canvas).width !== before;
    } finally {
        if (original === null) canvas.removeAttribute('width');
        else canvas.setAttribute('width', original);
    }
}

`+styleStart
  const conditional="...(liquidNeedsWidth(canvas) ? [['width', '100%']] : []),"
  if (!code.includes(conditional)) {
    if (code.split(widthRule).length!==2 || code.split(styleStart).length!==2) {
      throw Error('Review the Rune inline canvas styles before updating the pin')
    }
    code=code.replace(styleStart,helper).replace(widthRule,conditional)
  }
  const anchor='export function resolveUrl(url, base) {'
  const prefix=relative(dirname(platform),pkg).replaceAll('\\','/')+'/'
  const urls=faces.map(file=>`    if (url === '${file}') return new URL('${prefix}${file}', import.meta.url).href;`).join('\n')
  if(code.split(anchor).length!==2)throw Error('Review the Rune asset resolver before updating the pin')
  if(!code.includes(urls))code=code.replace(anchor,anchor+
    '\n    // LiquidDroid adaptation. Keep lazy font assets visible to bundlers.\n'+urls)
  if(code!==original)writeFileSync(platform,code)
}
if (distribution || !siteOnly || !['br','gz'].every(ext=>existsSync(join(pkg,'rune_bg.wasm.'+ext)))) {
  const file = join(pkg,'rune_bg.wasm')
  const bytes = readFileSync(file)
  // Spend the extra compression time only when preparing a distribution.
  // Both encodings expand to the exact same validated WebAssembly module.
  const compressed = brotliCompressSync(bytes,{params:{
    [constants.BROTLI_PARAM_QUALITY]:distribution ? 10 : 6,
    [constants.BROTLI_PARAM_SIZE_HINT]:bytes.length,
    [constants.BROTLI_PARAM_LGWIN]:distribution ? 23 : 22,
  }})
  writeFileSync(file+'.br',compressed)
  writeFileSync(file+'.gz',gzipSync(bytes,{level:distribution ? 9 : 6}))
  console.log('WebAssembly '+(bytes.length/1048576).toFixed(2)+' MiB, Brotli '+(compressed.length/1048576).toFixed(2)+' MiB')
}
cpSync('site',out,{recursive:true})
// Version the stills and clips together, including the standalone
// gallery in an extracted package or an embedded Web studio.
const media=createHash('sha256')
for(const folder of ['clips','posters','tour-clips','tour-posters']){
  const dir=join(out,folder)
  if(!existsSync(dir))continue
  for(const path of readdirSync(dir).sort()){
    if(/\.(mp4|webp)$/.test(path))media.update(folder+'/'+path).update(readFileSync(join(dir,path)))
  }
}
const mediaVersion=media.digest('hex').slice(0,12)
for(const file of ['gallery.js','preview-motion.js']){
  const path=join(out,file)
  if(existsSync(path))writeFileSync(path,src(path).replaceAll('__MEDIA_VERSION__',mediaVersion))
}
cpSync('static',pkg,{recursive:true})
copyFileSync('site/mark.svg',join(pkg,'mark.svg'))
copyFileSync('../gallery/art/rune_pearl_light.png',join(pkg,'pearl.png'))
copyFileSync('../gallery/art/rune_pearl_dark.png',join(pkg,'ink.png'))
copyFileSync('soft.js',join(pkg,'soft.js'))
copyFileSync('spectrum.js',join(pkg,'spectrum.js'))
copyFileSync('index.js',join(pkg,'index.js'))
copyFileSync('index.d.ts',join(pkg,'index.d.ts'))
copyFileSync('../LICENSE',join(pkg,'LICENSE'))
cpSync('../docs/licenses',join(pkg,'licenses'),{recursive:true})
copyFileSync('static/Roboto.ttf',join(pkg,'Roboto.ttf'))
copyFileSync('static/Roboto-OFL.txt',join(pkg,'licenses/Roboto-OFL.txt'))
if(!siteOnly || !existsSync(join(pkg,'licenses/dependencies.tsv')) || faces.some(file=>!existsSync(join(pkg,file))))notices(join(pkg,'licenses'))
copyFileSync('NOTICES.md',join(pkg,'NOTICES.md'))
for(const f of ['react.js','react.d.ts','surface.js','surface.d.ts','surface-core.js','surface-core.d.ts','surface-light.js','surface-lens.js','projection.js'])copyFileSync('react/'+f,join(pkg,f))
if(existsSync('react-guide.md'))copyFileSync('react-guide.md',join(pkg,'README.md'))
if(existsSync('surface-guide.md'))copyFileSync('surface-guide.md',join(pkg,'surface-guide.md'))
const {name,version,license,peerDependencies,peerDependenciesMeta}=JSON.parse(src('package.json'))
const entry=name=>({types:'./'+name+'.d.ts',default:'./'+name+'.js'})
const exports={'.':entry('index'),'./react':entry('react'),'./surface':entry('surface'),
  './surface-core':entry('surface-core'),'./pearl.png':'./pearl.png','./ink.png':'./ink.png',
  './lagoon.svg':'./lagoon.svg','./glacier.webp':'./glacier.webp','./grouped.svg':'./grouped.svg','./mark.svg':'./mark.svg'}
writeFileSync(join(pkg,'package.json'), JSON.stringify({name,version,license,type:'module',exports,types:'./index.d.ts',private:true,peerDependencies,peerDependenciesMeta},null,2))
writeFileSync(join(pkg,'.npmignore'),'*.br\n*.gz\n')
const modules=['lib','scenes','pickers','lists','overlays','binding']
const files=Object.fromEntries(modules.map(key=>[key,src('src/'+key+'.rs')]))
// Include nested controls in downloads and the source inspector.
for(const key of ['pickers','scenes'])files[key]=files[key].replace(/^mod ([a-z_]+);$/gm,(_,name)=>{
  const body=src(`src/${key}/${name}.rs`).trimEnd().replace(/^(.+)$/gm,'    $1')
  return `mod ${name} {\n${body}\n}`
})
const names=Array.from(files.scenes.split('const NAMES:')[1].split('];')[0].matchAll(/"([a-z-]+)"/g),m=>m[1])
// Visitors should find the same control by the same title on Mobile and
// Web. Keep the underlying public identifiers and old names searchable.
const titles={
  dock:'Tab bar',
  sheet:'Bottom sheet',
  slider:'Brightness slider',
  message:'Chat bubbles',
  segments:'Segmented control',
  wheel:'City picker',
  menu:'Sort menu',
  'color-well':'Color swatch',
  editor:'Text field',
  button:'Save button',
  'icon-button':'Favorite button',
  'page-control':'Page dots',
  reorder:'Reorder a list',
  select:'Size menu',
  icon:'Labeled icon',
  'tab-host':'Tabbed views',
  scaffold:'Sticky header',
  native:'Soundscape',
  material:'Linked controls',
  progress:'Progress bar',
  badge:'Notification badge',
  'adaptive-slider':'Stepped slider',
  alert:'Confirmation alert',
  'menu-item':'Options menu',
  'menu-separator':'Filter menu',
  host:'Moving background',
  pane:'Glass note',
  wallpaper:'Wallpaper',
  'wallpaper-layer':'Floating panel',
  app:'Dark mode',
  list:'Track list',
  unavailable:'Empty favorites',
  portable:'Frosted glass',
  theme:'Reduced transparency',
}
const catalog=components.map(({id,name,group,summary,keywords,symbols,code,source})=>({id,name,group,summary,keywords,symbols,code,source}))
for(const item of catalog) {
  if(titles[item.id]){
    item.keywords=[item.name,...item.keywords]
    item.name=titles[item.id]
  }
  item.react=reactNames[item.id]
  item.initial=reactInitialValues[item.id]
  if(!item.react) throw Error('Missing React export for '+item.id)
}
const ids=catalog.map(c=>c.id)
if (JSON.stringify(ids.sort())!==JSON.stringify(names.sort())) throw new Error('Web catalog differs from Android')
writeFileSync(join(out,'catalog.js'),'export const catalog = '+JSON.stringify(catalog)+'\n')
writeFileSync(join(out,'source.js'),'export const source = '+JSON.stringify(files)+'\n')
// The landing page needs titles and captions without loading the studio,
// Android source examples, or Rune. Derive its index from the same controls.
const {collection,category,searchTerms,preset}=await import('./build/site-next/collection.js')
const {instructions,mobileInstructions}=await import('./build/site-next/examples.js')
const recordings=collection.map(item=>({
  id:item.id,name:item.name,group:category(item.id),keywords:[searchTerms(item)],
  hint:mobileInstructions[item.id]??instructions[item.id]??item.description,light:preset(item.id,true).appearance==='light',
}))
writeFileSync(join(out,'recordings.js'),'export const recordings = '+JSON.stringify(recordings)+'\n')
// Do not replace the working gallery until its download has also passed validation.
try {
  packSite(out)
  const previous=resolve('build/site-previous')
  rmSync(previous,{recursive:true,force:true})
  if(existsSync(live))renameSync(live,previous)
  try { renameSync(out,live) }
  catch(error) {
    if(existsSync(previous))renameSync(previous,live)
    throw error
  }
  rmSync(previous,{recursive:true,force:true})
} catch(error) {
  rmSync(out,{recursive:true,force:true})
  throw error
}
console.log('Built '+catalog.length+' Rune previews in '+live)
