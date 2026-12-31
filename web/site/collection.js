import {surfaceItems} from './surface-items.js'
// Match the sequence and category names in the Android gallery. Keep the
// controls themselves in catalog.js, which is generated from the Rune source.
import {catalog} from './catalog.js'

const groups={
  Controls:'slider segments switch editor volume-slider button icon-button stepper icon native material progress badge adaptive-slider',
  Navigation:'dock page-control tab-host scaffold toolbar search',
  Pickers:'calendar color time date-time wheel date color-well timer select month-year countdown',
  'Menus & sheets':'sheet menu alert popover menu-item menu-separator actions',
  Lists:'message swipe reorder refresh list unavailable',
  Glass:'host pane wallpaper wallpaper-layer app portable theme',
}
const sequence=`calendar color dock time date-time sheet slider message
  segments wheel switch date menu color-well editor timer volume-slider button
  icon-button swipe stepper page-control reorder select icon tab-host scaffold
  native material progress badge toolbar search adaptive-slider month-year
  countdown alert popover menu-item menu-separator actions host refresh pane
  wallpaper wallpaper-layer app list unavailable portable theme`.split(/\s+/)
const byId=new Map(catalog.map(item=>[item.id,item]))
export const categories=[...Object.keys(groups),'Web']
const names=new Map(Object.entries(groups).flatMap(([name,ids])=>ids.split(' ').map(id=>[id,name])))
for(const item of surfaceItems)names.set(item.id,item.group)
export const category=id=>names.get(id) ?? 'Glass'
export const featured=sequence.map(id=>byId.get(id)).filter(Boolean)
for(const item of catalog)if(!featured.includes(item))featured.push(item)

// The browser workbench, embedded search and component filter should all
// recognize what visitors can see and do in the live examples.
const actions={
  alert:'delete photo',swipe:'save remove restore',actions:'move recording archive',
  'menu-separator':'filter favorites all tracks clear', 'menu-item':'edit recording move to folder',
}
export function searchTerms(item){
  return [item.id,item.name,item.react,category(item.id),item.group,actions[item.id],
    ...item.keywords,...item.symbols,'Web React JavaScript'].filter(Boolean).join(' ').toLowerCase()
}

export const collection=[...featured,...surfaceItems]
const art={
  pearl:'glass-follow glass-bookmark glass-previous glass-switch calendar slider time wheel button native menu-item refresh wallpaper-layer scaffold toolbar actions color date editor stepper material popover wallpaper search countdown pane',
  ink:'dock sheet switch timer volume-slider icon menu-separator host list progress app date-time segments color-well alert icon-button page-control reorder adaptive-slider portable',
  lagoon:'glass-surface glass-next glass-logo glass-shuffle message menu swipe select tab-host badge month-year unavailable theme',
}
const defaults=new Map(Object.entries(art).flatMap(([name,ids])=>ids.split(' ').map(id=>[id,name])))
// These are the grouped list, ribbon and photo surfaces used by the
// Android FilmNative screens. Plain groups keep list text on a solid field.
const scenes={
  message:'grouped',swipe:'grouped',refresh:'grouped',search:'grouped',
  editor:'glacier',progress:'glacier',reorder:'glacier',
  native:'lagoon',actions:'lagoon','page-control':'lagoon',unavailable:'pearl',popover:'pearl',
  dock:'pearl',segments:'pearl','tab-host':'pearl',scaffold:'grouped',switch:'glacier',
  'icon-button':'glacier','adaptive-slider':'glacier',icon:'pearl',badge:'lagoon',list:'pearl',
  menu:'glacier','menu-separator':'pearl',sheet:'pearl','date-time':'pearl',
}
export function preset(id,mobile=false){
  if(mobile&&Object.hasOwn(scenes,id))return {art:scenes[id],appearance:'light'}
  const art=defaults.get(id) || 'ink'
  return {art,appearance:art==='pearl'?'light':'dark'}
}
