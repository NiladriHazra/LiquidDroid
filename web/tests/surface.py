"""Run with the isolated dependencies in tests/react.py after building the package."""
import argparse
import io
import json
import shutil
import subprocess
import tempfile
import threading
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from playwright.sync_api import sync_playwright
from render_checks import BROWSERS, launch
from PIL import Image, ImageChops

WEB = Path(__file__).resolve().parents[1]
PAGE = """<!doctype html><meta charset=utf-8><link rel=icon href="data:,">
<style>
*{box-sizing:border-box}
body{margin:0;color:white;background:#212329;font:16px system-ui}
#stage{height:440px;position:relative;background:url('./pearl.png') center/cover}
.controls{display:flex;justify-content:center;gap:11px;position:absolute;left:0;right:0;margin:auto;width:max-content;top:40%}
.tabs,.search{display:flex;align-items:center;padding:7px;gap:2px}
button{font:600 17px system-ui;border:0;color:inherit;background:none;border-radius:40px;
  cursor:pointer;text-shadow:0 1px 3px #10203044;display:grid;place-items:center;height:50px;width:114px}
button[aria-pressed=true]{color:#0b52ad}
.search button{width:50px}
.readout{position:absolute;top:26px;left:30px;padding:10px 18px;font-weight:600}
#grid{position:relative;width:480px;height:320px}
#probe{position:absolute;top:120px;left:70px;width:240px;height:80px}
</style>
<div id=app></div><div id=grid><div id=probe><input aria-label="Title"></div></div>
<script type=module src="./app.js"></script>"""


class Quiet(SimpleHTTPRequestHandler):
    def log_message(self, *_):
        pass


def prepare(work, source, library):
    package = work / "node_modules/liquiddroid-web"
    package.mkdir(parents=True)
    for name in ["surface.js", "surface-core.js", "surface-light.js", "surface-lens.js", "projection.js", "surface.d.ts", "surface-core.d.ts"]:
        shutil.copyfile((WEB / "react" if source else library) / name, package / name)
    shutil.copyfile((WEB if source else library) / "index.d.ts", package / "index.d.ts")
    shutil.copyfile(library / "pearl.png", work / "pearl.png")
    data = json.loads((library / "package.json").read_text())
    if source:
        data["exports"] = {"./surface": "./surface.js", "./surface-core": "./surface-core.js"}
    (package / "package.json").write_text(json.dumps(data))
    (work / "index.html").write_text(PAGE)
    shutil.copyfile(WEB / "tests/surface-app.tsx", work / "app.tsx")
    tools = work.parent / "node_modules/.bin"
    subprocess.run([tools / "tsc", "--noEmit", "--strict", "--target", "es2022",
                    "--moduleResolution", "bundler", "--module", "esnext",
                    "--jsx", "react", "app.tsx"], cwd=work, check=True)
    subprocess.run(["node", "--input-type=module", "-e", """
        import { createElement } from 'react'
        import { renderToString } from 'react-dom/server'
        import { GlassSurface } from 'liquiddroid-web/surface'
        const html = renderToString(createElement(GlassSurface, {radius:12}, createElement('button', {}, 'Save')))
        if (html !== '<div><button>Save</button></div>') throw new Error(html)
        const fixed = renderToString(createElement(GlassSurface, {width:300, height:62}, 'Dock'))
        if (!fixed.includes('width:300px') || !fixed.includes('height:62px')) throw new Error(fixed)
    """], cwd=work, check=True)
    subprocess.run([tools / "esbuild", "app.tsx", "--bundle", "--format=esm",
                    "--outfile=app.js", "--log-level=error"], cwd=work, check=True)


def moving_media_root(page):
    # A coordinate ramp makes a stale lens rectangle distinguishable from
    # an aligned one. Only the surface gets a movement notification.
    result = page.evaluate("""async () => {
      const settle = async () => {
        for(let i=0;i<5;i++) await new Promise(requestAnimationFrame)
      }
      const media = document.createElement('canvas')
      media.width = 256
      media.height = 80
      media.style.cssText = 'position:fixed;top:0;left:0'
      const rail = document.createElement('div')
      rail.style.cssText = 'position:fixed;top:10px;left:10px;width:160px;height:60px;display:flex'
      for (const name of ['Home','Listen']) {
        const button = document.createElement('button')
        button.style.cssText = 'width:80px;height:60px'
        button.textContent = name
        rail.append(button)
      }
      document.body.append(media,rail)
      const ctx = media.getContext('2d')
      for(let x=0;x<256;x++) {
        ctx.fillStyle='rgb('+x+','+x+','+x+')'
        ctx.fillRect(x,0,1,80)
      }
      const errors = []
      const surface = mountGlassSurface(rail,{backdropRoot:media, intro:false, frost:0,
        tintOpacity:0, adaptive:false, shine:0, onError:e=>errors.push(e.name)})
      const lens = mountGlassLens(rail,{control:'tabs',value:0})
      const read = () => {
        const c = rail.querySelector('[data-glass-lens] canvas')
        return c.getContext('2d').getImageData(c.width/2,c.height/2,1,1).data[0]
      }
      const mode = () => rail.querySelector('[data-liquid-surface]').dataset.liquidSurface
      const proto = CanvasRenderingContext2D.prototype
      const draw = proto.drawImage
      try {
        await settle()
        const start = read()
        rail.style.transform = 'translateX(40px)'
        surface.update()
        await settle()
        const shifted = read()
        lens.update()
        await settle()
        const corrected = read()
        // Simulate a security failure while reading this bitmap only.
        proto.drawImage = function(source,...args) {
          if(source===media) throw new DOMException('Blocked bitmap','SecurityError')
          return draw.call(this,source,...args)
        }
        surface.update()
        await settle()
        const fallback = mode()
        proto.drawImage = draw
        media.width = media.width
        ctx.fillStyle = '#bababa'
        ctx.fillRect(0,0,256,80)
        surface.update()
        await settle()
        return {start,shifted,corrected,fallback,recovered:mode(),end:read(),errors}
      } finally {
        proto.drawImage = draw
        lens.destroy()
        surface.destroy()
        rail.remove()
        media.remove()
      }
    }""")
    assert 37 <= result["shifted"] - result["start"] <= 43, result
    assert abs(result["corrected"] - result["shifted"]) <= 1, result
    assert result["errors"] == ["SecurityError"] and result["fallback"] == "blur", result
    assert result["recovered"] == "refracted" and result["end"] > 170, result


def offset_rail(page):
    # The row, not its wider plate, is the object under CSS scale.
    # Verify the real lens box after pressure, including an authored origin.
    for direction, left, origin, scale in (("ltr", 0, "center", 1), ("rtl", 153, "20% 100%", .85)):
        page.evaluate("""([direction,left,origin,scale]) => {
          const host = document.createElement('div')
          host.dir = direction
          host.style.cssText = 'position:fixed;left:24px;top:32px;width:400px;height:94px;z-index:1000;transform-origin:0 0;transform:scale('+scale+')'
          const row = document.createElement('nav')
          row.style.cssText = 'position:absolute;left:'+left+'px;top:7px;display:flex;width:200px;height:54px;transform-origin:'+origin
          for (const title of ['Home','Listen']) {
            const button = document.createElement('button')
            button.textContent = title
            button.style.cssText = 'box-sizing:border-box;flex:none;width:100px;height:54px;font:500 16px system-ui;border:0;background:none;color:inherit'
            row.append(button)
          }
          host.append(row)
          document.body.append(host)
          const surface = mountGlassSurface(host, {backdrop:'./pearl.png', intro:false, radius:36})
          const lens = mountGlassLens(host, {control:'tabs',value:0})
          const rect = node => {
            const r=node.getBoundingClientRect()
            return [r.left+r.width/2, r.top+r.height/2]
          }
          window.offsetTest = {
            point:()=>rect(row.firstElementChild),
            lens:()=>rect(host.querySelector('[data-glass-lens]')),
            scale:()=>parseFloat(row.style.scale),
            close:()=>{ lens.destroy(); surface.destroy(); host.remove() },
          }
        }""", [direction, left, origin, scale])
        page.wait_for_function("() => offsetTest.lens()[0] > 40")
        page.mouse.move(*page.evaluate("offsetTest.point()"))
        page.mouse.down()
        try:
            page.wait_for_function("() => offsetTest.scale() > 1.03")
            point, lens = page.evaluate("() => [offsetTest.point(),offsetTest.lens()]")
            assert max(abs(x-y) for x, y in zip(point, lens)) < .5, (direction, point, lens)
        finally:
            page.mouse.up()
            page.evaluate("offsetTest.close(); delete window.offsetTest")


def controlled_rail(page):
    # A React state change re-renders both the group and its members. A
    # static photograph must not be traced again just to select a new tab.
    js, wait = page.evaluate, page.wait_for_function
    page.mouse.move(0, 0)
    js("renderControls(false)")
    wait("() => stage.current.dataset.follow==='false'")
    js("""async () => {
      const plate = dockCanvas.getContext('2d')
      window.drawPlate = plate.putImageData
      window.plateWrites = 0
      plate.putImageData = function(...args) {
        plateWrites++
        return drawPlate.apply(this,args)
      }
      window.waitFrames = async n => {
        while(n--) await new Promise(requestAnimationFrame)
      }
      window.row = pill.current.querySelector('nav')
      window.lifted = pill.current.querySelector(':scope > canvas')
      await waitFrames(5)
    }""")
    wait("() => !row.style.filter && !row.style.scale && !lifted.offsetWidth")
    # The previous button can still be finishing its release animation.
    assert js("""async () => {
      let quiet=0
      for (let i=0; i<120 && quiet<6; ++i) {
        const before=plateWrites
        await waitFrames(1)
        quiet = plateWrites===before ? quiet+1 : 0
      }
      return quiet===6
    }""")
    first = page.get_by_role("button", name="Explore")
    box = first.bounding_box()
    js("plateWrites=0")
    page.mouse.move(box["x"]+box["width"]/2,box["y"]+box["height"]/2)
    page.mouse.down()
    wait("() => lifted.offsetWidth && parseFloat(row.style.scale)>1.02")
    assert js("lifted.inert && getComputedStyle(lifted).pointerEvents==='none'")
    page.mouse.up()
    wait("() => document.querySelector('.readout').textContent==='Explore'")
    wait("() => !row.style.scale && !row.style.filter && !lifted.offsetWidth")
    assert js("plateWrites") == 0, js("plateWrites")
    # The same optical settings still need a new sample after a CSS move.
    js("renderControls(false,12)")
    wait("() => plateWrites>0")
    # Author scale must survive a second hold and release.
    js("row.style.scale='1.06'")
    page.mouse.down()
    wait("() => lifted.offsetWidth && row.style.filter")
    assert js("row.style.scale") == "1.06"
    page.mouse.up()
    wait("() => !row.style.filter && !lifted.offsetWidth")
    assert js("row.style.scale") == "1.06"
    js("row.style.scale=''; dockCanvas.getContext('2d').putImageData=drawPlate; renderControls()")
    wait("() => stage.current.dataset.follow==='true'")


def check(page, address, picture):
    faults = []
    def failure(error):
        faults.append(str(error)[:240])
        print(faults[-1], flush=True)
    page.on("pageerror", failure)
    page.set_default_timeout(20000)
    page.goto(address)
    js, wait = page.evaluate, page.wait_for_function
    wait("""() => document.querySelector('.controls > [data-liquid-surface=refracted]') && document.querySelector('[data-glass-lens]')?.style.width""")
    # The parent ref is attached after its child's first layout effect.
    wait("() => document.querySelector('.plate > [data-liquid-surface=refracted]')")
    assert js("window.pill.current === document.querySelector('.tabs')")
    assert js("document.querySelector('.readout > [data-liquid-surface=blur]') !== null")
    assert js("""() => {
      const style = getComputedStyle(document.querySelector('.readout > [data-liquid-surface=blur]'))
      return (style.backdropFilter || style.webkitBackdropFilter).includes('blur(9px)')
    }""")
    if picture:
        page.locator("#stage").screenshot(path=picture)
    # The active lens moves with a held pointer before committing selection.
    tabs = page.locator(".tabs")
    box = tabs.bounding_box()
    center = box["y"] + box["height"] / 2
    js("""() => {
      window.lensX = () => document.querySelector('[data-glass-lens]').getBoundingClientRect().left
      window.dockCanvas = document.querySelector('.controls > [data-liquid-surface] canvas')
      window.bridgeAlpha = () => dockCanvas.getContext('2d').getImageData(377,44,1,1).data[3]
    }""")
    # A stationary photo and its merged pieces need no recurring paints.
    assert js("""async () => {
      const frame = () => new Promise(requestAnimationFrame)
      await frame()
      await frame()
      const target = dockCanvas.getContext('2d')
      const paint = target.putImageData
      let repaints = 0
      target.putImageData = function (...args) { repaints++; return paint.apply(this, args) }
      for (let n=0;n<6;n++) await frame()
      target.putImageData = paint
      return repaints
    }""") == 0
    assert js("bridgeAlpha()") > 180
    # At rest the lens samples the actual rail. The active label is still
    # the original button, so no duplicate focus targets or text nodes.
    assert js("""() => {
      const chip = document.querySelector('[data-glass-lens] canvas')
      return chip.width>20 && chip.height>10 &&
        chip.getContext('2d').getImageData(chip.width/2,chip.height/2,1,1).data[3] > 0 &&
        getComputedStyle(document.querySelector('.tabs button')).getPropertyValue('--glass-coverage') === '100%'
    }""")
    x0 = js("lensX()")
    page.mouse.move(box["x"] + 50, center)
    page.mouse.down()
    page.mouse.move(box["x"] + 206, center, steps=5)
    wait("x => lensX() > x+65 && parseFloat(pill.current.style.getPropertyValue('--glass-press')) > .25", arg=x0)
    assert page.locator(".readout").text_content() == "Explore"
    assert js("document.querySelector('[data-glass-lens] canvas').width > 20")
    labels = tabs.locator("nav")
    wait("() => pill.current.querySelector('nav').style.filter.includes('ld-project-')")
    assert labels.locator("button").count() == 3
    if picture:
        page.locator("#stage").screenshot(path=picture.with_name(picture.stem+'-held.png'))
    if page.context.browser.browser_type.name == "chromium":
        # Same canvas and pose, with just the projected foreground toggled.
        # A filter declaration alone does not guarantee displaced glyphs.
        page.wait_for_timeout(540)
        before = Image.open(io.BytesIO(labels.screenshot())).convert("RGB")
        css = labels.evaluate("el=>{const f=el.style.filter;el.style.filter='none';return f}")
        flat = Image.open(io.BytesIO(labels.screenshot())).convert("RGB")
        labels.evaluate("(el,css)=>el.style.filter=css", css)
        diff = ImageChops.difference(before, flat).convert("L")
        assert sum(diff.histogram()[24:]) > 80, diff.getbbox()
    page.mouse.move(box["x"] + 302, center, steps=4)
    page.mouse.up()
    wait("() => document.querySelector('.readout').textContent === 'Saved'")
    wait("() => pill.current.style.getPropertyValue('--glass-press') === '0'")
    page.get_by_role("button", name="Saved").focus()
    page.keyboard.press("Home")
    wait("() => document.querySelector('.readout').textContent === 'Explore'")
    # A drag interrupted by a parent taking capture must spring back even
    # if the original surface never receives pointerup.
    js("pill.current.addEventListener('gotpointercapture',e=>window.pid=e.pointerId,{once:true})")
    page.mouse.move(box["x"] + 50, center)
    page.mouse.down()
    page.mouse.move(box["x"] + 470, center, steps=5)
    wait("x=>window.pid!=null && lensX()>x+180", arg=x0)
    assert js("lensX()") < x0+280
    assert js("""()=> {
       const pill = document.querySelector('[data-glass-lens]')
       return pill.getBoundingClientRect().width <= parseFloat(pill.style.width)*1.55
    }""")
    js("pill.current.releasePointerCapture(pid)")
    page.mouse.move(box["x"] + 480, center)
    wait("x=>Math.abs(lensX()-x)<.25 && pill.current.style.getPropertyValue('--glass-press')==='0'",arg=x0)
    page.mouse.up()
    assert page.locator(".readout").text_content() == "Explore"
    wait("() => !pill.current.querySelector('nav').style.filter")
    # Re-grab during the return stroke, reverse and cancel. Capture loss
    # must not leave a pressed button or a filter on the live text.
    page.mouse.move(box["x"] + 61, center)
    page.mouse.down()
    page.mouse.move(box["x"] + 294, center, steps=5)
    page.mouse.up()
    page.mouse.down()
    page.mouse.move(box["x"] + 80, center, steps=5)
    wait("x => lensX() < x+80", arg=x0)
    js("pill.current.dispatchEvent(new PointerEvent('pointercancel',{pointerId:pid,bubbles:true}))")
    page.mouse.up()
    wait("x=>Math.abs(lensX()-x-232)<.6 && !pill.current.querySelector('nav').style.filter", arg=x0)
    assert page.locator(".readout").text_content() == "Saved"
    assert js("!getSelection().toString()")
    # Scale is inherited from a preview frame. Event positions are in CSS
    # viewport pixels while the translated lens uses local dimensions.
    js("document.querySelector('.controls').style.transform='scale(.73)'")
    first = page.get_by_role("button",name="Explore")
    first.click()
    wait("""() => {
      const a = pill.current.querySelector('button').getBoundingClientRect()
      const b = pill.current.querySelector('[data-glass-lens]').getBoundingClientRect()
      return Math.abs(a.left-b.left)<.75 && Math.abs(a.width-b.width)<.75
    }""")
    assert first.get_attribute("aria-pressed") == "true"
    js("document.querySelector('.controls').style.transform=''")
    wait("() => bridgeAlpha()>180 && !pill.current.querySelector('nav').style.filter")
    # Increasing the gap beyond the merge radius must separate the bridge.
    js("document.querySelector('.controls').style.columnGap = '32px'")
    wait("() => bridgeAlpha() === 0")
    js("document.querySelector('.controls').style.columnGap = '11px'")
    wait("() => bridgeAlpha() > 180")
    listen = page.get_by_role("button", name="Listen")
    listen.click()
    assert listen.get_attribute("aria-pressed") == "true"
    # WebKit's system setting can skip buttons on Tab. Focus the actual
    # native control before testing keyboard activation.
    page.get_by_role("button", name="Saved").focus()
    page.keyboard.press("Space")
    wait("""() => document.querySelector('.readout').textContent === 'Saved'""")
    assert page.locator(".readout [data-liquid-surface=blur]").count() == 1
    page.get_by_role("button", name="Search").click()
    wait("""() => document.querySelector('.readout').textContent === 'Search'""")
    assert js("!errors.length"), js("errors")
    controlled_rail(page)
    offset_rail(page)
    # Accessible sliders and switches use the same imperative lens controller
    # as React. A bare surface has no optical layer of its own.
    js("""() => {
      const track = window.track = document.createElement('div')
      track.style.cssText = 'position:absolute;left:34px;top:350px;width:260px;height:44px'
      track.setAttribute('aria-label','Volume')
      document.body.append(track)
      window.control = mountGlassSurface(track,{bare:true,intro:false})
      window.values = []
      window.thumb = mountGlassLens(track,{control:'slider',value:.2,width:44,height:30,inset:3,
        onChange:v => values.push(v)})
    }""")
    slider = page.get_by_role("slider", name="Volume")
    slider.press("End")
    assert slider.get_attribute("aria-valuenow") == "1"
    page.mouse.move(269, 372)
    page.mouse.down()
    page.mouse.move(118, 372, steps=6)
    page.mouse.up()
    assert .23 < float(slider.get_attribute("aria-valuenow")) < .35
    assert js("values.length > 3")
    wait("() => parseFloat(track.style.getPropertyValue('--glass-fill')) < 100")
    # Disabling during capture cancels immediately. Re-enabling before
    # release must not revive the gesture or the browser's compatibility click.
    page.mouse.move(129, 372)
    page.mouse.down()
    page.mouse.move(154, 372)
    last = js("values.slice()")
    js("track.setAttribute('aria-disabled','true')")
    page.mouse.move(248, 372)
    js("track.removeAttribute('aria-disabled')")
    page.mouse.up()
    assert js("values") == last
    # A fast full-width move and reversal must not send the thumb off
    # its track even at the highest public elasticity. Measure the real
    # center each frame including the release, not just the final value.
    excursion = js("""async () => {
      control.update({elasticity:2})
      const chip = track.querySelector('[data-glass-lens]')
      const samples = []
      for(const [target,frames] of [[0,14],[1,5],[0,5],[1,48]]){
        thumb.update({value:target})
        for(let i=0;i<frames;i++){
          await new Promise(requestAnimationFrame)
          const rect = chip.getBoundingClientRect()
          samples.push(rect.left+rect.width/2-track.getBoundingClientRect().left)
        }
      }
      return [Math.min(...samples),Math.max(...samples),samples.at(-1)]
    }""")
    assert 16 <= excursion[0] < 60 and 220 < excursion[1] <= 244, excursion
    wait("() => Math.abs(parseFloat(track.style.getPropertyValue('--glass-fill'))-235)<.1")
    js("""thumb.destroy()
          track.setAttribute('aria-label','Sound')
          window.toggle = mountGlassLens(track,{control:'switch',value:0,onChange:v=>values.push(v)})""")
    toggle = page.get_by_role("switch",name="Sound")
    toggle.press("Space")
    assert toggle.get_attribute("aria-checked") == "true"
    page.mouse.click(190,372)
    assert toggle.get_attribute("aria-checked") == "false"
    js("""() => {
      const nodes = ['One','Two','Three'].map(name => {
        const b = document.createElement('button')
        b.textContent = name
        b.setAttribute('role','tab')
        track.append(b)
        return b
      })
      nodes[1].disabled = true
      toggle.update({control:'segments',value:0})
      track.style.display = 'flex'
    }""")
    assert js("!track.hasAttribute('aria-checked') && !track.hasAttribute('role')")
    first = page.get_by_role("tab",name="One")
    third = page.get_by_role("tab",name="Three")
    first.press("ArrowRight")
    assert first.get_attribute("aria-selected") == "false"
    assert third.get_attribute("aria-selected") == "true"
    assert js("track.querySelectorAll(':scope > canvas').length") == 0
    js("toggle.update({control:'tabs', value:0})")
    assert js("track.querySelectorAll(':scope > canvas').length") == 1
    js("toggle.update({control:'switch', value:0})")
    assert js("track.querySelectorAll(':scope > canvas').length") == 0
    js("toggle.destroy(); control.destroy()")
    assert not first.get_attribute("aria-selected")
    ownership = js("""() => {
      return ['','pan-y'].map(initial => {
        track.style.touchAction = initial
        const owned = mountGlassLens(track,{control:'switch'})
        track.style.touchAction = 'none'
        owned.destroy()
        return track.style.touchAction
      })
    }""")
    assert ownership == ["none","none"], ownership
    js("track.remove()")
    moving_media_root(page)
    # CSS-only content can still be displaced by the browser without reading
    # any page pixels. Check the actual composite independently from the canvas.
    js("""() => {
      window.stripes = document.createElement('div')
      stripes.style.cssText = 'position:absolute;left:50px;top:12px;width:300px;height:80px;' +
        'background:repeating-linear-gradient(90deg,#f00 0 7px,#00f 7px 19px)'
      document.querySelector('#grid').append(stripes)
      const pane = document.createElement('div')
      pane.style.cssText = 'position:absolute;left:20px;top:10px;width:240px;height:60px'
      stripes.append(pane)
      window.nativeGlass = mountGlassSurface(pane, { backdrop:null,intro:false,tintOpacity:0,
        frost:0,refraction:1,shadow:0,shine:0 })
    }""")
    stripe = page.locator('#grid > div').last
    # Compare a band, since a single ray can move by a whole stripe period.
    def outline():
        line = Image.open(io.BytesIO(stripe.screenshot())).convert('RGB')
        return [line.getpixel((x, 40))[2] for x in range(20, 120)]
    curved = outline()
    js("nativeGlass.update({refraction:0})")
    wait("() => !stripes.querySelector('[data-liquid-surface]').style.backdropFilter.includes('url')")
    flat = outline()
    assert flat[2] < 55 and flat[9] > 200, flat[:16]
    if page.context.browser.browser_type.name == 'chromium':
        assert sum(abs(x-y) for x,y in zip(curved[:16],flat[:16])) > 450, curved[:16]
        assert curved[28:] == flat[28:]
    js("nativeGlass.destroy(); stripes.remove()")
    js("Object.assign(window, probe()); void 0")
    wait("() => !!host.querySelector('[data-liquid-surface=refracted]')")
    assert js("read(32,30)") == [102, 150, 252, 255], js("read(32,30)")
    # Scroll the image and lens together, then scroll the lens within the
    # image. Only the second gesture changes the transmitted pixels.
    scroll = js("""async () => {
      const grid = host.parentElement
      const wrap = document.createElement('div'), spacer = document.createElement('div')
      const target = host.querySelector('canvas').getContext('2d')
      const write = target.putImageData
      const settle = async () => {
        for (let n=0;n<4;n++) await new Promise(requestAnimationFrame)
      }
      let paints = 0
      try {
        wrap.style.cssText = 'height:260px;overflow:auto'
        grid.before(wrap)
        wrap.append(grid)
        grid.style.overflow = 'auto'
        spacer.style.height = '460px'
        grid.append(spacer)
        await settle()
        target.putImageData = function (...args) { paints++; return write.apply(this,args) }
        wrap.scrollTop = 36
        await settle()
        const movedTogether = paints
        grid.scrollTop = 29
        await settle()
        return [wrap.scrollTop, movedTogether, grid.scrollTop, read(32,30)]
      } finally {
        target.putImageData = write
        spacer.remove()
        grid.style.overflow = ''
        wrap.replaceWith(grid)
        lens.update({})
      }
    }""")
    assert scroll == [36, 0, 29, [102,121,223,255]], scroll
    wait("() => read(32,30)[1] === 150")
    # A moving lens over a still photo samples one bounded patch. Validate
    # the coordinates at each step, including the first frame after settling.
    sweep = js("""async () => {
      const proto = CanvasRenderingContext2D.prototype
      const original = proto.getImageData
      const next = () => new Promise(requestAnimationFrame)
      let reads = 0
      proto.getImageData = function(...args) {
        if (args[2] > 1) reads++
        return original.apply(this, args)
      }
      const samples = []
      try {
        for (let n=1; n<=10; n++) {
          host.style.transform = 'translate(' + n*3 + 'px,' + n*2 + 'px)'
          lens.update()
          await next()
          samples.push(read(32,30))
        }
        return {samples,reads}
      } finally { proto.getImageData = original }
    }""")
    assert sweep['reads'] <= 1, sweep
    for n, pixel in enumerate(sweep['samples'], 1):
        assert pixel == [102+3*n, 150+2*n, (252+5*n)%255, 255], (n, pixel)
    js("host.style.transform = ''; lens.update()")
    wait("() => read(32,30)[0] === 102")
    # A transparent outline keeps its hole and its outside pixels clear.
    js("""() => {
      const shape = document.createElement('canvas')
      shape.width=shape.height=80
      const brush = shape.getContext('2d')
      brush.fillRect(0,0,80,80)
      brush.clearRect(25,25,30,30)
      lens.update({shape:shape.toDataURL()})
    }""")
    wait("() => read(120,40)[3] === 0 && read(89,40)[3] === 255 && read(32,40)[3] === 0")
    js("lens.update({shape:undefined})")
    wait("() => read(120,40)[3] === 255")
    # A nested cutout samples the outer scene directly, even when its parent
    # registered later. A transformed nested surface stays aligned.
    js("""() => {
      window.inside = document.createElement('div')
      inside.style.cssText = 'position:absolute;left:50px;top:10px;width:120px;height:60px'
      host.append(inside)
      window.slice = mountGlassSurface(inside, {cutout:true,refraction:0,frost:0,tintOpacity:0,backdropFit:'fill',intro:false})
      window.insidePixel = () => inside.querySelector('canvas').getContext('2d').getImageData(30,30,1,1).data[0]
    }""")
    wait("() => !!inside.querySelector('[data-liquid-surface=refracted]') && insidePixel() === 150")
    js("host.style.left = '100px'; lens.update()")
    wait("() => insidePixel() === 180")
    js("slice.destroy(); inside.remove()")
    wait("() => read(32,30)[0] === 132")
    js("host.style.width = '280px'")
    wait("() => host.querySelector('canvas').width === 280")
    js("lens.update({refraction:1})")
    wait("() => read(2,40)[0] > 109")
    # Count actual redraws. A resting meter must not request its own frames.
    js("""() => {
      window.rates = []
      lens.update({showFps:true, onFrame:fps => rates.push(fps)})
    }""")
    wait("() => !!host.querySelector('[data-glass-fps]')")
    js("""async () => {
      for (let i=0;i<7;i++) {
        lens.update({lightAngle:i})
        await new Promise(requestAnimationFrame)
      }
    }""")
    wait("() => rates.some(fps => fps > 0)")
    wait("() => rates.at(-1) === null && host.querySelector('[data-glass-fps]').textContent === 'Idle'")
    assert js("""async () => {
      const real = window.requestAnimationFrame
      let count = 0
      window.requestAnimationFrame = fn => { count++; return real(fn) }
      await new Promise(resolve => setTimeout(resolve,120))
      window.requestAnimationFrame = real
      return count
    }""") == 0
    js("lens.update({showFps:false, onFrame:undefined, lightAngle:0, followPointer:true, elasticity:0})")
    baseline = js("() => new Promise(resolve => requestAnimationFrame(() => resolve(read(2,40)[0])))")
    page.mouse.move(364, 602)
    wait("v => read(2,40)[0] !== v", arg=baseline)
    page.emulate_media(reduced_motion="reduce")
    wait("v => read(2,40)[0] === v", arg=baseline)
    page.get_by_role("textbox", name="Title").fill("Real input")
    assert page.get_by_role("textbox", name="Title").input_value() == "Real input"
    js("""async () => {
      const photo = window.photo = new Image()
      photo.style.cssText = 'position:absolute;width:240px;height:320px;object-fit:cover;object-position:right top'
      host.parentElement.prepend(photo)
      photo.src = url
      await photo.decode()
      lens.update({backdrop:undefined, backdropRoot:photo, backdropFit:undefined, refraction:0})
    }""")
    wait("() => read(32,30)[0] === 117")
    js("photo.style.objectPosition='left top'; lens.update()")
    wait("() => read(32,30)[0] === 132")
    # The 480 x 320 coordinate image must not be enlarged to fill a wider box.
    js("photo.style.width='960px'; photo.style.objectFit='none'; lens.update()")
    wait("() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve(true))))")
    assert js("read(32,30)") == [132, 150, 27, 255], js("read(32,30)")
    js("photo.style.objectFit='scale-down'; lens.update()")
    js("() => new Promise(resolve => requestAnimationFrame(() => resolve()))")
    assert js("read(32,30)") == [132, 150, 27, 255], js("read(32,30)")
    # The same image now fits inside 240 x 160. Below that it is transparent.
    js("photo.style.width='240px'; lens.update()")
    wait("() => read(32,70)[3] === 0")
    js("photo.style.objectFit='none'; lens.update()")
    wait("() => read(32,70)[3] === 255")
    js("host.style.transition='transform 120ms linear'; host.style.transform='translateX(5px)'")
    wait("() => read(32,30)[0] === 137")
    js("""() => {
      const next = document.createElement('canvas')
      next.width = 480
      next.height = 320
      const ctx = next.getContext('2d')
      ctx.fillStyle = '#37288b'
      ctx.fillRect(0, 0, next.width, next.height)
      photo.src = next.toDataURL()
    }""")
    wait("() => read(32,30)[0] === 55")
    js("photo.src='data:image/png;base64,AA=='")
    wait("() => errors.length === 1 && !!host.querySelector('[data-liquid-surface=blur]')")
    # A transparent rim is still drawn in CSS fallback. No stale opaque image.
    assert js("read(32,30)[3] < 128")
    js("photo.src=url")
    wait("() => !!host.querySelector('[data-liquid-surface=refracted]') && read(32,30)[0] === 137")
    js("lens.update({opaque:true})")
    wait("() => !!host.querySelector('[data-liquid-surface=opaque]')")
    js("lens.update({opaque:false, backdrop:new Blob(['invalid'])})")
    wait("() => errors.length === 2 && !!host.querySelector('[data-liquid-surface=blur]')")
    js("photo.dispatchEvent(new Event('error'))")
    assert js("errors.length") == 2
    js("lens.update({backdrop:url}); lens.update({backdrop:null}); lens.destroy(); lens.destroy()")
    assert js("host.children.length === 1 && !host.style.isolation && host.firstChild.value === 'Real input'")
    js("""mountGlassSurface(host, {backdrop:photo, onError:err => errors.push(String(err))}).destroy()
          photo.dispatchEvent(new Event('error'))
          closeApp()""")
    assert js("errors.length") == 2
    assert js("!document.querySelector('[data-liquid-surface]') && !pill.current")
    assert not faults, faults
    print("Passed React and DOM groups, drag selection, merge, slider, switch, shape masks, alignment, refraction, "
          "pointer, resize, reduced motion, image fallback and teardown")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", action="store_true")
    parser.add_argument("--browser", choices=BROWSERS, default="chrome")
    parser.add_argument("--picture", type=Path)
    parser.add_argument("--deps", type=Path, default=WEB / "build/react-check")
    parser.add_argument("--library", type=Path, default=WEB / "build/site/liquiddroid")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(dir=args.deps.resolve()) as tmp, sync_playwright() as pw:
        work = Path(tmp)
        prepare(work, args.source, args.library.resolve())
        with ThreadingHTTPServer(("127.0.0.1", 0), partial(Quiet, directory=tmp)) as server:
            threading.Thread(target=server.serve_forever, daemon=True).start()
            browser = launch(pw, args.browser)
            page = browser.new_page(viewport={"width": 800, "height": 800}, device_scale_factor=1)
            try:
                check(page, f"http://127.0.0.1:{server.server_port}/", args.picture)
            finally:
                browser.close()
                server.shutdown()


if __name__ == "__main__":
    main()
