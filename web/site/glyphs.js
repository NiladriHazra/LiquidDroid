// Original 24-unit strokes. The gallery chrome uses one icon vocabulary.
const strokes = {
 pause:'M8 5v14M16 5v14',
 contact:'M16 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0ZM4 21v-1q0-6 8-6t8 6v1Z',
 folder:'M2 6Q2 4 4 4h5l2 2h9q2 0 2 2v10q0 2-2 2H4q-2 0-2-2ZM2 10h20',
 place:'M19 10q0 5-7 12-7-7-7-12a7 7 0 1 1 14 0ZM14.5 10a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0Z',
 timer:'M20 13.5a8 8 0 1 1-16 0 8 8 0 1 1 16 0ZM12 13.5l3-3M10 2h4m-2 0v3m6 2 2-2',
 wave:'M3 10v4m4.5-8v12M12 3v18m4.5-14v10M21 9v6',
 music:'M10 18V6l11-3v12M10 18q0 3-4 3a3 2.7 0 1 1 0-5.4l4-.6m11 0q0 3-4 3a3 2.7 0 1 1 0-5.4l4-.6',
 gear:'M15.5 12a3.5 3.5 0 1 1-7 0 3.5 3.5 0 1 1 7 0ZM10 2h4l.6 2.6 2.2 1.2 2.6-.8 2 3.5-1.9 1.9v3.2l1.9 1.9-2 3.5-2.6-.8-2.2 1.2L14 22h-4l-.6-2.6-2.2-1.2-2.6.8-2-3.5 1.9-1.9v-3.2L2.6 8.5l2-3.5 2.6.8 2.2-1.2Z',
 menu:'M3 7h18M3 17h18', close:'m5 5 14 14M5 19 19 5',
 search:'M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0Zm-2 5 6 6',
 table:'M3 4h18v16H3zM3 10h18M3 15h18M10 4v16',
 chart:'M4 19V9m8 10V4m8 15v-7',book:'M12 6Q8 3 2 5v14q6-2 10 1 4-3 10-1V5q-6-2-10 1v14',
 sun:'M16.5 12a4.5 4.5 0 1 1-9 0 4.5 4.5 0 1 1 9 0ZM12 1v3m0 16v3M1 12h3m16 0h3M4 4l2 2m12 12 2 2M4 20l2-2M18 6l2-2',
 moon:'M20.8 14.1A9.3 9.3 0 0 1 9.9 3.2 9.3 9.3 0 1 0 20.8 14.1Z',
 left:'m15 5-7 7 7 7',right:'m9 5 7 7-7 7',
 eye:'M1.5 12Q12-3 22.5 12 12 27 1.5 12ZM15 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0Z',
 code:'m7 6-6 6 6 6M17 6l6 6-6 6m-3-15-4 18',
 desktop:'M4 3h16q2 0 2 2v10q0 2-2 2H4q-2 0-2-2V5q0-2 2-2Zm8 14v4m-4 0h8',
 tablet:'M6 2h12q2 0 2 2v16q0 2-2 2H6q-2 0-2-2V4q0-2 2-2Zm5 17h2',
 phone:'M8 2h8q2 0 2 2v16q0 2-2 2H8q-2 0-2-2V4q0-2 2-2Zm3 3h2',
 reset:'M4 9a8.6 8.6 0 1 1-.3 5M4 3v6h6',
 expand:'M3 9V4q0-1 1-1h5m6 0h5q1 0 1 1v5m0 6v5q0 1-1 1h-5m-6 0H4q-1 0-1-1v-5',
 shrink:'M3 9h6V3m6 0v6h6m0 6h-6v6m-6 0v-6H3',
 link:'m10 14 4-4m-2-4 1.5-1.5a4.24 4.24 0 1 1 6 6L16 14q-3 3-6 0m4-4q-3-3-6 0l-3.5 3.5a4.24 4.24 0 1 0 6 6L12 18',
 plus:'M12 4v16M4 12h16',copy:'M11 9h8q2 0 2 2v8q0 2-2 2h-8q-2 0-2-2v-8q0-2 2-2ZM5 15H4q-1 0-1-1V5q0-2 2-2h9q1 0 1 1v1',
 play:'M6.5 4.5 19 12 6.5 19.5Z',download:'M12 3v12m-5-5 5 5 5-5M4 16v4h16v-4',
 grid:'M3 3h7v7H3Zm11 0h7v7h-7ZM3 14h7v7H3Zm11 0h7v7h-7Z',
 layers:'m2 7 10-5 10 5-10 5Zm0 5 10 5 10-5M2 17l10 5 10-5',glass:'M12 2C9 6 4 11 4 15a8 8 0 0 0 16 0c0-4-5-9-8-13ZM8 15q.3 3 3 3',
 photo:'M3 4h18v16H3ZM4 18l6-6 4 3 3-3 4 4M16 9h.1',
 button:'M8 6h8a6 6 0 1 1 0 12H8A6 6 0 1 1 8 6Zm7 4v4m-2-2h4',
 switch:'M8 6h8a6 6 0 1 1 0 12H8A6 6 0 1 1 8 6Zm11 6a3 3 0 1 1-6 0 3 3 0 1 1 6 0Z',
 slider:'M3 8h6m6 0h6m-6 0a3 3 0 1 1-6 0 3 3 0 1 1 6 0ZM3 17h10m6 0h2m-2 0a3 3 0 1 1-6 0 3 3 0 1 1 6 0Z',
 calendar:'M4 5h16v16H4Zm0 5h16M8 2v5m8-5v5m-8 7h1m4 0h2m-7 3h1',
 time:'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0ZM12 7v5l3 2',
 color:'M14 13a6 6 0 1 1-12 3 6 6 0 0 1 12-3Zm-4 0a6 6 0 1 0 12 3 6 6 0 0 0-12-3ZM6 9a6 6 0 1 1 12 0',
 list:'M4 5h.2M4 12h.2M4 19h.2M9 5h12M9 12h12M9 19h12',
 dock:'M2 7h20v10H2Zm4 5h.1m5.9 0h.1m5.9 0h.1',
 bubble:'M3 6q0-2 2-2h14q2 0 2 2v10q0 2-2 2h-9l-6 4v-4q-1 0-1-2Z',
 star:'m12 2 3.1 6.2L22 9l-5 5 1.2 7-6.2-3.3L5.8 21 7 14 2 9l6.9-.8Z',
 check:'m4 12 5 5L20 6',drop:'m6 10 6 6 6-6',
 github:'M8.5 20.8v-2.7c0-.6.1-1.1.5-1.5-3.4-.3-6-1.6-6-6.1q0-2.1 1.5-3.6c-.3-.8-.4-2.4.1-3.4q1.7 0 3.9 1.5a14 14 0 0 1 7 0q2-1.5 3.9-1.5.7 1.8.1 3.4 1.5 1.5 1.5 3.6c0 4.5-2.6 5.8-6 6.1.4.4.6 1 .6 1.8v2.4m-7-1q-3.8.8-4.7-1.4Q3 17 2 17'
}
export function glyph(key) {
 const ns='http://www.w3.org/2000/svg'
 const svg=document.createElementNS(ns,'svg'), path=document.createElementNS(ns,'path')
 for(const [k,v] of Object.entries({viewBox:'0 0 24 24',width:19,height:19,fill:key==='play'?'currentColor':'none',stroke:'currentColor','stroke-width':key==='dock'?2:1.75,'stroke-linecap':'round','stroke-linejoin':'round','aria-hidden':true}))svg.setAttribute(k,v)
 path.setAttribute('d',strokes[key]||strokes.grid)
 svg.append(path)
 return svg
}
const families={
 glass:'glass-surface app theme host pane portable',photo:'wallpaper wallpaper-layer',button:'button icon-button stepper',star:'icon badge',switch:'switch',slider:'slider volume-slider adaptive-slider material',list:'list actions reorder menu menu-item menu-separator swipe',calendar:'calendar month-year date date-time',time:'time timer countdown wheel',color:'color-well color',dock:'dock toolbar segments tab-host page-control',layers:'sheet scaffold native',bubble:'alert popover message',search:'search',reset:'refresh progress',drop:'select',book:'editor'
}
export function iconFor(id){return Object.keys(families).find(k=>families[k].split(' ').includes(id))||'grid'}
