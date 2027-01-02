// Exercise exactly the text copied in the React and Copy for AI actions.
import { catalog } from '../build/site/catalog.js'
import { surfaceItems } from '../site/surface-items.js'
import { glassDefaults, pickerStyle } from '../site/controls.js'
import { artworkFiles, domExample, reactExample, surfaceItem } from '../site/snippets.js'

export const defaults = {
  appearance: 'dark', quality: 'auto', ...glassDefaults, opaque: false, reducedMotion: false,
}
export const adjusted = {
  ...defaults, appearance: 'light', tint: '#307ea8', frost: 7.2, tintOpacity: .52,
  quality: 'full', merge: 7.5, brightness: .86, refraction: 1.24, followPointer: true,
}
export const examples = [...surfaceItems, ...catalog].map((item, index) => {
  const base = index % 2 || ['color', 'dock'].includes(item.id) ? adjusted : defaults
  const settings = {...base,...pickerStyle(item.id)}
  const art = item === surfaceItem ? 'lagoon' : Object.keys(artworkFiles)[index % 3]
  const pan = base === adjusted ? .23 : .5
  return { item, settings, art, pan, jsx: reactExample(item, settings, art, pan) }
})

export const scenes = surfaceItems.map(({id,scene}) => {
  const settings = scene === 'plain' || scene === 'tabs' ? defaults : adjusted
  const art = 'lagoon', pan = settings === defaults ? .5 : .23
  return { id, scene, settings, art, pan,
    jsx: reactExample(surfaceItem, settings, art, pan, scene),
    html: domExample(settings, art, pan, scene) }
})
