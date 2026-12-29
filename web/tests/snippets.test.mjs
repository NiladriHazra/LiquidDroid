import assert from 'node:assert/strict'
import test from 'node:test'
import { aiExample, artworkFiles, reactExample, surfaceItem } from '../site/snippets.js'
import { adjusted, examples } from './snippets-fixture.mjs'

test('the generated React and AI snippets use only packaged controls and photos', () => {
  assert.equal(new Set(examples.map(x => x.item.id)).size, 52)
  for (const { item, settings, art, pan, jsx } of examples) {
    const path = item === surfaceItem ? 'surface' : 'react'
    assert.ok(jsx.includes("import { " + item.react + " } from 'liquiddroid-web/" + path + "'"), item.id)
    assert.ok(jsx.includes("from 'liquiddroid-web/" + artworkFiles[art] + "'"), item.id)
    assert.ok(jsx.includes('tint=' + JSON.stringify(settings.tint)), item.id)
    assert.ok(jsx.includes('frost={' + settings.frost + '}'), item.id)
    assert.equal(jsx.includes('merge={'), item.id === 'dock', item.id)
    assert.doesNotMatch(jsx, /blob:|file:\/\/|\/Users\/|127\.0\.0\.1|undefined|NaN/)
    if (item !== surfaceItem) {
      assert.equal(jsx.includes('value={value}'), item.initial !== undefined, item.id)
      assert.equal(jsx.includes('onChange={setValue}'), item.initial !== undefined, item.id)
      assert.equal(jsx.includes('surface.pan(' + pan + ')'), pan !== .5, item.id)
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
