import {glyph} from './glyphs.js'

export const longGap=33.34
const ms=value=>value.toFixed(1)+' ms'

// A run has a single set of samples. Only create the 120 table rows
// when requested and start at the interval selected on the chart.
function intervalTable(intervals){
  const table=document.createElement('table')
  table.innerHTML=`<thead><tr><th scope="col">Interval</th><th scope="col">Time (ms)</th>
    <th scope="col">Elapsed (ms)</th></tr></thead>`
  const body=table.createTBody()
  let elapsed=0
  for(const [i,duration] of intervals.entries()){
    const row=body.insertRow()
    const number=document.createElement('th')
    number.scope='row'
    number.textContent=String(i+1)
    row.append(number)
    if(duration>longGap)row.classList.add('late')
    elapsed+=duration
    row.insertCell().textContent=duration.toFixed(2)
    row.insertCell().textContent=elapsed.toFixed(2)
  }
  return table
}

export function chart(figure,{intervals,peak=Math.max(...intervals),median,p95}){
  figure.innerHTML=`<figcaption>
    <div class="segments frame-mode" role="group" aria-label="Results view">
      <button type="button" aria-pressed="true">Charts</button>
      <button type="button" aria-pressed="false">Table</button>
    </div>
    <span class="optical-readout"></span>
  </figcaption>
  <div class="optical-chart">
    <div class="optical-axis" aria-hidden="true"></div>
    <div class="optical-track">
      <svg role="img" viewBox="0 0 1200 160" preserveAspectRatio="none"></svg>
      <input type="range" min="1" step="1" aria-label="Inspect frame interval">
    </div>
    <div class="optical-key" aria-hidden="true"><span>Start</span><span>Over ${longGap} ms</span><span>End</span></div>
  </div>
  <div class="frame-table" tabindex="0" role="region" aria-label="Frame intervals" hidden></div>`
  const readout=figure.querySelector('.optical-readout'),axis=figure.querySelector('.optical-axis')
  const input=figure.querySelector('input'),svg=figure.querySelector('svg')
  const [charts,table]=figure.querySelectorAll('button')
  const plot=figure.querySelector('.optical-chart'),rows=figure.querySelector('.frame-table')
  charts.prepend(glyph('chart'))
  table.prepend(glyph('table'))
  function switchView(showTable){
    if(showTable&&!rows.firstChild)rows.append(intervalTable(intervals))
    charts.setAttribute('aria-pressed',String(!showTable))
    table.setAttribute('aria-pressed',String(showTable))
    plot.hidden=showTable
    rows.hidden=!showTable
    readout.textContent=showTable?intervals.length+' intervals':currentValue(selected)
    if(showTable){
      const row=rows.querySelector('tbody').rows[selected]
      rows.querySelector('.marked')?.classList.remove('marked')
      row.classList.add('marked')
      rows.scrollTop=row.offsetTop-rows.clientHeight/2
    }
  }
  charts.onclick=()=>switchView(false)
  table.onclick=()=>switchView(true)
  const limit=Math.ceil(Math.max(35,peak*1.08)/20)*20
  const height=value=>value/limit*160
  svg.setAttribute('aria-label',`${intervals.length} consecutive browser frame intervals. Median ${ms(median)}, 95th percentile ${ms(p95)}, peak ${ms(peak)}.`)
  function draw(tag,attrs){
    const node=document.createElementNS('http://www.w3.org/2000/svg',tag)
    for(const [key,value] of Object.entries(attrs))node.setAttribute(key,value)
    svg.append(node)
    return node
  }
  for(const value of [limit,limit/2,0]){
    const label=document.createElement('span')
    label.textContent=value+(value===limit?' ms':'')
    axis.append(label)
    const y=160-height(value)
    draw('line',{x1:0,x2:1200,y1:y,y2:y})
  }
  const line=160-height(longGap)
  draw('line',{x1:0,x2:1200,y1:line,y2:line,class:'optical-limit'})
  const spacing=1200/intervals.length
  const bars=intervals.map((dt,i)=>draw('rect',{
    x:i*spacing+spacing*.13,y:160-height(dt),width:spacing*.74,height:height(dt),rx:1.3,
    fill:dt>longGap?'var(--late)':'var(--blue)',
  }))
  let selected
  function currentValue(index){
    return 'Interval '+(index+1)+' · '+intervals[index].toFixed(2)+' ms'
  }
  function inspect(index){
    if(index===selected)return
    bars[selected]?.classList.remove('marked')
    selected=index
    bars[selected].classList.add('marked')
    const value=intervals[index].toFixed(2)+' ms'
    readout.textContent=currentValue(index)
    input.value=String(index+1)
    input.setAttribute('aria-valuetext','Interval '+(index+1)+' of '+intervals.length+', '+value)
  }
  input.max=String(intervals.length)
  input.oninput=()=>inspect(input.valueAsNumber-1)
  input.onpointermove=event=>{
    if(event.pointerType==='touch'||event.buttons)return
    const box=input.getBoundingClientRect()
    const x=Math.floor(intervals.length*(event.clientX-box.left)/box.width)
    inspect(Math.max(0,Math.min(bars.length-1,x)))
  }
  inspect(intervals.indexOf(peak))
}
