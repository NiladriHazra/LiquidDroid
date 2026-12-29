// The course of a browser demo and a consuming project should exercise the
// same package. npm strips file timestamps and writes a reproducible archive.
import {execFileSync} from 'node:child_process'
import {join} from 'node:path'
import {fileURLToPath} from 'node:url'
import {renameSync,readFileSync} from 'node:fs'
const out=fileURLToPath(new URL('./build/site/',import.meta.url))
const cwd=join(out,'liquiddroid')
const [pack]=JSON.parse(execFileSync('npm',['pack','--ignore-scripts','--pack-destination',out,'--json'],{cwd,encoding:'utf8'}))
for (const path of ['react.js','react.d.ts','index.js','soft.js','surface.js','surface-core.js','surface-core.d.ts','pearl.png','ink.png','lagoon.svg','rune_bg.wasm','LICENSE','rune.js']){
  if(!pack.files.some(file=>file.path===path))throw Error('Packaging missed '+path)
}
if(pack.files.some(file=>/\.(?:br|gz)$/.test(file.path)))throw Error('Unexpected compressed duplicate')
const archive=join(out,'liquiddroid-web.tgz')
renameSync(join(out,pack.filename),archive)
console.log('React package · '+(readFileSync(archive).length/1048576).toFixed(2)+' MiB')
