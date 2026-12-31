// Copy license texts for the precise Wasm target. Do not ship source checkouts.
import {execFileSync} from 'node:child_process'
import {mkdirSync,copyFileSync,writeFileSync,readdirSync} from 'node:fs'
import {join,dirname,resolve} from 'node:path'

export function notices(dest) {
  const metadata=JSON.parse(execFileSync('cargo',[
    'metadata','--locked','--format-version=1','--offline','--filter-platform','wasm32-unknown-unknown'
  ],{encoding:'utf8',maxBuffer:12*1024*1024}))
  const index=[],seen=new Set()
  for(const pkg of metadata.packages) {
    if(!pkg.source)continue
    const name=pkg.name+'-'+pkg.version
    const rune=pkg.source.startsWith('git+https://github.com/anomalyco/rune?')
    const group=rune?'rune':name
    index.push([name,pkg.license,group,pkg.source].join('\t'))
    if(rune && pkg.name==='rune-text-fonts'){
      // Rune loads full faces when the subset can't shape a run, e.g. in
      // Messages. Keep the assets and OFL from the same locked revision.
      const fonts=join(dirname(pkg.manifest_path),'assets')
      for(const weight of ['Regular','Medium','SemiBold']){
        const file='Inter-'+weight+'.ttf'
        copyFileSync(join(fonts,file),join(dest,'..',file))
      }
      copyFileSync(join(fonts,'Inter-LICENSE.txt'),join(dest,'Inter-LICENSE.txt'))
    }
    if(seen.has(group))continue
    seen.add(group)
    const root=rune?resolve(dirname(pkg.manifest_path),'../..'):dirname(pkg.manifest_path)
    const texts=readdirSync(root,{withFileTypes:true}).filter(entry=>
      entry.isFile() && /^(license|licence|notice|copyright|copying|unlicense|third[-_]party[-_]notices)/i.test(entry.name))
    if(!texts.length)throw new Error('Missing notices for '+name)
    const folder=join(dest,group)
    mkdirSync(folder,{recursive:true})
    for(const entry of texts)copyFileSync(join(root,entry.name),join(folder,entry.name))
  }
  writeFileSync(join(dest,'dependencies.tsv'),['Package\tTerms\tNotices\tSource',...index.sort(),''].join('\n'))
}
