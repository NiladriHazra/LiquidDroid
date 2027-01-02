const clamp=(v,lo,hi)=>Math.max(lo,Math.min(v,hi))

// Use a single scheduled paint for every member of the moving group. The
// group samples its own backdrop, so the surrounding DOM stays selectable.
function spacing(s,box,options){
  const range=s.q('#spacing')
  // Reserve the open footprint once. Move only the outer buttons so the
  // surface keeps one texture and the rest of the page never reflows.
  const buttons=Array.from(box.querySelectorAll('button'))
  box.style.gap=range.max+'px'
  const group=s.groupGlass(box,{...options,merge:25})
  for(const button of buttons)s.glass(button,{borderRadius:50})
  const output=s.q('#distance')
  let from=0,step=0
  function set(n){
    buttons.forEach((button,i)=>{
      button.style.translate=(i-(buttons.length-1)/2)*(n-Number(range.max))+'px'
    })
    range.value=String(n)
    range.style.setProperty('--fill',100*n/42+'%')
    output.textContent=n+' pt'
    const trigger=s.q('[data-click=separate]')
    const label=n<17?'Separate buttons':'Join buttons'
    if(trigger.textContent!==label)trigger.textContent=label
    group.update()
  }
  s.on(range,'input',()=>{
    cancelAnimationFrame(step)
    set(range.valueAsNumber)
  })
  s.action('separate',()=>{
    cancelAnimationFrame(step)
    from=range.valueAsNumber
    const end=from<17?39:1,now=performance.now()
    if(s.settings.reducedMotion||matchMedia('(prefers-reduced-motion: reduce)').matches){set(end);return}
    const animate=time=>{
      const t=clamp((time-now)/480,0,1)
      set(Math.round(from+(end-from)*(.5-.5*Math.cos(Math.PI*t))))
      if(t<1)step=requestAnimationFrame(animate)
    }
    step=requestAnimationFrame(animate)
  })
  s.register(()=>cancelAnimationFrame(step))
  set(range.valueAsNumber)
}
function spaceTools({button}){
  return `<div class="card">
    <div class="row"><label for="spacing">Spacing</label><output id="distance" for="spacing">2 pt</output></div>
    <input type="range" min="0" max="42" value="2" id="spacing">
    </div>${button('Separate buttons','separate','blue')}`
}

function actions(s){
  return `<div class="group">${s.round('plus','Add','add')}${s.round('reset','Reset','reset')}${s.round('star','Favorite','favorite')}</div>`
}
function wireActions(s){
  let count=0
  s.action('add',()=>s.q('#add-count').textContent=++count)
  s.action('reset',()=>{count=0;s.q('#add-count').textContent=''})
  s.action('favorite',(_,btn)=>btn.setAttribute('aria-pressed',String(btn.getAttribute('aria-pressed')!=='true')))
}
const pane=(title,sub,kind)=>`<div class="material-pane ${kind}"><strong>${title}</strong><span class="material-detail">${sub}</span></div>`

export function materials(s){
  const {id,q,all,on,art,theme,root,button,strip,action}=s
  if(!['materials','materials-day','materials-night','surfaces','controls'].includes(id))return
  const day=id==='materials-day',night=id==='materials-night'
  const choices=['pearl','ink','lagoon']
  const body=night?
    pane('Clear','Minimal diffusion','clear')+actions(s)+'<output id="add-count"></output>'+spaceTools(s):
    (day?pane('Regular Medium','Floating controls','medium'):'')+
    pane('Regular Large','Large surfaces','regular')+
    pane(day?'Clear':'Clear Large','Deeper refraction','clear')+
    (day?'':strip('Size',['Small','Medium','Large'],2))
  const footer=night?'':`<div class="flex">${strip('Backdrop',['Pearl','Ink','Lagoon'],choices.indexOf(theme))}${s.round('star','Favorite','favorite')}</div>`
  return {
    keepAppearance:true,
    html:`<div class="stack materials">${body}
      ${button(day?'Glass':'Appearance','appearance')}
      ${button(day?'Glass Prominent':'Fine tune','tune','blue')}
      <div class="card sliders" hidden>
        <label for="frost" class="row">Frost <output>10 px</output></label>
        <input id="frost" type="range" min="0" max="24" value="10">
      </div>
      ${footer}
    </div>`,
    init(){
      const panels=all('.material-pane')
      const opts={backdrop:art(theme),backdropRoot:root,borderRadius:36,interactive:false}
      const layers=panels.map(el=>s.glass(el,{...opts,
        ...el.matches('.clear')?{frost:1,tintOpacity:.17,dispersion:.16}:{frost:17,tintOpacity:.89}}))
      const update=()=>layers.forEach(m=>m.update())
      action('Size',i=>{
        for(const el of panels){
          el.style.height=[101,133,160][i]+'px'
          el.querySelector('strong').textContent=(el.matches('.clear')?'Clear':'Regular')+' '+['Small','Medium','Large'][i]
          el.querySelector('.material-detail').textContent=el.matches('.clear')
            ?'Deeper refraction':['Compact controls','Floating controls','Large surfaces'][i]
        }
        update()
      })
      action('Backdrop',i=>{
        const src=art(choices[i])
        root.style.backgroundImage='url("'+src+'")'
        root.dataset.scene=choices[i]
        if(root.dataset.theme!==(i===0?'light':'dark'))s.fire('theme')
        for(const layer of layers)layer.update({backdrop:src,appearance:root.dataset.theme})
      })
      action('appearance',()=>s.fire('theme'))
      action('tune',(_,el)=>{
        const box=q('.sliders')
        box.hidden=!box.hidden
        el.setAttribute('aria-expanded',String(!box.hidden))
        if(!box.hidden){
          box.scrollIntoView({block:'nearest'})
          q('#frost').focus({preventScroll:true})
        }
      })
      on(q('#frost'),'input',e=>{
        e.target.style.setProperty('--fill',100*e.target.valueAsNumber/24+'%')
        q('.sliders output').textContent=e.target.value+' px'
        for(const layer of layers)layer.update({frost:e.target.valueAsNumber})
      })
      wireActions(s)
      if(night)spacing(s,q('.group'),opts)
    }
  }
}

export function motionStudy(s){
  const {id,q,on,art,root,action,strip}=s
  if(id==='morph')return {
    title:'Morphing',
    html:`<div class="stack"><figure class="art-board">${actions(s)}<output id="add-count"></output></figure>
      ${spaceTools(s)}<p class="note">Adjust the spacing, then add an item or save a favorite.</p></div>`,
    rail:false,
    init(){
      const box=q('figure'),src=art('lagoon')
      box.style.backgroundImage='url("'+src+'")'
      wireActions(s)
      spacing(s,q('.group'),{backdrop:src,backdropRoot:box})
    }
  }
  if(!['lens','light-shift','magnifier'].includes(id))return
  const local=id==='magnifier',adaptive=id==='light-shift'
  return {
    title:local?'Magnifier':'',
    rail:adaptive,
    html:`<figure class="art-board">
      <div class="loupe" tabindex="0" role="group" aria-label="Move lens with arrow keys">${adaptive?'Glass':''}</div>
      ${local?'<strong class="art-caption">Blue hour</strong>':''}
    </figure>
    ${local?`<p class="note">Drag the lens over the image to magnify it.</p>
      <h2 class="section">Caption</h2><label class="field"><input aria-label="Caption" value="Blue hour" maxlength="26"></label>`:
      adaptive?'':strip('Material',['Regular','Clear'],1)}`,
    init(){
      const box=q('figure'),el=q('.loupe'),backdrop=art(local?'ink':s.theme)
      if(local){
        box.style.backgroundImage='url("'+backdrop+'")'
        on(q('input'),'input',e=>{q('.art-caption').textContent=e.target.value})
      }
      const controller=s.glass(el,{backdrop,backdropRoot:local?box:root,
        borderRadius:adaptive?36:200,adaptive:true,followPointer:true,interactive:false,
        zoom:local?1.53:1.15,tintOpacity:adaptive?.67:.14,depth:34,frost:adaptive?11:0,dispersion:.21})
      let x=.5,y=.5,pointer,bounds,w,h,a,b
      const measure=()=>{
        bounds=box.getBoundingClientRect()
        w=box.clientWidth;h=box.clientHeight;a=el.offsetWidth/2;b=el.offsetHeight/2
      }
      const apply=()=>{
        const left=clamp(x*w,a,w-a),top=clamp(y*h,b,h-b)
        if(w&&h){x=left/w;y=top/h}
        el.style.transform='translate3d('+left+'px,'+top+'px,0)'
        controller.update()
      }
      const move=e=>{
        if(pointer!==e.pointerId||!bounds.width||!bounds.height)return
        x=(e.clientX-bounds.left)/bounds.width;y=(e.clientY-bounds.top)/bounds.height
        apply()
      }
      measure()
      apply()
      on(box,'pointerdown',e=>{
        if(!e.isPrimary||e.button!==0)return
        measure()
        pointer=e.pointerId
        box.setPointerCapture(pointer)
        move(e)
      })
      on(box,'pointermove',move)
      on(box,'lostpointercapture',()=>{pointer=null})
      on(el,'keydown',e=>{
        if(!['ArrowDown','ArrowUp','ArrowLeft','ArrowRight'].includes(e.key))return
        e.preventDefault()
        x=clamp(x+.05*((e.key==='ArrowRight')-(e.key==='ArrowLeft')),0,1)
        y=clamp(y+.05*((e.key==='ArrowDown')-(e.key==='ArrowUp')),0,1)
        apply()
      })
      const resize=new ResizeObserver(()=>{measure();apply()})
      resize.observe(box)
      resize.observe(el)
      s.register(()=>resize.disconnect())
      action('Material',i=>controller.update({frost:i?0:15,tintOpacity:i?.14:.76}))
    },
  }
}
