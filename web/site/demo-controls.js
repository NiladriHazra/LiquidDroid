// The tour uses the public glass controllers for HTML and the packaged Rune
// widgets for pickers, lists, dialogs and the audio mixer.
function formatted(value){
  const text=String(value)
  if(/^\d{4}-\d\d(-\d\d)?(T\d\d:\d\d)?$/.test(text)){
    const month=text.length===7,time=text.length>10
    const date=new Date(text+(month?'-01':'')+(time?'':'T12:00'))
    if(Number.isFinite(date.getTime()))return date.toLocaleString('en-US',{
      month:'long',year:'numeric',day:month?undefined:'numeric',
      hour:time?'numeric':undefined,minute:time?'2-digit':undefined
    })
  }
  return text
}
const seconds=value=>Math.max(0,Math.ceil(value/1000))
function clock(value){
  const t=seconds(value)
  const minutes=[Math.floor(t/60)%60,t%60]
  if(t>=3600)minutes.unshift(Math.floor(t/3600))
  return minutes.map(n=>String(n).padStart(2,'0')).join(':')
}

export function timer(s){
  if(s.id!=='timer')return
  const {q,on,action,register}=s
  const duration=420000
  let remaining=duration,end,timeout
  function render(){
    const running=end!==undefined
    q('.counter span').textContent=clock(remaining)
    q('.counter circle:last-child').style.strokeDashoffset=1-remaining/duration
    q('[data-click=start]').textContent=running?'Pause':remaining===duration?'Start':'Resume'
    q('[data-click=reset]').textContent=remaining===duration?'Reset':'Cancel'
    q('[data-click=reset]').disabled=remaining===duration&&!running
  }
  function tick(){
    if(end===undefined)return
    remaining=Math.max(0,end-performance.now())
    if(!remaining)end=undefined
    render()
    if(remaining&&!document.hidden)timeout=setTimeout(tick,remaining%1000+15)
  }
  action('start',()=>{
    clearTimeout(timeout)
    if(end!==undefined){remaining=Math.max(0,end-performance.now());end=undefined;render()}
    else{end=performance.now()+(remaining||duration);tick()}
  })
  action('reset',()=>{clearTimeout(timeout);remaining=duration;end=undefined;render()})
  on(document,'visibilitychange',()=>{clearTimeout(timeout);if(!document.hidden)tick()})
  register(()=>clearTimeout(timeout))
  return {
    html:`<div class="counter" role="timer"><svg aria-hidden="true" viewBox="0 0 100 100">
        <circle cx="50" cy="50" r="48"/><circle cx="50" cy="50" r="48" pathLength="1"/>
      </svg><span></span></div>
      <div class="row clock-buttons"><button data-click="reset"></button><button data-click="start"></button></div>
      <p class="note">This timer runs while this screen is open.</p>`,
    init:render,
  }
}

function miniature(pic,icon){
  if(pic==='color')return '<span class="mini-spectrum"></span>'
  if(pic==='slider')return '<span class="mini-switch"></span>'
  if(pic==='calendar')return '<span class="mini-calendar"></span>'
  if(pic==='wave')return '<span class="mini-wave">'+[7,16,13,27,21,36,20,25,17,24,15,9,13,6]
    .map(n=>'<b style="height:'+n+'px"></b>').join('')+'</span>'
  return icon(pic)
}
const cards=[
  ['materials','Materials','layers','pearl'],['mix-console','Controls','slider','#c7e2f4'],
  ['sessions','Pickers','calendar','#f1d9dd'],['colors','Colors','color','#d9eff7'],
  ['lens','Refraction','glass','lagoon'],['mixer','Audio mixer','wave','ink'],
  ['layers','Presentations','list','#f1d9dd'],['morph','Morphing','button','#cddff3'],
  ['hours','Time','time','#ffe1be'],['indicators','Progress','chart','#d2e9d9'],
]

export function library(s){
  const {id,strip,icon,link,q,round,toggle,jump,action,prefs,dark,art}=s
  if(id==='appearance'){
    const sections=[
      [toggle('Reduce transparency','opacity',prefs.opacity),toggle('Reduce motion','reduce',prefs.reduce)],
      [jump('materials','Materials'),jump('light-shift','Adaptive glass'),jump('morph','Button spacing')],
      [jump('mixer','Audio controls'),jump('colors','Accent color'),jump('timer','Timer')],
    ]
    action('Mode',i=>s.changeTheme(i===0?'system':i===2))
    for(const key of ['opacity','reduce'])action(key,v=>s.changePreference(key,!!v))
    return {title:'Settings',html:`<div class="stack settings">
      ${strip('Mode',['System','Light','Dark'],prefs.mode==='system'?0:dark?2:1)}
      ${sections.map(rows=>`<div class="card">${rows.join('')}</div>`).join('')}
    </div>`}
  }
  if(!['index','tabs','catalog-list','find'].includes(id))return
  const find=id==='find'
  let rows=find
  const draw=()=>{
    const query=q('[type=search]').value.toLocaleLowerCase().trim()
    const matches=s.screens.filter(item=>
      [item.name,item.group,item.control,item.hint].join(' ').toLocaleLowerCase().includes(query))
    const host=q('#matches')
    if(!matches.length){
      host.innerHTML='<p class="note">No matching screens.</p>'
      return
    }
    if(rows||query){
      host.className='card'
      host.innerHTML=matches.map(item=>jump(item.id,item.name,item.group)).join('')
      return
    }
    host.className='grid'
    const dark=s.root.dataset.theme==='dark'
    host.innerHTML=cards.map(([key,label,pic,bg])=>{
      const solid=bg.startsWith('#')
      const image=miniature(pic,icon)
      const tone=dark?'#87c8ff':'#1678dd'
      const style=solid?'background-color:'+(dark?'color-mix(in srgb,'+bg+' 16%, #040911)':bg):
        'background-image:url('+art(key==='materials'&&dark?'ink':bg)+')'
      const artBox=`<i aria-hidden="true" style="${style};--tone:${solid?tone:'#fff'}">
        ${solid?image:'<span class="sample-art">'+image+'</span>'}</i>`
      const heading=key==='lens'?'<h2>Live demos</h2>':''
      return heading+link(key,artBox+label,'grid-card')
    }).join('')
  }
  action('layout',(_,btn)=>{
    rows=!rows
    btn.innerHTML=icon(rows?'grid':'list')
    btn.setAttribute('aria-label',rows?'Show grid':'Show list')
    draw()
  })
  return {
    title:find?'Search':'Components',
    toolbar:find?'':round('list','Show list','layout'),
    html:`<label class="field">${icon('search')}<input type="search" aria-label="Search components" placeholder="Search components" autocomplete="off"></label>
      <div id="matches"></div>`,
    themeChanged(){ if(q('#matches').className==='grid')draw() },
    init(){
      const field=q('[type=search]')
      s.on(field,'input',draw)
      s.on(field,'keydown',e=>{
        if(e.key==='Enter')q('#matches a')?.click()
        if(e.key==='Escape')field.blur()
      })
      draw()
    },
  }
}

export function pickers(s){
  const {id,q,canvas,strip,jump,action,icon}=s
  if(id==='colors'||id==='spectrum')return {
    title:'Colors',rail:false,
    settings:{value:id==='spectrum'?'#13068d':'#a4dfff',colorStyle:'sheet'},
    toolbar:'<div class="color-summary"><span></span><output aria-live="polite"></output></div>',
    html:canvas('color',662),
    change(value){
      const [hex]=String(value).split(' ')
      q('.color-summary output').textContent=hex.toUpperCase()
      if(CSS.supports('color',hex))q('.color-summary span').style.background=hex
    },
  }
  if(id==='calendar'){
    const modes=['single','multiple','range']
    let mode=0
    action('Selection',i=>{
      mode=i
      s.engine()?.configure({calendarSelection:modes[mode]})
    })
    action('clear',()=>s.engine()?.setValue(''))
    return {
      html:`${strip('Selection',['Single','Multiple','Range'])}${canvas('calendar',342)}
      <div class="card"><div class="row"><output id="dates" aria-live="polite"></output>
      <button data-click="clear" class="link">Clear selection</button></div></div>`,
      mounted(engine){
        // A slow WebAssembly startup may finish after a mode was selected.
        if(mode)engine.configure({calendarSelection:modes[mode]})
      },
      change(value){
        const dates=String(value).split(/[,/]/).filter(Boolean)
        q('#dates').textContent=mode===2&&dates.length===2
          ? new Intl.DateTimeFormat('en-US',{month:'short',day:'numeric',year:'numeric'})
            .formatRange(...dates.map(day=>new Date(day+'T12:00')))
          : dates.map(formatted).join(' · ')||'Choose a date'
      },
    }
  }
  if(id==='date-time'||id==='hours'){
    const combined=id==='date-time'
    const labels=combined?['Inline','Wheels','Compact']:['Wheels','Compact']
    const type=combined?'datetime-local':'time'
    const height=combined?510:278
    // The DOM is interactive while the shared Wasm module downloads.
    // Apply the latest mode and the latest valid edit in a single update.
    const pending={}
    function configure(patch){
      const engine=s.engine()
      if(engine)engine.configure(patch)
      else Object.assign(pending,patch)
    }
    action('Display',i=>{
      const compact=i===labels.length-1
      const stage=q('.stage')
      stage.hidden=compact
      q('.compact-picker').hidden=!compact
      q('#selection').hidden=compact
      if(combined&&!compact){
        stage.style.height=(i===0?height:260)+'px'
        configure({dateStyle:i===0?'inline':'wheels'})
      }
    })
    return {
      title:combined?'Date & Time':'Time picker',
      html:`${strip('Display',labels)}
        ${canvas(combined?'date-time':'time',height)}
        <output id="selection" class="note" aria-live="polite"></output>
        <label class="row card compact-picker" hidden>Start
          <input type="${type}" required ${combined?'min="1900-01-01T00:00" max="2100-12-31T23:59"':''}>
        </label>
        <div class="card">${combined?jump('months','Month & Year')+jump('calendar','Calendar'):jump('duration','Countdown')}</div>`,
      settings:combined?{dateStyle:'inline'}:{value:'17:32'},
      mounted(engine){
        if(Object.keys(pending).length)engine.configure(pending)
      },
      change(value){
        if(!s.engine()&&pending.value!==undefined)return
        q('#selection').textContent=formatted(value)
        const field=q('.compact-picker input')
        if(field.value!==value)field.value=value
      },
      init(){
        const field=q('.compact-picker input')
        s.on(field,'change',()=>{if(field.checkValidity())configure({value:field.value})})
      },
    }
  }
  const fields={
    months:['Month & Year','month-year',260],
    duration:['Countdown','countdown',453],sessions:['Pickers','date',252],
  }
  if(!fields[id])return
  const [title,type,height]=fields[id]
  const before=id==='sessions'?'<p class="note">Photo session</p>':''
  const after=id==='sessions'?jump('date-time','Start time','5:32 PM')+jump('colors','Event color',icon('color'))+
    jump('calendar','Calendar')+jump('duration','Duration'):
    id==='duration'?jump('timer','Open timer'):''
  return {
    title,
    settings:id==='duration'?{value:9000}:{},
    html:`${before}${canvas(type,height)}<output id="selection" class="note"></output>
      ${after?'<div class="card">'+after+'</div>':''}`,
    change(value){
      const text=id==='duration'?clock(Number(value)*1000):formatted(value)
      q('#selection').textContent=text
    },
  }
}

function range(id,label,value){
  return `<div class="card range"><div class="row"><label for="${id}">${label}</label><output for="${id}">${value}%</output></div>
    <input type="range" id="${id}" min="0" max="100" value="${value}"></div>`
}
function track(s,id){
  const input=s.q('#'+id)
  const update=()=>{
    input.style.setProperty('--fill',input.value+'%')
    s.q('output[for='+id+']').textContent=input.value+'%'
  }
  s.on(input,'input',update)
  update()
}

export function controls(s){
  const {id,q,canvas,strip,toggle,jump,action,button,round,icon}=s
  if(id==='mix-console'||id==='mixer'){
    const mixing=id==='mixer'
    let count=4
    const stepper=`<div class="row"><span>Fade · <output id="fade">4 s</output></span><div class="stepper">
      <button aria-label="Less" data-click="less">−</button><button aria-label="More" data-click="more">+</button></div></div>`
    const room=strip('Room',['Studio','Hall','Live'],mixing?0:2)
    const settings=`<div class="card">${toggle('Spatial audio','spatial',true)}${toggle('Head tracking','tracking')}${stepper}</div>`
    const presets=['Studio','Hall','Live']
    action('less',()=>{count=Math.max(0,count-1);q('#fade').textContent=count+' s'})
    action('more',()=>{count=Math.min(20,count+1);q('#fade').textContent=count+' s'})
    action('Room',i=>{q('#preset').textContent=presets[i]})
    action('spatial',value=>{q('[data-choice=tracking]').disabled=!value})
    return {title:mixing?'Mixer':'Controls',
      html:`<div class="row"><h2>Blue hour</h2><small id="preset">${presets[mixing?0:2]}</small></div>
        ${mixing?canvas('switch',110):settings}
        <h2 class="section">Room</h2>${room}
        <div class="section">${mixing?range('level','Volume',65):range('reverb','Reverb',84)}</div>
        ${mixing?`<div class="card">${jump('menus','Format','Stereo')}${jump('layers','Edit preset')}</div>
        <h2 class="section">Voice isolation</h2>${strip('Voice',['Ambient','Auto','Voice'],1)}`:canvas('volume-slider',155)}`,
      init(){track(s,mixing?'level':'reverb')},
    }
  }
  if(id==='buttons'){
    let count=2
    const set=n=>{count=Math.max(0,n);q('#count').textContent=count}
    action('add',()=>set(count+1))
    action('minus',()=>set(count-1))
    action('reset',()=>set(0))
    return {
      rail:false,
      html:`<div class="row"><h2>Actions</h2><output id="count">2</output></div>
        <div class="stack">
          ${['small','medium','large'].map(size=>button(size[0].toUpperCase()+size.slice(1),'add',size)).join('')}
          ${button('Add one','add','blue')+button('Reset count','reset','red')}
          <h2>Icon buttons</h2><div class="flex">
            <button class="round" aria-label="Remove one" data-click="minus">−</button>
            ${round('plus','Add one item','add')+round('reset','Clear','reset')}
          </div>
        </div>`,
    }
  }
  if(id==='sound'){
    const names=['Music','Radio','Saved']
    action('Section',index=>{q('#source').textContent=names[index]})
    action('Filter',index=>{q('#filter-name').textContent=['Library','Favorites','Recent','Artists'][index]})
    return {title:'Navigation',html:`<div class="stack">
      ${strip('Section',names,2)}
      <div class="card">${jump('mixer','<span id="source">Saved</span>','Expanded')}</div>
      ${strip('Filter',['Library','Favorites','Recent','Artists'])}
      <div class="card">${jump('menus','Toolbar','Default')}</div>
      <h2 id="filter-name">Library</h2>
      ${canvas('button',115)}
      <div class="card">${jump('mix-console','Sound settings',icon('wave'))}</div></div>`}
  }
  if(id==='indicators'){
    const labels=['No recordings','Loading…','No results']
    action('Example',i=>q('#feedback').textContent=labels[i])
    return {title:'Indicators',html:`<div class="card track-info">
      ${icon('music')}<h2>North Pier</h2><p class="caption">Track 4 of 16 · 3:34</p>
      <div class="dots">● ● ● ● ● ● ● ●</div></div>
      <h2 class="section">Download preview</h2>${canvas('progress',176)}
      ${strip('Example',['Empty','Loading','No results'],1)}<p class="note" id="feedback">Loading…</p>`}
  }
}

// Rune shades the canvas itself. Continue the same shade over the rest of
// the screen, including the floating tab bar. Measure its bounds only when
// opening, resizing or scrolling. The ordinary paint only changes opacity.
function modalShade(s){
  let active=false,shade,observer,blocked
  function place(){
    if(!active)return
    const demo=s.root.getBoundingClientRect()
    const stage=s.q('.stage').getBoundingClientRect()
    const top=Math.max(s.q('.page').getBoundingClientRect().top,stage.top)
    shade.style.top=Math.round(top-demo.top)+'px'
    shade.style.bottom=Math.max(0,Math.round(demo.bottom-stage.bottom))+'px'
  }
  return {
    init(){
      shade=document.createElement('div')
      shade.className='modal-shade'
      shade.setAttribute('aria-hidden','true')
      s.root.append(shade)
      blocked=s.all('.rail,.head,.page>:not(.stage)')
      s.on(s.q('.page'),'scroll',place)
      observer=new ResizeObserver(place)
      observer.observe(s.root)
      observer.observe(s.q('.page'))
      s.register(()=>observer.disconnect())
    },
    onDimChange(dim){
      if(s.signal.aborted)return
      if(active!==(dim>0)){
        active=dim>0
        for(const el of blocked)el.inert=active
        place()
      }
      shade.style.opacity=String(dim)
    },
  }
}

export function examples(s){
  const {id,q,canvas,jump,icon}=s
  if(id==='photos')return {
    title:'Lists',html:`<div class="row"><h2>Coast walk</h2>${icon('grid')}</div>
      ${canvas('swipe',246)}<p class="note">Swipe a row to save it or delete it.</p>
      <h2 class="section">Collection</h2><div class="card">
        ${jump('calendar','Date')+jump('colors','Accent color')+jump('index','All albums')}</div>`,
  }
  if(id==='reactions')return {
    title:'Messages',html:`<div class="chat"><span>On my way.</span><span>I saved you a seat.</span></div>
      ${canvas('message',315)}
      <form class="field"><input aria-label="Message" placeholder="New message" maxlength="120"><button aria-label="Send">${icon('right')}</button></form>`,
    init(){
      s.on(q('form'),'submit',event=>{
        event.preventDefault()
        const input=q('form input')
        if(!input.value.trim())return
        const msg=document.createElement('span')
        msg.textContent=input.value
        q('.chat').append(msg)
        input.value=''
      })
    },
  }
  if(id==='menus'||id==='layers'){
    const alert=id==='layers'
    return {...modalShade(s),title:'Presentations',html:`<div class="row"><h2>Blue hour</h2>${icon('star')}</div>
      <div class="card">${jump('mix-console','Room','Studio')+jump('mixer','Output','Headphones')}</div>
      ${canvas(alert?'alert':'menu-item',alert?274:365)}
      <div class="card">${jump(alert?'menus':'layers',alert?'Edit recording':'Sample album')}</div>`}
  }
}
