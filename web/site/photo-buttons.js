// Shared with the examples so that the demo's hit areas, icon paths and
// pressure feedback survive copying into a plain HTML or React project.
export const photoIcons={
  play:'M6 3 21 12 6 21Z',
  pause:'M6 4h4v16H6zM14 4h4v16h-4z',
  heart:'M12 21C9 18 2 13.3 2 8a5.4 5.4 0 0 1 10-2.2A5.4 5.4 0 0 1 22 8c0 5.3-7 10-10 13Z',
  shuffle:'M3 6h2c6 0 8 12 14 12h2l-3 3m3-3-3-3M3 18h2c2.1 0 3.5-2 4.5-3.5M14 9c2-3 3-3 5-3h2l-3-3m3 3-3 3',
  bookmark:'M6 4q0-1.5 2-1.5h8q2 0 2 1.5v17l-6-4.3L6 21Z',
}
export const buttons={
  follow:{label:'Follow',active:'Following'},
  heart:{label:'Like',round:true},
  bookmark:{label:'Bookmark',round:true},
  shuffle:{label:'Shuffle',round:true},
  next:{label:'Next',step:1},
  prev:{label:'Previous',step:-1},
  transport:{label:'Play',active:'Pause'},
}
export const photoCSS=`.glass-action {
  width:min(188px,90%); height:62px; font:460 20px/1.1 'DM Sans',system-ui,sans-serif
}
.glass-action.round { width:62px }
.glass-action button {
  display:flex; align-items:center; justify-content:center; gap:6px; cursor:pointer;
  width:100%; height:100%; padding:0; font:inherit; color:inherit;
  border:0; border-radius:40px; background:none; touch-action:manipulation;
  -webkit-tap-highlight-color:transparent
}
.glass-action button:focus-visible { outline:3px solid #2c94ff; outline-offset:4px }
.glass-action button:active { transform:none }
.glass-action button > * { scale:calc(1 + .075 * var(--glass-press,0)) }
.glass-action .next {
  background:linear-gradient(130deg,#029afff7,#098bfa); color:white;
  box-shadow:inset 0 .65px 1px #fff6,inset 0 -.5px 1px #00174830
}
.glass-action svg { width:31px; height:31px; fill:none; stroke:currentColor;
  stroke-width:2; stroke-linecap:round; stroke-linejoin:round }
.glass-action .transport svg { fill:currentColor; stroke:none; width:28px }
.glass-action [aria-pressed=true] svg { fill:currentColor }
.glass-action .heart[aria-pressed=true] svg { color:#fc395c }
.glass-action .shuffle[aria-pressed=true] svg { fill:none; color:#059df6 }
@media (prefers-reduced-motion:no-preference) {
  .glass-action.round button[aria-pressed=true] svg { animation:glass-select .38s ease-out }
  @keyframes glass-select {
    0% { transform:scale(.82) }
    46% { transform:scale(1.18) }
    76% { transform:scale(.97) }
  }
}
@media (prefers-reduced-motion:reduce) { .glass-action button > * { scale:none } }
@media (forced-colors:active) { .glass-action button { border:1px solid ButtonText } }`

export const plainCSS=`.glass-field { width:min(320px,90%); height:72px }
.glass-field input {
  display:block; width:100%; height:100%; box-sizing:border-box; padding:0 20px;
  text-align:center; font:500 19px/1.2 'DM Sans',system-ui,sans-serif;
  background:transparent; color:inherit; border:0; border-radius:40px; user-select:text
}
.glass-field input::placeholder { color:inherit; opacity:.72 }
.glass-field input:focus-visible { outline:2px solid currentColor; outline-offset:-4px }`

export function singleMarkup(scene){
  if(scene==='plain')return '<div class="glass-field"><input type="text" aria-label="Glass text" autocomplete="off" placeholder="Your content" value="Your content"></div>'
  const {round,label,step}=buttons[scene]
  const path=photoIcons[scene==='transport'?'play':scene]
  const glyph=path?`<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${path}"/></svg>`:''
  return `<div class="glass-action${round?' round':''}">
    <button type="button" class="${scene}"${round?' aria-label="'+label+'"':''}${step?'':' aria-pressed="false"'}>
      ${glyph}${round?'':'<span>'+label+'</span>'}
    </button>
  </div>`
}

// Also printed in the plain HTML example. One listener per instance, no
// shared state between examples, and a timer only while playback is active.
export function bindAction(button, spec, move, report){
  let pressed=false, timer
  function click(){
    if(spec.step){ move(spec.step); return }
    pressed=!pressed
    button.setAttribute('aria-pressed', String(pressed))
    const label=pressed && spec.active ? spec.active : spec.label
    if(spec.active)button.querySelector('span').textContent=label
    if(spec.play){
      clearInterval(timer)
      button.querySelector('path').setAttribute('d', pressed ? spec.pause : spec.play)
      if(pressed){
        move(1)
        timer=setInterval(()=>{ if(!document.hidden)move(1) },3500)
      }
    }
    report(spec.active?label:pressed?'On':'Off')
  }
  button.addEventListener('click',click)
  return { destroy(){
    clearInterval(timer)
    button.removeEventListener('click',click)
  }}
}
export const actionSpec=scene=>scene==='transport'
  ? {...buttons[scene],play:photoIcons.play,pause:photoIcons.pause}
  : buttons[scene]
