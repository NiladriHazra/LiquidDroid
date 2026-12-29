// No bundler or CDN. The same standalone ESM distribution powers the gallery.
import {execFileSync} from 'node:child_process'
import {brotliCompressSync, gzipSync, constants} from 'node:zlib'
import {mkdirSync,cpSync,copyFileSync,writeFileSync,readFileSync,readdirSync,rmSync,renameSync,existsSync,constants as fsConstants} from 'node:fs'
import {dirname,resolve,join} from 'node:path'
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
  if (original.split(anchor).length !== 2) throw Error('Review the Rune accessibility bridge before updating the pin')
  if (!original.includes(addition)) {
    writeFileSync(bridge,original.replace(anchor,anchor+
      "\n        // LiquidDroid adaptation. Refresh only the canvas whose scene was replaced.\n        "+addition))
  }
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
cpSync('static',pkg,{recursive:true})
copyFileSync('site/mark.svg',join(pkg,'mark.svg'))
copyFileSync('../gallery/art/rune_pearl_light.png',join(pkg,'pearl.png'))
copyFileSync('../gallery/art/rune_pearl_dark.png',join(pkg,'ink.png'))
copyFileSync('soft.js',join(pkg,'soft.js'))
copyFileSync('index.js',join(pkg,'index.js'))
copyFileSync('index.d.ts',join(pkg,'index.d.ts'))
copyFileSync('../LICENSE',join(pkg,'LICENSE'))
cpSync('../docs/licenses',join(pkg,'licenses'),{recursive:true})
if(!siteOnly || !existsSync(join(pkg,'licenses/dependencies.tsv')))notices(join(pkg,'licenses'))
copyFileSync('NOTICES.md',join(pkg,'NOTICES.md'))
for(const f of ['react.js','react.d.ts','surface.js','surface.d.ts','surface-core.js','surface-core.d.ts','surface-light.js','surface-lens.js'])copyFileSync('react/'+f,join(pkg,f))
if(existsSync('react-guide.md'))copyFileSync('react-guide.md',join(pkg,'README.md'))
if(existsSync('surface-guide.md'))copyFileSync('surface-guide.md',join(pkg,'surface-guide.md'))
const {name,version,license,peerDependencies,peerDependenciesMeta}=JSON.parse(src('package.json'))
const entry=name=>({types:'./'+name+'.d.ts',default:'./'+name+'.js'})
const exports={'.':entry('index'),'./react':entry('react'),'./surface':entry('surface'),
  './surface-core':entry('surface-core'),'./pearl.png':'./pearl.png','./ink.png':'./ink.png',
  './lagoon.svg':'./lagoon.svg','./mark.svg':'./mark.svg'}
writeFileSync(join(pkg,'package.json'), JSON.stringify({name,version,license,type:'module',exports,types:'./index.d.ts',private:true,peerDependencies,peerDependenciesMeta},null,2))
writeFileSync(join(pkg,'.npmignore'),'*.br\n*.gz\n')
const modules=['lib','scenes','pickers','lists','overlays','binding']
const files=Object.fromEntries(modules.map(key=>[key,src('src/'+key+'.rs')]))
const names=Array.from(files.scenes.split('const NAMES:')[1].split('];')[0].matchAll(/"([a-z-]+)"/g),m=>m[1])
const catalog=components.map(({id,name,group,summary,keywords,symbols,code,source})=>({id,name,group,summary,keywords,symbols,code,source}))
for(const item of catalog) {
  item.react=reactNames[item.id]
  item.initial=reactInitialValues[item.id]
  if(!item.react) throw Error('Missing React export for '+item.id)
}
const ids=catalog.map(c=>c.id)
if (JSON.stringify(ids.sort())!==JSON.stringify(names.sort())) throw new Error('Web catalog differs from Android')
writeFileSync(join(out,'catalog.js'),'export const catalog = '+JSON.stringify(catalog)+'\n')
writeFileSync(join(out,'source.js'),'export const source = '+JSON.stringify(files)+'\n')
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
