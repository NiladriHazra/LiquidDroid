import assert from 'node:assert/strict'
import {readFileSync,readdirSync} from 'node:fs'
import test from 'node:test'
import {screens} from '../build/site/tour-list.js'
import {catalog} from '../build/site/catalog.js'
import {recordings} from '../build/site/recordings.js'
import {categories,category,collection,featured,preset} from '../build/site/collection.js'
import {artworkFiles} from '../build/site/snippets.js'

test('the gallery versions Web posters and clips with the same build digest',()=>{
  const key=file=>readFileSync(new URL('../build/site/'+file,import.meta.url),'utf8')
    .match(/\?v=([a-f0-9]{12})/)?.[1]
  assert.ok(key('gallery.js'))
  assert.equal(key('gallery.js'),key('preview-motion.js'))
})

test('the Web gallery lists the Rune catalog once and uses shipped artwork',()=>{
  const expected=catalog.map(({id})=>id).sort()
  assert.deepEqual(featured.map(item=>item.id).sort(),expected)
  assert.deepEqual(recordings.map(item=>item.id),collection.map(item=>item.id))
  assert.equal(new Set(recordings.map(item=>item.id)).size,64)
  for(const {id,hint,name} of recordings){
    assert.ok(hint&&name,id)
    assert.ok(categories.includes(category(id)),id)
    assert.ok(artworkFiles[preset(id).art],id)
    assert.ok(artworkFiles[preset(id,true).art],id)
    assert.equal(recordings.find(item=>item.id===id).light,preset(id,true).appearance==='light')
  }
})

test('app screens link to existing components',()=>{
  assert.equal(new Set(screens.map(screen=>screen.id)).size,32)
  for(const {control,id} of screens)assert.ok(collection.some(item=>item.id===control),id)
})

for(const [prefix,entries] of [['',collection],['tour-',screens]]){
  test(`All ${entries.length} ${prefix?'tour screens':'components'} have posters and silent, streamable previews`,()=>{
    checkPreviews(prefix,entries.map(item=>item.id))
  })
}

function checkPreviews(prefix,ids){
  const base=new URL('../build/site/',import.meta.url)
  for(const [folder,extension] of [['posters','webp'],['clips','mp4']]){
    const dir=new URL(prefix+folder+'/',base)
    const files=ids.map(id=>id+'.'+extension).sort()
    assert.deepEqual(readdirSync(dir).filter(f=>f.endsWith('.'+extension)).sort(),files)
    for(const file of files){
      const data=readFileSync(new URL(file,dir))
      if(extension==='webp'){
        assert.equal(data.toString('ascii',0,4),'RIFF',file)
        assert.equal(data.toString('ascii',8,12),'WEBP',file)
        assert.equal(data.toString('ascii',12,16),'VP8 ',file)
        assert.equal(data.readUInt16LE(26),672,file)
        assert.equal(data.readUInt16LE(28),1456,file)
        continue
      }
      // A complete index ahead of the payload allows playback over HTTP
      // before the browser finishes downloading the whole clip.
      assert.equal(data.toString('ascii',4,8),'ftyp',file)
      const index=data.indexOf('moov'), payload=data.indexOf('mdat')
      assert.ok(index>0 && payload>index,file)
      const tracks=data.subarray(index,payload)
      assert.ok(tracks.includes('vide') && !tracks.includes('soun'),file)
      const avc=tracks.indexOf('avc1')
      assert.ok(avc>0,file)
      assert.equal(tracks.readUInt16BE(avc+28),672,file)
      assert.equal(tracks.readUInt16BE(avc+30),1456,file)
      const sizes=tracks.indexOf('stsz')
      assert.ok(sizes>0,file)
      assert.equal(tracks.readUInt32BE(sizes+12),156,file)
    }
  }
}
