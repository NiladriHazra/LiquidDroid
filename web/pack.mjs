// The course of a browser demo and a consuming project should exercise the
// same package. npm strips file timestamps and writes a reproducible archive.
import {execFileSync} from 'node:child_process'
import {basename,dirname,join} from 'node:path'
import {fileURLToPath} from 'node:url'
import {mkdtempSync,renameSync,rmSync,statSync} from 'node:fs'

export function packSite(out) {
  const cwd=join(out,'liquiddroid')
  // Keep partial archives out of the served directory, including standalone runs.
  const temp=mkdtempSync(join(dirname(out),'.pack-'))
  try {
    const report=JSON.parse(execFileSync('npm',['pack','--ignore-scripts','--pack-destination',temp,'--json'],{cwd,encoding:'utf8'}))
    // npm 12 keys the results by package name. Earlier versions return an array.
    const records=Array.isArray(report)?report:Object.values(report)
    const [pack]=records
    if(records.length!==1 || !Array.isArray(pack?.files) || typeof pack.filename!=='string' ||
        basename(pack.filename)!==pack.filename || !pack.filename.endsWith('.tgz'))throw Error('Unexpected npm pack result')
    for (const path of ['react.js','react.d.ts','index.js','soft.js','spectrum.js','surface.js','surface.d.ts',
      'surface-core.js','surface-core.d.ts','surface-light.js','surface-lens.js','pearl.png','ink.png','Inter-Regular.ttf','Inter-Medium.ttf','Inter-SemiBold.ttf','Roboto.ttf','licenses/Roboto-OFL.txt','lagoon.svg','glacier.webp','grouped.svg','mark.svg','rune_bg.wasm','LICENSE','rune.js']){
      if(!pack.files.some(file=>file.path===path))throw Error('Packaging missed '+path)
    }
    if(pack.files.some(file=>/\.(?:br|gz)$/.test(file.path)))throw Error('Unexpected compressed duplicate')
    const archive=join(temp,pack.filename)
    const size=statSync(archive).size
    if(!size)throw Error('Empty npm package')
    renameSync(archive,join(out,'liquiddroid-web.tgz'))
    console.log('React package · '+(size/1048576).toFixed(2)+' MiB')
  } finally {
    rmSync(temp,{recursive:true,force:true})
  }
}

if(process.argv[1]===fileURLToPath(import.meta.url))packSite(fileURLToPath(new URL('./build/site/',import.meta.url)))
