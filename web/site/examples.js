import {artworkFiles} from './snippets.js'
// The preview copy describes the web interactions. Kotlin usage comes from
// the versioned Android catalog, not handwritten approximations of its API.
export const instructions = {
  app: 'Toggle Dark mode to see the glass and its label adapt together.',
  theme: 'Turn on Reduce transparency to give the panel a solid fill.',
  host: 'Move the backdrop behind a stationary lens and watch the light change.',
  pane: 'Tap the glass note to pin it. Tap again to release it.',
  wallpaper: 'Change the light behind the glass. Move from day to dusk to night.',
  'wallpaper-layer': 'Slide the wallpaper under a fixed glass surface.',
  portable: 'Compare solid, frosted and refractive surfaces against the same backdrop.',
  button: 'Save a change and watch the button move through its busy and completed states.',
  icon: 'Tap to cycle through three symbols and their labels.',
  'icon-button': 'Save a favorite with a tap. Tap again to undo.',
  badge: 'Read the notifications to clear the count, or mark them as unread.',
  switch: 'Turn spatial audio on or off. The thumb follows a drag or a tap.',
  slider: 'Drag the thumb to change the brightness. Use the arrow keys for smaller adjustments.',
  'adaptive-slider': 'Adjust the light level and follow the contrast along the track.',
  'volume-slider': 'Set the volume by dragging across the glass track.',
  stepper: 'Set the number of copies, from one to nine.',
  segments: 'Switch between day, week and month with a single sliding selection.',
  material: 'Adjust a preset using a switch, a segmented control and a volume slider.',
  select: 'Choose Small, Medium or Large. A checkmark follows the current size.',
  calendar: 'Choose a day on the calendar or move between months.',
  'month-year': 'Scroll the month and year independently to choose a period.',
  date: 'Set a date by scrolling the wheels. Short months adjust the available days.',
  time: 'Scroll the wheels to set a local time.',
  'date-time': 'Scroll the day, hour, minute and AM or PM to set an appointment.',
  timer: 'Scroll the hours, minutes and seconds to set a duration.',
  countdown: 'Scroll the hours and adjust the minutes in five-minute steps.',
  wheel: 'Spin the wheel to choose a city. Scroll past Vienna to return to Amsterdam.',
  'color-well': 'Tap the swatch to choose an accent color. Tap again or press Escape to close.',
  color: 'Drag to pick a color. Adjust opacity and press + to save it. Close and reopen Colors to keep editing.',
  toolbar: 'Try the recording actions in a compact glass toolbar.',
  dock: 'Tap a tab or drag the glass lens across the dock to switch destinations.',
  'tab-host': 'Move between four collections with the dock or open Search.',
  scaffold: 'Scroll the recordings and switch tabs while the navigation stays in reach.',
  list: 'Scroll the field recordings and choose a track.',
  alert: 'Confirm or cancel deleting a sample photo. Your files stay untouched.',
  sheet: 'Open the recording details and drag the sheet to change its height.',
  menu: 'Choose a sort order from the floating menu.',
  'menu-item': 'Open the recording menu to pick an action.',
  'menu-separator': 'Show all tracks or just favorites. Clear the filter below the divider.',
  native: 'Build a listening preset, then apply it from the same panel.',
  editor: 'Rename the recording in place. The character count follows your edits.',
  swipe: 'Swipe right to save or left to remove a recording. You can also tap a row or use the arrow keys.',
  reorder: 'Drag a track into a new position to change the playing order.',
  progress: 'Prepare a recording. You can cancel while it runs or replay when it finishes.',
  refresh: 'Pull down on the list or choose Refresh to load another recording.',
  message: 'Add a reaction to the conversation.',
  'page-control': 'Move across four views of the backdrop using the page indicator.',
  popover: 'Open the recording format beside the button that reveals it.',
  search: 'Type part of a recording name to filter the list, then clear the search.',
  actions: 'Choose where to move a recording or dismiss the action sheet.',
  unavailable: 'Switch from an empty collection to your recent places.',
}

export const mobileInstructions = {
  host:'Tap the pane to move the backdrop beneath the glass.',
  wallpaper:'Tap the pane to slide it across the wallpaper.',
  'wallpaper-layer':'Tap the floating pane to move it along the backdrop.',
  portable:'Tap the frosted pane to move it from side to side.',
  icon:'Tap the heart to add or remove a favorite.',
  badge:'Open Notifications to clear the dot. Tap again to mark it unread.',
  stepper:'Change the number of copies from one to twelve.',
  'adaptive-slider':'Drag between Soft, Auto and Strong or tap a position.',
  material:'Turn on notifications, then tap Reset to turn them off.',
  toolbar:'Favorite the track from Now playing.',
  'tab-host':'Switch between Library and Saved. Each track remembers its play state.',
  native:'Tap Ocean waves to pause the soundscape. Drag the volume slider or switch playback on again.',
  'page-control':'Tap a postcard or use the dots to visit four stops along the coast.',
  editor:'Rename the album in place.',
  swipe:'Pin a stop with a tap or swipe right. Swipe left to remove it.',
  reorder:'Drag a stop to change the order of your road trip.',
  message:'Tap a message to reply. Tap the reply to dismiss it.',
  progress:'Export the sample video. Cancel the export or replay it after it finishes.',
  refresh:'Pull down on the album or tap Refresh to load another photo.',
  search:'Remove Favorites to see all four places. Open the search button at the bottom, then type to filter the list.',
  unavailable:'Browse places, then tap a stop to mark it as a favorite.',
  list:'Scroll the 18 recordings and tap a track to play or pause.',
  scaffold:'Scroll the field recordings under the Library toolbar.',
  'menu-item':'Open Options to pin a track or add it to favorites.',
  actions:'Move the track to Favorites or Archive, or cancel.',
  popover:'Tap Golden hour to see when to take the photo.',
}
const mobileLabels={
  dock:['Home','Saved','Audio','Settings'], 'tab-host':['Library','Saved'],
  toolbar:['Now playing','Favorite'],icon:['Off','Favorite'],
  'menu-item':['Pin to top','Add to favorites'],menu:['Newest','Oldest','Title'],
  message:['Meet at the beach?','Just before sunset'], 'page-control':['Monterey','Carmel','Big Sur','Morro Bay'],
  list:['Coastline','Sea breeze','Pacific light','Headlands','Driftwood','Blue hour','Low tide','Montara','Cloud cover',
    'Waterline','Harbor lights','Sundown','Afterglow','Offshore','Moonrise','First light','Cove','Fog on the bridge'],
}
const labels = {
  dock:['Explore','Listen','Saved','Library'],
  segments:['Day','Week','Month'],icon:['Sun','Moon','Glass'],
  wallpaper:['Sunset','Dusk','Night'],portable:['Solid','Blur','Lens'],
  wheel:['Amsterdam','Berlin','Copenhagen','Florence','Kyoto','Lisbon','Milan','Oslo','Paris','Prague','Rome','Seoul','Tokyo','Vienna'],
  rooms:['Studio','Hall','Live'],select:['Small','Medium','Large'],menu:['Newest','Oldest','By name'],
  'menu-item':['Favorite','Edit name','Move to folder'],
  'menu-separator':['All tracks','Favorites','Clear filter'],
  actions:['Favorites','Archive','Remove'],message:['Heart','Like','Emphasis'],
  toolbar:['Save','Shuffle','Edit','Share'],
  list:['Alpine lake','Evening tide','Daybreak','Blue hour','Pine forest','Low clouds','Fog bank','Last light'],
}
labels['tab-host']=labels.scaffold=labels.dock

export function caption(value,id,style) {
  if(style==='mobile'){
    if(id==='swipe'||id==='reorder')return value?String(value).split(',').map(v=>mobileLabels['page-control'][v]).join(' · '):'Empty'
    if(id==='native'||id==='material'){
      const [,level,on]=String(value).split(':')
      if(id==='material')return on==='true'?'Notifications on':'Notifications off'
      return (on==='true'?'Ocean waves':'Paused')+' · '+Math.round(level*100)+'%'
    }
    if(id==='search')return value||'Places'
    if(id==='wallpaper'||id==='wallpaper-layer'||id==='portable')return value?'Right':'Left'
    if(id==='scaffold')return mobileLabels.list[value]??'Library'
    if(id==='adaptive-slider')return ['Soft','Auto','Strong'][Math.round(value*2)]
    if(mobileLabels[id]?.[value])return mobileLabels[id][value]
  }
  if (id==='alert') return value?'Deleted':'In album'
  if (typeof value==='boolean') return value?'On':'Off'
  if (id==='stepper') return value===1?'1 copy':value+' copies'
  if (id==='timer' || id==='countdown') {
    const parts=[Math.floor(value/60)%60,value%60]
    if(value>=3600)parts.unshift(Math.floor(value/3600))
    return parts.map(v=>String(v).padStart(2,'0')).join(':')
  }
  if (['slider','volume-slider','adaptive-slider','wallpaper-layer'].includes(id)) return Math.round(value*100)+'%'
  if (id==='page-control') return 'Page '+(value+1)+' of 4'
  if (id==='native' || id==='material') {
    const [room,level,on,applied]=String(value).split(':')
    return labels.rooms[room]+' · '+Math.round(level*100)+'%'+(on==='true'?' · Spatial':'')+(applied==='true'?' · Applied':'')
  }
  if (id==='reorder'||id==='swipe') return value?String(value).split(',').map(v=>labels.list[v]).join(' · '):'Empty'
  if (id==='search') return value||'All recordings'
  if (id==='editor') return value||'Untitled'
  if (typeof value==='string') return value.charAt(0).toUpperCase()+value.slice(1)
  if (value===-1) return 'No selection'
  return labels[id]?.[value]??String(value)
}

export function htmlExample(item,{appearance,opaque,reducedMotion,quality,art,strength,frost,pan,...optics}={}) {
  const lines=[`  component: '${item.id}',`]
  if (appearance==='light') lines.push("  appearance: 'light',")
  if (quality && quality!=='auto') lines.push(`  quality: '${quality}',`)
  if (Number.isFinite(strength) && strength!==.78) lines.push('  strength: '+strength+',')
  if (Number.isFinite(frost) && frost!==2.4) lines.push('  frost: '+frost+',')
  if (opaque) lines.push('  opaque: true,')
  if (reducedMotion) lines.push('  reducedMotion: true,')
  for (const [key,value] of Object.entries(optics)) {
    if (value!==undefined && value!==false && (key!=='merge'||item.id==='dock')) lines.push(`  ${key}: ${JSON.stringify(value)},`)
  }
  if (art && art!=='pearl' && Object.hasOwn(artworkFiles,art)) lines.push(`  backdrop: './liquiddroid/${artworkFiles[art]}',`)
  if (art==='file') lines.push("  // Set backdrop to the URL of your local photo.")
  return `<canvas id="liquid" aria-label="${item.name}"
  style="display:block;width:100%;height:480px"></canvas>

<script type="module">
  import { mount } from './liquiddroid/index.js'

  const surface = await mount(document.querySelector('#liquid'), {
${lines.map(line=>'  '+line).join('\n')}
    onChange(value, component) {
      console.log(component, value)
    },
  })

${Number.isFinite(pan)&&pan!==.5?'  surface.pan('+pan+')\n\n':''}  // Call surface.close() when you remove the canvas.
</script>`
}

// Show the unmodified enclosing method. Match statements in the Rust sources
// stay readable in context and never get reconstructed from display strings.
export function rustFile(id) {
  if ('calendar date time date-time timer countdown month-year wheel color-well color'.split(' ').includes(id)) return 'pickers'
  if ('editor search swipe reorder message progress unavailable scaffold list refresh'.split(' ').includes(id)) return 'lists'
  if ('alert sheet menu menu-item menu-separator actions popover select'.split(' ').includes(id)) return 'overlays'
  return 'scenes'
}

// Some examples share a dispatch arm. Show the operation, not the list of IDs.
export function rustLine(text,id){
  const anchors={menu:'let mut entries = options',list:'fn scaffold(',scaffold:'fn scaffold(',refresh:'fn scaffold(',
    alert:'g.alert_with_role(',popover:'g.popover(',actions:'g.action_sheet(',sheet:'g.bottom_sheet(',select:'"select" =>',
    'menu-item':'if id == "menu-item"','menu-separator':'if id == "menu-separator"'}
  return text.split('\n').findIndex(line=>anchors[id]
    ?line.includes(anchors[id])
    :line.includes('"'+id+'"') && (line.includes('=>')||line.includes('==')))
}

export function highlight(code,text) {
  const frag=document.createDocumentFragment()
  let start=0
  for (const match of text.matchAll(/"[^"\n]*"|'[^'\n]*'|\/\/[^\n]*|\b(?:import|await|from|const|let|fn|mut|pub|self|mod|return|impl|use|var|val|true|false|struct|match|if|else|fun|as|move|enum|async)\b/g)) {
    const span=document.createElement('span')
    span.className=/^["'/]/.test(match[0])?'string':'kw'
    span.textContent=match[0]
    frag.append(text.slice(start,match.index),span)
    start=match.index+match[0].length
  }
  frag.append(text.slice(start))
  code.replaceChildren(frag)
}
