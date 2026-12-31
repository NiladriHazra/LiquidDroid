import {chart} from './measurements.js'
import {download} from './download.js'
import {controlReplay} from './liquiddroid/index.js'

const $=selector=>document.querySelector(selector)
const element=(tag,value)=>{const el=document.createElement(tag);el.textContent=value;return el}

function show(result) {
  const {intervals,median,p95,callbacksPerSecond,longFrames,meanCpu,draws,fallback,name}=result
  const fmt=x=>x.toFixed(1)
  const numbers=[
    ['Median',fmt(median)+' ms'],['95th percentile',fmt(p95)+' ms'],
    ['Callbacks / sec',fmt(callbacksPerSecond)],['Rune draws',draws],
  ]
  $('#results dl').replaceChildren(...numbers.map(([key,value])=>{
    const pair=element('div','')
    pair.append(element('dt',key),element('dd',value))
    return pair
  }))
  chart($('#plot'),result)
  const test=result.workload==='control'?result.changes+' control changes':'Backdrop pan'
  const backing=result.browserBackdrop && result.workload==='backdrop'
    ? `The browser updated the wallpaper ${result.backdropUpdates} times and drew ${result.backdropDraws} glass frames. `:''
  const cpu=result.browserBackdrop && !draws?'The static Rune controls needed no redraw.':meanCpu==null?'No CPU samples.':'Update and encode averaged '+meanCpu.toFixed(2)+' ms per sampled draw.'
  $('#details').textContent=`${name} · ${test} · ${fallback?'CPU':'WebGPU'} · ${result.width} × ${result.height} pixels. ${longFrames} of ${intervals.length} intervals exceeded 33.34 ms. ${backing}${cpu} Browser callback timing does not measure display presentation or GPU completion.`
  $('#results').hidden=false
  $('#download').onclick=()=>{
    const file=new Blob([JSON.stringify(result,null,2)+'\n'],{type:'application/json'})
    download(file,'liquiddroid-'+result.component+'-'+result.workload+'-timing.json')
  }
}

export function bench(getEngine,describe) {
  const button=$('#run'),status=$('#bench-status'),stage=$('#stage')
  const initial=[...button.childNodes]
  const options=$('#workload'),explain=$('#explain'),backdropCopy=explain.textContent
  let job=null, chosen='control', replay=null
  function workload(){return replay?chosen:'backdrop'}
  function select(id) {
    reset()
    replay=controlReplay(id,describe().galleryStyle)
    options.hidden=!replay
    for(const tab of options.children) tab.setAttribute('aria-pressed',tab.dataset.replay===workload())
    explain.textContent=workload()==='control'
      ?'Measure 120 browser frame intervals as we '+replay+'. Your selection returns after the test.'
      :backdropCopy
  }
  for(const tab of options.children)tab.onclick=()=>{
    chosen=tab.dataset.replay
    select(describe().component)
  }
  function cancel() {job?.abort()}
  function reset() {
    cancel()
    status.textContent=''
    $('#results').hidden=true
    $('#download').onclick=null
  }
  button.onclick=async()=>{
    const engine=getEngine()
    if(!engine)return
    if(job){cancel();return}
    $('#preview-tab').click()
    reset()
    const run=new AbortController()
    job=run
    button.replaceChildren('Cancel')
    status.textContent='Measuring 120 intervals…'
    $('#bench-stop').hidden=false
    stage.scrollIntoView({behavior:'instant',block:'center'})
    const canvas=$('#scene')
    const details={...describe(),width:canvas.width,height:canvas.height}
    const resize=new ResizeObserver(()=>{
      if(canvas.width!==details.width||canvas.height!==details.height)run.abort()
    })
    resize.observe(canvas)
    try {
      const metrics=await engine.measure({signal:run.signal, frames:120, workload:workload()})
      if(run.signal.aborted)return
      show({...details,timestamp:new Date().toISOString(),...metrics})
      status.textContent=''
      $('#measure').scrollIntoView({behavior:'instant',block:'center'})
    } catch(error) {
      status.textContent=error.name==='AbortError'?'Run cancelled.':error.message
    } finally {
      resize.disconnect()
      $('#bench-stop').hidden=true
      job=null
      button.replaceChildren(...initial)
    }
  }
  $('#bench-stop').onclick=cancel
  return {cancel,reset,select}
}
