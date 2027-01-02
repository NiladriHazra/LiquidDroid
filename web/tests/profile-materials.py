"""Isolate the repeated work in the materials controls and report both per-frame and per-stage costs.

Run from web/ with BASE set to the URL of the running studio.
python3 tests/profile-materials.py chromium baseline experimental
The optional raster comparison expects build/lagoon-ref.webp.
"""
import sys, os, json
from pathlib import Path
from playwright.sync_api import sync_playwright
from render_checks import launch
from tour_gestures import gestures
Path('build').mkdir(exist_ok=True)
browser_name=sys.argv[1]
base=os.getenv('BASE', 'http://127.0.0.1:4658/')
hook=r"""() => {
 const T = () => performance.now(), measurements = [], intervals = [], clicks=[]
 const proto=CanvasRenderingContext2D.prototype
 let stamp, count = 0
 const raf = window.requestAnimationFrame
 function trace(t) {
   if(stamp!=null && t>stamp) intervals.push([Math.round(t), +(t-stamp).toFixed(1)])
   stamp=t
   raf(trace)
 }
 raf(trace)
 const track = (p,k) => {
   const orig = p[k]
   if(!orig) return
   p[k]=function(...a) {
     const i=T()
     const result=orig.apply(this,a)
     const d=T()-i
     if(d>=.08 || k==='drawImage')measurements.push([Math.round(i),+d.toFixed(2), k, a[0]?.tagName || '', this.canvas?.width||0, this.canvas?.height||0])
     return result
   }
 }
 for(const k of ['drawImage','getImageData','putImageData'])track(proto,k)
 window.requestAnimationFrame = f=>raf(t=>{
   const i=T(),result=f(t),d=T()-i
   if(d>=.7)measurements.push([Math.round(i), +d.toFixed(2), 'raf', f.name])
   return result
 })
 if(window.PerformanceObserver?.supportedEntryTypes.includes('longtask')){
   const ob = new PerformanceObserver(list=>list.getEntries().forEach(e=>{
     measurements.push([Math.round(e.startTime),e.duration,'task'])
   }))
   ob.observe({type:'longtask'})
 }
 addEventListener('click',e=>clicks.push([Math.round(T()),e.target.closest('button')?.textContent||'-']),true)
 window.stats = ()=> ({measurements, intervals, clicks, time:T()})
 window.begin = ()=>{count++;clicks.length=0;measurements.length=0;intervals.length=0;return T()}
}"""
def quantile(data,p):
    return sorted(data)[int((len(data)-1)*p+.5)] if data else 0
def summary(s):
    seq=[t for _,t in s['intervals']]
    charges=lambda name:[n[1] for n in s['measurements'] if n[2]==name]
    pieces=[f'{n} {len(ms)}/{sum(ms):.1f}/{max(ms,default=0):.1f}' for n in ['drawImage','getImageData','raf','task'] if (ms:=charges(n))]
    print(f"{len(seq)}Δ p95 {quantile(seq,.95)} max {max(seq,default=0)} long {sum(t>33.34 for t in seq)};", *pieces,flush=True)
def run(browser,mode,trial,key):
    page=browser.new_page(viewport={'width':420,'height':910},device_scale_factor=1.6)
    page.on('pageerror',lambda e:print('ERROR',str(e)[:150],flush=True))
    page.add_init_script('('+hook+')()')
    if mode in ('experimental','raster'):
        if mode=='raster':
            page.route('**/liquiddroid/lagoon.svg',lambda r:r.fulfill(path='build/lagoon-ref.webp',content_type='image/webp'))
        else:
            page.route('**/liquiddroid/surface-core.js*',lambda r:r.fulfill(path='react/surface-core.js',content_type='text/javascript'))
    page.goto(base+'demo.html?renderer=auto#/'+key)
    page.wait_for_function('key=>document.querySelector("#demo").dataset.ready===key',arg=key)
    page.evaluate("document.fonts.ready")
    page.wait_for_timeout(500)
    data={'load':page.evaluate('stats()')}
    start=page.evaluate('begin()')
    previous=0
    for tick, action in gestures(page,key):
        if tick>previous: page.wait_for_timeout((tick-previous)*1000/30)
        action()
        previous=tick
    page.wait_for_timeout(max(500, (78-previous)*1000/30))
    data['input']=page.evaluate('stats()')
    label=f'cost-{browser_name}-{mode}-{trial}-{key}'
    print(label)
    for k,r in data.items():
        print(' ',k,end=' ')
        summary(r)
    print('  taps',data['input']['clicks'])
    Path('build',label+'.json').write_text(json.dumps(data))
    page.close()
with sync_playwright() as driver:
    browser=launch(driver,browser_name)
    for trial,mode in enumerate(sys.argv[2:] or ['baseline']):
        for key in os.getenv('KEYS','controls').split():run(browser,mode,trial,key)
    browser.close()
