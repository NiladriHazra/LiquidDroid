import {icon} from './icons.mjs'
import {toggle, range, mountRange, dockMarkup, bindDock, bindSwitch} from './controls.mjs'
import {mountPicker} from './pickers.mjs'

const songs = [
  ['Golden Hour','Sunset Radio','sunset'],
  ['Still Waters','Alpine Sessions','alpine'],
  ['Coastline','Island Radio','lagoon'],
]
const labels = [['Home','home'],['Calendar','calendar'],['Colors','drop'],['Settings','sliders']]
const smallButton = (key,title,symbol) => `<button data-act="${key}" aria-label="${title}">${icon(symbol,20)}</button>`
export function dashboard(root,signal,choose) {
  const screen=root.closest('.screen')
  const fixture=screen.closest('.device-stage')
  let selected=0, track=0, playing=false, elapsed=65, timer, favorite=false, playback=.58, alpine=true, power=true
  let panel
  const teardown=()=>{
    clearInterval(timer)
    panel?.abort()
    fixture.style.removeProperty('--scene')
    screen.style.removeProperty('--tint')
  }
  signal.addEventListener('abort',teardown,{once:true})
  root.innerHTML = `<div class="deck">
    <div class="deck-main"></div>
    <div class="deck-nav">${dockMarkup(labels)}<button class="ld-glass deck-search" aria-label="Search components">${icon('search',23)}</button></div>
  </div>`
  const get=q=>root.querySelector(q)
  const area=get('.deck-main')
  get('.deck-search').addEventListener('click',choose,{signal})
  const media = () => {
    get('[data-act=play]').innerHTML=icon(playing?'pause':'play',25)
    get('[data-act=play]').setAttribute('aria-label',playing?'Pause preview':'Play preview')
    get('.album').src = './assets/'+songs[track][2]+'.webp'
    get('.track b').textContent=songs[track][0]
    get('.track small').textContent=songs[track][1]
    get('.timeline').style.setProperty('--p',elapsed/197*100+'%')
    get('.player').classList.toggle('playing',playing)
    get('[data-act=like]').setAttribute('aria-pressed',favorite)
  }
  function advance(delta) {track=(track+delta+3)%3;elapsed=0;favorite=false;media()}
  function refreshWallpaper() {fixture.style.setProperty('--scene',alpine?'url(./assets/alpine.webp)':'url(./assets/lagoon.webp)')}
  function draw() {
    panel?.abort()
    panel = new AbortController()
    const sub=panel.signal
    clearInterval(timer)
    area.replaceChildren()
    area.dataset.slide = selected
    area.classList.remove('enter')
    if (selected===1 || selected===2) {
      mountPicker(area,selected===1?'calendar':'color',sub)
      return
    }
    if (selected===3) {
      area.innerHTML=`<section class="deck-settings ld-glass">
        <strong>Settings</strong>
        <div>Mountain backdrop ${toggle('Mountain backdrop',alpine)}</div>
        <div>Spatial audio ${toggle('Spatial audio',power)}</div>
        <a href="#/components/switch">View switch code ${icon('next',15)}</a>
      </section>`
      const [first,second]=area.querySelectorAll('[role=switch]')
      bindSwitch(first,sub,v=>{alpine=v;refreshWallpaper()})
      bindSwitch(second,sub,v=>{power=v})
      return
    }
    area.innerHTML = `<div class="deck-grid">
      <section class="weather">
        <button aria-label="Change wallpaper" data-act="wallpaper"><span>${alpine?'Dolomites':'Seychelles'} ${icon('next',14)}</span>
        <b>${alpine?'18':'26'}°</b>
        <i>${icon('sun',20)} Sunny</i></button>
      </section>
      <section class="player ld-glass" aria-label="Music control preview">
        <div class="album-row"><img class="album" width="50" height="50" alt=""><div class="track"><b></b><small></small></div>${smallButton('like','Favorite','heart')}</div>
        <div class="timeline" aria-hidden="true"></div>
        <div class="transport">${smallButton('previous','Previous track','back')}${smallButton('play','Play preview','play')}${smallButton('next','Next track','forward')}</div>
      </section>
      <section class="mix">
        <div class="ld-glass">${range('Volume',Math.round(playback*100),'volume')}</div>
        <div class="ld-glass spatial">${icon('wave',23)} <b>Spatial audio</b>${toggle('Spatial audio',power)}</div>
      </section>
    </div>`
    bindSwitch(get('[role=switch]'),sub,v=>{power=v})
    mountRange(area,sub,i=>{playback=i.valueAsNumber/100})
    area.addEventListener('click',e=>{
      const act=e.target.closest('[data-act]')?.dataset.act
      if (act==='wallpaper') {alpine=!alpine;refreshWallpaper();draw();get('[data-act=wallpaper]').focus({preventScroll:true});return}
      if (act==='previous') advance(-1)
      if (act==='next') advance(1)
      if (act==='like') {favorite=!favorite;media()}
      if (act==='play') {playing=!playing;media();schedule()}
    },{signal:sub})
    function schedule() {
      clearInterval(timer)
      if (playing) timer=setInterval(()=>{
        if(document.hidden)return
        if(++elapsed>197) advance(1)
        else get('.timeline').style.setProperty('--p',elapsed/197*100+'%')
      },1000)
    }
    schedule()
    media()
  }
  bindDock(get('.ld-dock'),signal,i=>{
    selected=i
    draw()
    if (!matchMedia('(prefers-reduced-motion: reduce)').matches) area.animate([{opacity:.3,transform:'translateY(5px)'},{opacity:1,transform:'none'}],{duration:220,easing:'ease-out'})
  })
  draw()
}
