import assert from 'node:assert/strict'
import test from 'node:test'
import { aiExample, artworkFiles, reactExample, surfaceItem } from '../site/snippets.js'
import { adjusted, examples, scenes } from './snippets-fixture.mjs'

test('the generated React and AI snippets use only packaged controls and photos', () => {
  assert.equal(new Set(examples.map(x => x.item.id)).size, 64)
  for (const { item, settings, art, pan, jsx } of examples) {
    const path = item.scene ? 'surface' : 'react'
    assert.ok(jsx.includes('import { ' + item.react) && jsx.includes("from 'liquiddroid-web/" + path + "'"), item.id)
    assert.ok(jsx.includes("from 'liquiddroid-web/" + artworkFiles[art] + "'"), item.id)
    assert.ok(jsx.includes('tint=' + JSON.stringify(settings.tint)), item.id)
    assert.ok(jsx.includes('frost={' + settings.frost + '}'), item.id)
    assert.equal(jsx.includes('merge={'), item.id === 'dock' || item.scene === 'tabs', item.id)
    assert.doesNotMatch(jsx, /blob:|file:\/\/|\/Users\/|127\.0\.0\.1|undefined|NaN/)
    if (!item.scene) {
      const duration = ['timer', 'countdown'].includes(item.id)
      const controlled = duration || item.initial !== undefined
      assert.equal(jsx.includes('value={value}'), controlled, item.id)
      assert.equal(jsx.includes('onChange={setValue}'), controlled, item.id)
      assert.equal(jsx.includes('durationStyle="wheels"'), duration, item.id)
      assert.equal(jsx.includes('colorStyle="sheet"'), item.id === 'color', item.id)
      assert.equal(jsx.includes('surface.pan(' + pan + ')'), pan !== .5, item.id)
      if(['calendar','date','date-time','month-year'].includes(item.id)){
        assert.match(jsx,/now\.getFullYear\(\)/)
        assert.doesNotMatch(jsx,/YYYY|toISOString/)
      }
    }
    const instructions = aiExample(item, settings, art, pan, 'https://example.org/web', 'https://example.org/package.tgz')
    assert.ok(instructions.endsWith(jsx), item.id)
  }
})

test('local photos stay private and leave an explicit replacement path', () => {
  for (const { item } of examples) {
    const jsx = reactExample(item, adjusted, 'file', .23)
    assert.ok(jsx.includes('/my-photo.jpg'), item.id)
    assert.doesNotMatch(jsx, /blob:|file:\/\/|\/Users\//)
  }
})

test('all glass scenes use public exports and retain the exact selected scene in AI text', () => {
  assert.equal(scenes[0].jsx, examples[0].jsx)
  for (const {scene, settings, art, pan, jsx, html} of scenes) {
    const ai = aiExample(surfaceItem, settings, art, pan, 'https://example.org/web', 'https://example.org/package.tgz', scene)
    assert.ok(ai.endsWith(jsx), scene)
    assert.ok(html.includes("from './liquiddroid/surface-core.js'"), scene)
    assert.ok(jsx.includes('backdropPosition={[' + pan + ', ' + pan + ']}'), scene)
    assert.equal(jsx.includes('merge={'), scene === 'tabs', scene)
    assert.equal(jsx.includes('GlassLens'), ['tabs','slider','switch'].includes(scene), scene)
    assert.doesNotMatch(html + jsx, /blob:|file:\/\/|\/Users\/|127\.0\.0\.1|undefined|NaN/)
    assert.doesNotMatch(reactExample(surfaceItem, settings, 'file', pan, scene), /blob:|file:\/\/|\/Users\//)
  }
})

test('photo examples keep solid list backgrounds out of wallpaper navigation',()=>{
  for(const {scene,jsx,html} of scenes.filter(s=>['next','prev','transport','wallpaper'].includes(s.scene))){
    for(const source of [jsx,html]){
      assert.doesNotMatch(source,/grouped\.svg/,scene)
      assert.match(source,/glacier\.webp/,scene)
    }
  }
})
