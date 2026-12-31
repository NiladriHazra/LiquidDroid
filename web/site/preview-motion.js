// The tour and component grid share a motion preference and a small decoder
// budget. The original still stays mounted while a clip starts and after it
// stops. Neither browsing nor filtering needs a live Rune canvas.
import {glyph} from './glyphs.js'

export function previews(root, preference){
  const reduce=matchMedia('(prefers-reduced-motion: reduce)')
  const listeners=new AbortController(), options={signal:listeners.signal}
  const visible=new Set(), active=new Map(), failed=new Set()
  const buttons=root.querySelectorAll('[data-motion]')
  let paused=preference.paused??(reduce.matches||!!navigator.connection?.saveData)
  let closed=false, blocked=false, timer, preferred

  function stop(shot){
    const video=active.get(shot)
    if(!video)return
    active.delete(shot)
    video.onended=video.onerror=null
    video.pause()
    video.removeAttribute('src')
    video.load()
    video.remove()
  }
  function stopAll(){
    clearTimeout(timer)
    timer=0
    for(const shot of active.keys())stop(shot)
  }
  function schedule(delay=0){
    if(!timer&&!closed&&!paused&&!document.hidden&&!blocked)timer=setTimeout(fill,delay)
  }
  function start(shot){
    const video=document.createElement('video')
    video.muted=true
    video.playsInline=true
    video.setAttribute('aria-hidden','true')
    video.disablePictureInPicture=true
    video.disableRemotePlayback=true
    active.set(shot,video)
    const current=()=>active.get(shot)===video
    function finish(){
      if(!current())return
      // Give previously unseen cards priority over immediate replays.
      visible.delete(shot)
      visible.add(shot)
      video.classList.remove('playing')
      setTimeout(()=>{
        if(current()){stop(shot);schedule(160)}
      },180)
    }
    function error(reason){
      if(!current())return
      if(reason?.name==='NotAllowedError'){
        blocked=true
        playback(true)
      }else if(reason?.name!=='AbortError')failed.add(shot.dataset.sample)
      stop(shot)
      schedule(180)
    }
    const reveal=()=>{if(current())video.classList.add('playing')}
    if(video.requestVideoFrameCallback)video.requestVideoFrameCallback(reveal)
    else video.addEventListener('playing',reveal,{once:true})
    video.onended=finish
    video.onerror=error
    video.src=(shot.hasAttribute('data-tour')?'./tour-clips/':'./clips/')+shot.dataset.sample+'.mp4?v=__MEDIA_VERSION__'
    shot.append(video)
    video.play().catch(error)
  }
  const wide=matchMedia('(min-width: 960px)')
  const capacity=()=>wide.matches?3:2
  wide.addEventListener('change',()=>{
    // Release excess decoders immediately when the frame is narrowed.
    while(active.size>capacity())stop(active.keys().next().value)
    schedule()
  },options)
  function fill(){
    timer=0
    if(closed||paused||document.hidden||blocked)return
    const used=new Set(Array.from(active.keys(),shot=>shot.dataset.sample))
    const choices=Array.from(visible)
    if(preferred && visible.has(preferred))choices.unshift(preferred)
    preferred=undefined
    for(const shot of choices){
      if(active.size>=capacity())break
      const id=shot.dataset.sample
      if(used.has(id)||failed.has(id)||!shot.isConnected)continue
      start(shot)
      used.add(id)
    }
  }
  const observer=new IntersectionObserver(entries=>{
    for(const {target,intersectionRatio} of entries){
      if(!target.isConnected||intersectionRatio<.35){
        visible.delete(target)
        stop(target)
      }else visible.add(target)
    }
    schedule(90)
  },{threshold:[0,.35]})
  function refresh(){
    observer.disconnect()
    visible.clear()
    for(const el of active.keys())if(!el.isConnected)stop(el)
    for(const el of root.querySelectorAll('[data-sample]'))observer.observe(el)
  }
  function playback(value){
    paused=value
    const label=paused?'Play motion':'Pause motion'
    for(const button of buttons){
      button.title=label
      button.setAttribute('aria-label',label)
      button.replaceChildren(glyph(paused?'play':'pause'))
      if(button.matches('.chapters .sample-toggle'))button.append(label)
    }
    if(paused||document.hidden)stopAll()
    else schedule()
  }
  for(const button of buttons)button.onclick=()=>{
    blocked=false
    preference.paused=!paused
    playback(!paused)
    if(!paused){clearTimeout(timer);fill()}
  }
  function prioritize(e){
    if(paused||document.hidden||e.pointerType==='touch')return
    const shot=e.target.closest('.web-card')?.querySelector('[data-sample]')
    if(!shot||active.has(shot)||!visible.has(shot)||failed.has(shot.dataset.sample))return
    preferred=shot
    if(active.size>=capacity())stop(active.keys().next().value)
    schedule(75)
  }
  root.addEventListener('pointerover',prioritize,options)
  root.addEventListener('focusin',prioritize,options)
  document.addEventListener('visibilitychange',()=>document.hidden?stopAll():schedule(),options)
  reduce.addEventListener('change',()=>{
    preference.paused=undefined
    playback(reduce.matches||!!navigator.connection?.saveData)
  },options)
  refresh()
  playback(paused)
  return {refresh,destroy(){
    closed=true
    listeners.abort()
    observer.disconnect()
    stopAll()
  }}
}
