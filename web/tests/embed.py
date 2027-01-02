"""Test the public API in a clean page without the studio's own UI or event handling."""
from argparse import ArgumentParser
from io import BytesIO

from PIL import Image
from playwright.sync_api import sync_playwright
from render_checks import BROWSERS, launch, virtual_clock, watch_renderer


def exercise(page, url):
    errors = []
    page.on("pageerror", lambda exc: errors.append(str(exc)[:320]))
    address = url.rstrip("/") + "/embed-test.html"
    page.route(address, lambda r: r.fulfill(content_type="text/html", body="""<!doctype html>
      <meta charset=utf-8><title>LiquidDroid embed</title>
      <main><canvas aria-label="Audio" style="display:block;width:360px;height:360px;background-color:red"></canvas></main>"""))
    page.goto(address)
    page.set_default_timeout(10000)
    page.evaluate("""async () => {
      const {mount}=await import('./liquiddroid/index.js')
      window.mount=mount
      window.changes=[]
      const el=window.el=document.querySelector('canvas')
      const assert=window.expectTrue=(value,message)=>{if(!value)throw Error(message)}
      window.shouldFail=async (fn,message)=>{
        try {await fn()} catch(error) {assert(String(error).includes(message),String(error));return}
        throw Error('Expected failure: '+message)
      }
      const other=document.createElement('div')
      other.id='liquid-1'
      el.before(other)
      const detached=document.createElement('canvas')
      await shouldFail(()=>mount(detached),'attached')
      await shouldFail(()=>mount(el,{component:'invalid',renderer:'cpu'}),'Unknown')
      assert(!el.id,'The generated id survived a failed mount')
      assert(document.getElementById('liquid-1')===other, 'Overwrote a host id')
      el.id='liquid-1'
      await shouldFail(()=>mount(el),'unique')
      el.removeAttribute('id')
      const config=window.config={component:'switch',renderer:'cpu',value:true,
        onChange:(value,id)=>changes.push([value,id])}
      window.control=await mount(el,config)
      assert(el.getBoundingClientRect().width===360,'Replaced the inline embed width')
      await shouldFail(()=>mount(el),'already in use')
      await shouldFail(()=>control.show('invalid'),'Unknown')
      await shouldFail(()=>control.pan(NaN),'finite')
      await shouldFail(()=>control.setValue(null),'Expected')
    }""")

    def wait_value(expected, key):
        page.wait_for_function("""([v,id])=>changes.at(-1)?.[0]===v &&
            changes.at(-1)?.[1]===id && control.metrics().draws > 0""", arg=[expected, key])

    wait_value(True, "switch")
    page.evaluate("control.setValue(false)")
    wait_value(False, "switch")
    page.evaluate("control.show('dock', {value:2})")
    wait_value(2, "dock")
    page.evaluate("""async () => {
      const c=control
      const count=changes.length
      const replay=await c.measure({frames:24,workload:'control'})
      expectTrue(replay.workload==='control' && replay.changes===4 &&
        replay.draws>0 && replay.intervals.length===24,'Missing dock replay data')
      const pan=await c.measure({frames:16})
      expectTrue(pan.browserBackdrop ? (pan.backdropUpdates>0 && pan.backdropDraws>0) :
        (pan.draws>0 && !pan.backdropUpdates && !pan.backdropDraws),'Missing dock backdrop updates')
      const frame=()=>new Promise(resolve=>requestAnimationFrame(resolve))
      await frame()
      await frame()
      expectTrue(changes.length===count,'Synthetic tab events reached the host')
      const next=c.measure({frames:60,workload:'control'})
      for(let i=0;i<17;i++)await frame()
      c.setValue(1)
      await shouldFail(()=>next,'AbortError')
    }""")
    wait_value(1, "dock")
    # Control runs must make real Rune draws on the CPU fallback as well.
    # The host must only see its own value, including when a run is interrupted.
    for component, initial in [
        ("segments", 1), ("tab-host", 2), ("scaffold", 3), ("switch", True),
        ("slider", .5), ("volume-slider", .25), ("adaptive-slider", .5), ("color", "#808080"),
    ]:
        page.evaluate("([id,value])=>control.show(id,{value})", [component, initial])
        wait_value(initial, component)
        info = page.evaluate("""async () => {
          const count=changes.length
          const r=await control.measure({frames:22,workload:'control'})
          for(let i=0;i<3;i++)await new Promise(resolve=>requestAnimationFrame(resolve))
          expectTrue(changes.length===count,'Leaked an artificial value')
          return [r.draws,r.changes]
        }""")
        assert info[0] > 0 and info[1] > 1, (component, info)
    page.evaluate("""async () => {
      const run=control.measure({workload:'control',frames:40})
      el.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape'}))
      await shouldFail(()=>run,'AbortError')
    }""")
    # The app player stays available. The two duration pickers use the
    # same seconds unit, independent columns and different minute intervals.
    for key, initial, value, expected, count in [
        ("timer", 4530, 88600, 86399, 3), ("countdown", 5400, 5640, 5400, 2),
    ]:
        page.evaluate("id=>control.show(id,{durationStyle:'wheels'})", key)
        wait_value(initial, key)
        page.wait_for_function("n=>document.querySelectorAll('[role=spinbutton]').length===n",arg=count)
        page.evaluate("n=>control.setValue(n)", value)
        wait_value(expected, key)
        page.evaluate("control.setValue(0)")
        wait_value(0, key)
        page.evaluate("control.configure({durationStyle:'clock'})")
        wait_value(0 if key == 'timer' else 60, key)
    # All displayed picker state round-trips through the public control.
    for key, initial in [
        ("date", "2028-02-29"), ("month-year", "2031-08"), ("time", "00:14"),
        ("date-time", "2028-02-29T23:45"), ("countdown", 7500),
        ("calendar", "2028-02-29"),
    ]:
        page.evaluate("([key,value])=>control.show(key, {value})", [key, initial])
        wait_value(initial, key)
    for kind, initial, expected in [
        ("multiple", "2028-02-29,2028-02-01,2028-02-01", "2028-02-01,2028-02-29"),
        ("range", "2028-02-28/2028-02-13", "2028-02-13/2028-02-28"),
        ("range", "2028-02-20", "2028-02-20"),
        ("single", "2030-12-15", "2030-12-15"),
    ]:
        page.evaluate("([calendarSelection,value])=>control.configure({calendarSelection,value})", [kind, initial])
        wait_value(expected, "calendar")
        if kind == "multiple":
            # The dark accent is pale blue. The selected digit must resolve
            # to dark ink in the actual paint, including in multiple mode.
            date = page.get_by_role("gridcell", name="Tuesday, February 29, 2028")
            page.wait_for_function("""() => document.querySelectorAll(
                '[role=gridcell][aria-selected=true]').length===2""")
            box = date.bounding_box()
            x, y = box["x"]+box["width"]/2, box["y"]+box["height"]/2
            sample = page.screenshot(scale="css", clip={"x": x-8, "y": y-6, "width": 16, "height": 12})
            pixels = Image.open(BytesIO(sample)).convert("RGB")
            colors = pixels.getcolors()
            assert colors and max(colors)[1] == (120, 189, 255), colors
            assert min(max(rgb) for _, rgb in colors) < 64, "Pale date ink on the dark-mode accent"
        page.evaluate("control.setValue('')")
        wait_value("", "calendar")
    page.evaluate("control.show('search', {value:'Alpine'})")
    wait_value("Alpine", "search")
    page.evaluate("""async () => {
      const c=control
      await shouldFail(()=>c.measure({workload:'control'}),'Unsupported')
      await shouldFail(()=>c.measure({frames:1}),'2–1000')
      const signal=new AbortController()
      const measurement=c.measure({frames:20,signal:signal.signal})
      await shouldFail(()=>c.measure(),'Already')
      signal.abort()
      await shouldFail(()=>measurement,'AbortError')
      c.configure({reducedMotion:true})
      await shouldFail(()=>c.measure(),'motion')
      c.configure({reducedMotion:false})
      await c.setBackdrop('./liquiddroid/lagoon.svg')
      const run=c.measure({frames:10})
      c.close()
      c.close()
      await shouldFail(()=>run,'AbortError')
      await shouldFail(()=>c.setValue(false),'disposed')
      expectTrue(!el.id && el.style.backgroundColor==='red','Canvas styling or identity leaked')
    }""")
    page.evaluate("""async () => {
      changes.length=0
      el.id='volume'
      window.control=await mount(el,{...config,component:'volume-slider',value:.5})
    }""")
    wait_value(.5, "volume-slider")
    page.evaluate("""()=>{control.close();expectTrue(el.id==='volume','Lost user id')}""")
    # Probe both versions of the WebGPU fallback flag. A missing or CPU
    # adapter must select the 2D optical compositor before the first draw.
    probes = page.evaluate("""async () => {
      const descriptor=Object.getOwnPropertyDescriptor(navigator,'gpu')
      const results=[]
      try {
        for (const adapter of [null,{info:{isFallbackAdapter:true}},{isFallbackAdapter:true}]) {
          let requests=0
          Object.defineProperty(navigator,'gpu',{configurable:true,
            value:{async requestAdapter(){requests++;return adapter}}})
          const node=document.createElement('canvas')
          node.style.cssText='height:240px;display:block'
          if(adapter)node.style.width='320px'
          document.body.append(node)
          const auto=await mount(node,{component:'switch'})
          await new Promise(resolve=>requestAnimationFrame(resolve))
          const width=adapter?320:document.body.clientWidth
          expectTrue(node.clientWidth===width,'Unexpected fallback canvas width '+node.clientWidth)
          results.push([requests,auto.metrics().fallback,node.style.backgroundImage.includes('pearl.png')])
          auto.close()
          node.remove()
        }
      } finally {
        if(descriptor)Object.defineProperty(navigator,'gpu',descriptor)
        else delete navigator.gpu
      }
      return results
    }""")
    assert probes == [[1, True, True]]*3, probes
    page.wait_for_timeout(150)
    assert not errors, errors
    print("Passed mount, binding, cancellation, validation and remount")


def paired_controls(page, url):
    """A second copy of the same component must own a separate semantic tree."""
    address = url.rstrip("/") + "/paired.html"
    page.route(address, lambda r: r.fulfill(content_type="text/html", body="""<!doctype html>
      <meta charset=utf-8><style>
      body{margin:0;display:flex} canvas{display:block;width:422px;height:640px}
      @media(max-width:800px){canvas{width:50vw}}
      </style>
      <section><canvas aria-label="North"></canvas></section>
      <section><canvas aria-label="South"></canvas></section>"""))
    errors = watch_renderer(page)
    virtual_clock(page, address)
    ids = page.evaluate("""async () => {
      const {mount}=await import('./liquiddroid/index.js')
      const {catalog}=await import('./catalog.js')
      window.nodes=Array.from(document.querySelectorAll('section>canvas'))
      window.controls=await Promise.all(nodes.map(c=>mount(c, {
        component:'dock', reducedMotion:true, renderer:'cpu', galleryStyle:'mobile'
      })))
      window.check=()=>{
        const ids=Array.from(document.querySelectorAll('[id]'),n=>n.id)
        const duplicate=ids.find((id,i)=>ids.indexOf(id)!==i)
        if(duplicate)throw Error('Duplicate id '+duplicate)
        for(const section of document.querySelectorAll('section')) {
          const canvas=section.querySelector('canvas')
          if(canvas.getBoundingClientRect().width!==innerWidth/2)
            throw Error('Mount replaced the page width on '+canvas.id)
          const mirror=section.querySelector('[data-rune-a11y]')
          if(mirror?.dataset.runeCanvasId!==canvas.id || !mirror.childElementCount)
            throw Error('Missing control tree on '+canvas.id)
          for(const attr of ['aria-owns','aria-controls','aria-activedescendant']) {
            for(const owner of section.querySelectorAll('['+attr+']')) {
              for(const ref of owner.getAttribute(attr).split(' ').filter(Boolean)) {
                if(!section.contains(document.getElementById(ref)))throw Error(attr+' missing target '+ref)
              }
            }
          }
        }
        return controls.map(c=>c.metrics().draws)
      }
      return catalog.map(item=>item.id)
    }""")
    page.clock.run_for(650)
    last = page.evaluate("check()")
    for component in ids:
        page.evaluate("id=>controls.forEach(c=>c.show(id))", component)
        page.clock.run_for(320)
        current = page.evaluate("check()")
        assert all(b > a for a, b in zip(last, current)), (component, last, current)
        last = current
    page.set_viewport_size({"width": 720, "height": 640})
    page.clock.run_for(320)
    page.evaluate("check()")
    page.evaluate("controls.forEach(c=>c.close())")
    assert not errors, errors
    print("Independent semantic trees for", len(ids), "pairs of mounted controls")


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--browser", choices=BROWSERS, default="chromium")
    parser.add_argument("--url", default="http://127.0.0.1:4521/")
    args = parser.parse_args()
    with sync_playwright() as pw:
        browser = launch(pw, args.browser)
        try:
            page = browser.new_page(viewport={"width": 420, "height": 720})
            exercise(page, args.url)
            page.close()
            paired_controls(browser.new_page(viewport={"width": 844, "height": 640}), args.url)
        finally:
            browser.close()
