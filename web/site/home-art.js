// The sample understands the same app scopes as Android Home. Only
// Lists opts into interior styling. No local package or icon is inspected.
export const apps = [
  'Calendar', 'Clock', 'Contacts', 'Lists', 'Notes', 'Colors', 'Weather', 'Places',
  'Photos', 'Timer', 'Favorites', 'Library', 'Sound', 'Files', 'Controls', 'Reminders',
  'Search', 'Music', 'Messages', 'Settings',
]

const colors = [
  '#f65153','#536078','#f19937','#129988','#f3ac16','#ce5aa6','#28a6ee','#32b474',
  '#449cce','#f37d2c','#fb5266','#7660d8','#f35346','#238fe9','#556beb','#988ee8',
  '#0089ea','#ed3e6c','#24b450','#607491',
]

export const pigment = name => colors[apps.indexOf(name)] || '#5373dd'
export function clockHands(time) {
  const h = time.getHours()*30 + time.getMinutes()/2
  const m = time.getMinutes()*6
  return `<g fill="none" stroke-linecap="round" stroke="currentColor">
    <path stroke-width="2.4" transform="rotate(${h} 16 16)" d="M16 17V9.4"/>
    <path stroke-width="1.9" transform="rotate(${m} 16 16)" d="M16 17.3V5.6"/>
  </g><circle cx="16" cy="16" r="1.45" fill="#ff9844"/>`
}

// Two layers of the same symbol let the translucent pack retain its shape
// when the colors of an adaptive icon are replaced by a single tint.
const art = {
  Contacts: '<circle cx="16" cy="10" r="6.5"/><path d="M4 26a12.5 10 0 0 1 24 0c0 4-24 4-24 0" opacity=".84"/>',
  Lists: '<path fill="none" stroke="currentColor" stroke-width="3.2" stroke-linecap="round" d="M13 7h15M13 16h15M13 25h15"/><circle cx="5.5" cy="7" r="2.9"/><circle cx="5.5" cy="16" r="2.9" opacity=".77"/><circle cx="5.5" cy="25" r="2.9" opacity=".53"/>',
  Notes: '<rect opacity=".72" x="4" y="3" width="24" height="6" rx="2.4"/><path fill-rule="evenodd" d="M4 10h24v15q0 4-4 4H8q-4 0-4-4Zm4 4v1.5h16V14Zm0 4.4v1.5h16v-1.5Zm0 4.4v1.5h10v-1.5Z"/>',
  Colors: Array.from({length:6}, (_,i) => `<rect transform="rotate(${i*60} 16 16)" x="10.8" y="1.5" width="10.4" height="15" rx="5.2" opacity="${.5+i*.09}" class="petal-${i}"/>`).join(''),
  Weather: '<circle class="sun" cx="21.5" cy="11" r="7.4" opacity=".84"/><path d="M8 27a6.6 6.6 0 0 1-.4-13.2 8.3 8.3 0 0 1 15.9 2.8A5.2 5.2 0 1 1 25 27Z"/>',
  Places: '<path opacity=".55" d="M2 27 7 15h18l5 12q-14 5-28 0"/><path fill-rule="evenodd" d="M16 2a9.5 9.5 0 0 0-9.5 9.5q0 5 9.5 15Q25.5 16 25.5 11.5A9.5 9.5 0 0 0 16 2Zm0 6a3.5 3.5 0 1 0 .01 7A3.5 3.5 0 0 0 16 8Z"/>',
  Photos: '<path opacity=".65" d="M2 9q0-4 4-4h20q4 0 4 4v14q0 4-4 4H6q-4 0-4-4Z"/><circle cx="10" cy="12" r="3.2"/><path d="m2 23 7-6 4 3 8-9 9 9v3q0 4-4 4H6q-4 0-4-4"/>',
  Timer: '<path fill="none" stroke="currentColor" stroke-linecap="round" stroke-width="2.65" d="M13 3h6m-3 0v4m9.2 2.5 1.5-1.7M5 18a11 11 0 1 0 22 0 11 11 0 1 0-22 0"/><path d="M16 10.5V18l6.6 3.2a7.5 7.5 0 0 0-6.6-10.7"/>',
  Favorites: '<path d="M16 28.5C11 25 2 18 2 11c0-8 10-10 14-3 4-7 14-5 14 3 0 7-9 14-14 17.5"/>',
  Library: '<path d="M2 6q7-3.5 13 0v21q-8-3-13 0Z"/><path opacity=".75" d="M30 6q-7-3.5-13 0v21q8-3 13 0Z"/>',
  Sound: '<path fill="none" stroke="currentColor" stroke-linecap="round" stroke-width="3.1" d="M3 14v4m5.2-8v12m5.2-18v24m5.2-21v18m5.2-14v10m5.2-7v4"/>',
  Files: '<path opacity=".68" d="M2 8q0-3 3-3h6l4 3h12q3 0 3 3v11H2Z"/><rect x="2" y="12" width="28" height="15" rx="3.5"/>',
  Controls: '<path stroke="currentColor" stroke-width="2.6" stroke-linecap="round" d="M4 8h24M4 16h24M4 24h24"/><circle cx="11" cy="8" r="3.7"/><circle cx="21" cy="16" r="3.7"/><circle cx="13" cy="24" r="3.7"/>',
  Reminders: '<path fill-rule="evenodd" d="M16 2a14 14 0 1 0 .01 28A14 14 0 0 0 16 2Zm-7 12-2.2 2.2 7 7 11.4-11.5-2.2-2.2-9.2 9.2Z"/>',
  Search: '<g fill="none" stroke="currentColor" stroke-width="3.5"><circle cx="13.5" cy="13.5" r="9.8"/><path d="m21 21 7 7" stroke-width="4" stroke-linecap="round"/></g>',
  Music: '<path d="M27 5q0-3-2-2L10 6Q8 6 8 8v13c-9 0-8 11 0 8q3-1 3-5V13l13-2.7v8c-10 0-9 11 0 8q3-1 3-5Z"/>',
  Messages: '<path d="M16 3C8 3 1.6 8.2 1.6 15S8 27 16 27q3.5 0 6.5-1.3c1.6 1.6 4.2 3.1 7 3.1q-2.7-3-2.8-6.2A10.5 10.5 0 0 0 30.4 15C30.4 8.2 24 3 16 3"/>',
  Settings: `<g>${Array.from({length:10},(_,i)=>`<rect x="13.8" y="1.5" width="4.4" height="6" rx="1.2" transform="rotate(${i*36} 16 16)"/>`).join('')}</g><circle cx="16" cy="16" r="8.6" fill="none" stroke="currentColor" stroke-width="6"/>`,
  Back: '<path d="M20 6 10 16l10 10" fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>',
  Close: '<path d="m7 7 18 18M7 25 25 7" fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round"/>',
  Internet: '<path d="M3 11a19 19 0 0 1 26 0M8 16a12 12 0 0 1 16 0m-11 5a4.5 4.5 0 0 1 6 0" stroke-width="3.4" stroke-linecap="round" fill="none" stroke="currentColor"/><circle cx="16" cy="25" r="1.6"/>',
  Bluetooth: '<path d="M8 9l15 13-7 6V4l7 6L8 23" fill="none" stroke="currentColor" stroke-width="2.7" stroke-linecap="round" stroke-linejoin="round"/>',
  Camera: '<path fill-rule="evenodd" d="M2 12q0-4 4-4h3l3-4h8l3 4h3q4 0 4 4v11q0 4-4 4H6q-4 0-4-4Zm14-2a7 7 0 1 0 .01 14A7 7 0 0 0 16 10Z"/><circle cx="16" cy="17" r="4"/>',
  Notifications: '<path d="M16 2q2 0 2 2v1a9 9 0 0 1 7 9v5l3 5H4l3-5v-5a9 9 0 0 1 7-9V4q0-2 2-2M12 26a4 4 0 0 0 8 0"/>',
  Brightness: `<circle cx="16" cy="16" r="7"/>${Array.from({length:8},(_,i)=>`<rect x="14.9" y="2" width="2.2" height="4.5" rx="1" transform="rotate(${i*45} 16 16)"/>`).join('')}`,
  Volume: '<path d="M3 11h5l8-7v24l-8-7H3Z"/><path d="M20 10q6 6 0 12M24 6q10 10 0 20" stroke="currentColor" stroke-width="2.6" fill="none" stroke-linecap="round"/>',
  Battery: '<rect x="2" y="9" width="25" height="14" rx="4" fill="none" stroke="currentColor" stroke-width="2.4"/><path d="M28.5 12q5 4 0 8zM5 12h15v8H5z"/>',
  Airplane: '<path d="M14 4q2-5 4 0v8l12 7v3l-12-3v6l4 3v2l-6-1-6 1v-2l4-3v-6L2 22v-3l12-7z"/>',
}

export function symbol(name, date = new Date()) {
  let shape = art[name]
  if (name === 'Calendar') {
    shape = `<path opacity=".72" d="M4 9V7q0-4 4-4h16q4 0 4 4v2Z"/><text x="16" y="27" font-size="21" font-weight="670" letter-spacing="-.7" text-anchor="middle">${date.getDate()}</text>`
  } else if (name === 'Clock') {
    shape = '<circle cx="16" cy="16" r="13.2" fill="none" stroke="currentColor" stroke-width="2.1"/>' + clockHands(date)
  }
  return `<svg aria-hidden="true" viewBox="0 0 32 32" fill="currentColor">${shape}</svg>`
}
