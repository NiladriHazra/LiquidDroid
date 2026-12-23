import { mkdir, mkdtemp, readFile, writeFile, lstat } from 'node:fs/promises'
import { dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { components } from './catalog.mjs'
import { createHash } from 'node:crypto'

const site=new URL('./',import.meta.url)
const destination=new URL('../build/website/',site)
const files=[
  'index.html','theme.js','assets/mark.svg','assets/hand.webp','assets/alpine.webp','assets/lagoon.webp',
  'assets/sunset.webp','assets/color.webp','assets/time.webp','assets/dock.webp',
  '_headers','robots.txt','404.html',
  ...['site','controls','home','layers','scenes','pickers','device'].flatMap(name=>[name+'.css',name+'.mjs']),
  'catalog.mjs','explorer.mjs','icons.mjs',
  ...components.map(item=>'clips/'+item.id+'.mp4'),
]
if(!process.argv.includes('--local')) files.push('assets/social.jpg')
const revision = createHash('sha256')
const assets = new Map()
for (const name of files) {
  const path = new URL(name,site)
  if (!path.href.startsWith(site.href) || !(await lstat(path)).isFile() || assets.has(name)) throw new Error('Invalid asset '+name)
  const data=await readFile(path)
  if(data.length===0 || data.length>2_000_000) throw new Error('Review size of '+name)
  assets.set(name,data)
  revision.update(name);revision.update(data)
}
const hash=revision.digest('hex').slice(0,12)
// A fresh directory prevents stale or unreviewed assets from previous runs leaking into a deploy.
await mkdir(destination,{recursive:true})
const output=await mkdtemp(fileURLToPath(destination)+hash+'-')
for(const [name,data] of assets) {
  const path=output+'/'+name
  await mkdir(dirname(path),{recursive:true})
  await writeFile(path,data,{flag:'wx'})
}
await writeFile(output+'/build.txt',hash+'\n')
console.log(output)
