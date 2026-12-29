"""Check actual wallpaper sampling, motion, keyboard semantics and renderer isolation."""
from argparse import ArgumentParser
from pathlib import Path
from playwright.sync_api import sync_playwright


def exercise(page, url, pictures):
    failures = []
    page.on("pageerror", lambda e: failures.append(str(e)[:220]))
    page.set_default_timeout(45000)
    address = url.rstrip("/") + "/software-optics.html"
    page.route(address, lambda r: r.fulfill(content_type="text/html", body="""<!doctype html>
      <meta charset="utf-8"><title>Software glass</title>
      <style>body{margin:24px;display:flex;gap:18px;background:#171820}
      section{width:320px}canvas{display:block;width:100%;height:420px}#home{height:690px;border-radius:32px}</style>
      <section><canvas id="test" style="background-color:red"></canvas></section>
      <section><canvas id="home"></canvas></section>"""))
    page.goto(address)
    # Draw a known signal without a network asset. The inner surface must not
    # move with refraction alone. The lip must bend in opposite directions.
    report = page.evaluate("""async () => {
      const {createLayer}=await import('./liquiddroid/soft.js')
      const {optics}=await import('./liquiddroid/index.js')
      const test=document.querySelector('#test')
      const original=document.createElement('canvas')
      original.width=368
      original.height=420
      const source=original.getContext('2d')
      for(let x=0;x<368;x++){
        source.fillStyle='rgb('+Math.min(x,255)+','+(x%8<4?255:0)+',100)'
        source.fillRect(x,0,1,420)
      }
      const layer=createLayer(test)
      const photo={url:original.toDataURL(),image:original,ratio:368/420,release(){}}
      const lens=power=>optics({refraction:power,saturation:1,dispersion:0,shine:0,frost:0,shadow:0})
      const draw=()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(()=>resolve())))
      const pane=[40,80,180,80,40,.15,0,1]
      layer.set(photo)
      layer.configure(lens(0),[false,false,false,0],false,'pane')
      layer.layout(pane)
      await draw()
      const glass=test.previousElementSibling
      const screen=glass.shadowRoot.querySelector('canvas')
      const ctx=screen.getContext('2d')
      const channel=(x,y,c=0)=>ctx.getImageData(x,y,1,1).data[c]
      const sample=()=>[channel(41,120),channel(130,120),channel(218,120),channel(40,80,3)]
      const flat=sample()
      layer.configure(lens(1.5),[false,false,false,0],false,'pane')
      await draw()
      const curved=sample()
      layer.pan(1)
      await draw()
      const shift=channel(130,120)-curved[1]
      const contrast=()=>Math.abs(channel(128,120,1)-channel(132,120,1))
      const sharp=contrast()
      pane[6]=5
      layer.layout(pane)
      await draw()
      const frost=contrast()
      const pointer=document.elementFromPoint(test.offsetLeft+100,test.offsetTop+120)===test
      // A moving light may reuse the center of a stationary pane. Force a
      // fresh render at each position to catch stale bevels and corner seams.
      const material=optics({shadow:0,dispersion:.8})
      const configureLight=dark=>layer.configure(material,[dark,false,false,0],true,'color')
      configureLight(false)
      layer.layout([15,40,284,302,28,.15,0,1])
      await draw()
      const snapshot=()=>ctx.getImageData(0,0,screen.width,screen.height).data
      const unlit=snapshot()
      for(const [type,x,y] of [['pointermove',19,52],['pointermove',290,185],['pointerleave',0,0]]){
        test.dispatchEvent(new PointerEvent(type,{clientX:test.offsetLeft+x,clientY:test.offsetTop+y}))
        await draw()
        const cached=snapshot()
        if(cached.some((v,i)=>v!==unlit[i]) !== (type==='pointermove'))
          throw Error('Pointer reflection failed to move or clear')
        configureLight(true)
        configureLight(false)
        await draw()
        if(snapshot().some((v,i)=>v!==cached[i]))throw Error('Partial relight differed from full redraw')
      }
      // Resizing a rounded icon must not leave a rectangular shadow from
      // the previous pose in the lower-right corner.
      layer.configure(optics({shadow:.83}),[false,false,false,0],false,'pane')
      const cornerAlpha=async size=>{
        layer.layout([40,80,size,size,size*.25,.15,0,1])
        await draw()
        return channel(39+size,79+size,3)
      }
      const before=await cornerAlpha(43)
      await cornerAlpha(54)
      const after=await cornerAlpha(43)
      const parent=test.parentElement
      const marker=document.createElement('div')
      const aligned=async()=>{
        await draw()
        await draw()
        const a=test.getBoundingClientRect(), b=glass.getBoundingClientRect()
        return ['left','top','width','height'].every(k=>Math.abs(a[k]-b[k])<1)
      }
      // Neither the canvas nor its fixed-size container changes dimensions.
      // Move them once without a repaint and once alongside a pan.
      parent.style.cssText='flex:none;height:540px'
      test.style.width='320px'
      glass.before(marker)
      marker.style.height='70px'
      parent.style.marginLeft='80px'
      const moved=await aligned()
      marker.style.height='42px'
      parent.style.marginLeft='33px'
      layer.pan(.3)
      const panned=await aligned()
      // This unpositioned scroller does not contain the absolute backing.
      parent.style.cssText+=';overflow:auto;height:300px'
      parent.scrollTop=68
      const scrolled=await aligned() && parent.scrollTop===68
      marker.style.height='84px'
      const clipped=await aligned()
      test.style.width='290px'
      const resized=await aligned()
      parent.scrollTop=0
      parent.removeAttribute('style')
      marker.remove()
      test.style.removeProperty('width')
      const restored=await aligned()
      const placement={moved,panned,scrolled,clipped,resized,restored}
      let reads=0
      const bounds=test.getBoundingClientRect
      test.getBoundingClientRect=function(){reads++;return bounds.call(this)}
      await draw()
      await draw()
      const idle=reads===0
      layer.layout([])
      const hidden=glass.style.display==='none'
      layer.layout(pane)
      layer.close()
      reads=0
      window.dispatchEvent(new Event('resize'))
      parent.dispatchEvent(new Event('scroll'))
      await draw()
      delete test.getBoundingClientRect
      return {flat,curved,shift,sharp,frost,pointer,placement,idle,hidden,before,after,clean:!reads && !glass.isConnected &&
        test.style.backgroundColor==='red'&&!test.style.position}
    }""")
    left, center, right, corner = report["flat"]
    bent_left, bent_center, bent_right, _ = report["curved"]
    assert corner == 0 and abs(center - 154) < 5, report
    assert abs(bent_center - center) < 8, report
    assert bent_left > left + 4 and bent_right < right - 4, report
    assert 19 < report["shift"] < 27 and report["sharp"] > 200 and report["frost"] < 18, report
    assert report["pointer"] and report["hidden"] and report["clean"], report
    assert abs(report["before"] - report["after"]) <= 2, report
    assert all(report["placement"].values()), report["placement"]
    assert report["idle"], "A settled layer continued measuring the canvas"
    print("Wallpaper, edge, pan, blur and restoration passed", report, flush=True)

    page.evaluate("""async () => {
      const {mount}=await import('./liquiddroid/index.js')
      const demo=document.querySelector('#test'), phone=document.querySelector('#home')
      const opts={renderer:'cpu',reducedMotion:true}
      window.samples=[]
      window.dock=await mount(demo,{...opts,component:'dock',onChange:v=>samples.push(v)})
      window.home=await mount(phone,{...opts,component:'launcher',backdrop:'./liquiddroid/lagoon.svg'})
      window.layer = canvas=>canvas.previousElementSibling?.shadowRoot?.querySelector('canvas')
      window.active = canvas=>layer(canvas)?.width>1
      window.signal = canvas=> {
        const l=layer(canvas)
        const data=l.getContext('2d').getImageData(0,0,l.width,l.height).data
        let tally=0
        for(let i=0;i<data.length;i+=16)tally+=data[i]+data[i+1]+data[i+2]
        return tally
      }
    }""")
    page.wait_for_function("active(document.getElementById('test')) && active(document.getElementById('home'))")
    page.wait_for_function("document.querySelector('[role=tab]')")
    page.wait_for_timeout(350)
    assert page.evaluate("""[...document.querySelectorAll('canvas')].every(c=>{
      const a=c.getBoundingClientRect(), b=c.previousElementSibling.getBoundingClientRect()
      return a.width===320 && ['x','y','width','height'].every(key=>Math.abs(a[key]-b[key])<1)
    })"""), "Glass background and interactive scene have different bounds"
    if pictures:
        pictures.mkdir(parents=True, exist_ok=True)
        page.screenshot(path=pictures / "home-and-dock.png", full_page=True)
    original = page.evaluate("signal(document.getElementById('home'))")
    assert original > 0
    page.evaluate("dock.configure({zoom:1.25, refraction:1.5, frost:4});dock.pan(.8)")
    page.wait_for_timeout(300)
    after = page.evaluate("signal(document.getElementById('home'))")
    # Chrome can round a handful of premultiplied edge pixels differently
    # as the canvas moves from GPU to CPU after a readback.
    assert abs(after - original) <= original * .0001, (original, after)
    tab = page.get_by_role("tab", name="Listen", exact=True).first
    rect = tab.bounding_box()
    page.mouse.click(rect["x"] + rect["width"] / 2, rect["y"] + rect["height"] / 2)
    page.wait_for_function("samples.at(-1)===1")
    page.evaluate("home.setValue(1)")
    page.wait_for_function("document.querySelector('[aria-label=\"Home brightness\"]')")
    page.wait_for_timeout(300)
    changed = page.evaluate("signal(document.getElementById('home'))")
    assert abs(changed - original) >= original * .01, (original, changed)
    if pictures:
        page.screenshot(path=pictures / "control-center.png", full_page=True)
    page.evaluate("dock.configure({opaque:true})")
    page.wait_for_function("!active(document.getElementById('test'))")
    assert page.evaluate("active(document.getElementById('home'))")
    page.evaluate("dock.configure({opaque:false})")
    page.wait_for_function("active(document.getElementById('test'))")
    page.wait_for_timeout(400)
    page.evaluate("""() => {
      window.paints=0
      const draw=CanvasRenderingContext2D.prototype.drawImage
      CanvasRenderingContext2D.prototype.drawImage=function(...args){
        if(this.canvas.getRootNode() instanceof ShadowRoot) paints++
        return draw.apply(this,args)
      }
    }""")
    page.wait_for_timeout(800)
    assert page.evaluate("paints") == 0, "A settled scene continued painting"
    page.evaluate("dock.close();home.close()")
    assert page.evaluate("!document.querySelector('[data-liquiddroid-optics]')")
    assert not failures, failures
    print("Independent surfaces, dock gesture, launcher navigation, transparency and idle checks passed.")


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--browser", choices=("chrome", "chromium", "webkit"), default="chromium")
    parser.add_argument("--url", default="http://127.0.0.1:4521")
    parser.add_argument("--pictures", type=Path)
    args = parser.parse_args()
    with sync_playwright() as driver:
        browser = (driver.webkit.launch() if args.browser == "webkit" else
                   driver.chromium.launch(channel="chrome" if args.browser == "chrome" else None))
        try:
            exercise(browser.new_page(viewport={"width": 720, "height": 760}), args.url, args.pictures)
        finally:
            browser.close()
