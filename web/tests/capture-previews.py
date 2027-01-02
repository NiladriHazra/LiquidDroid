"""Regenerate silent Web previews from real pointer and keyboard input.

Requires a running gallery, Python Playwright, Chromium, ffmpeg and cwebp.
The virtual clock is only for deterministic media. With --measure, use real
browser input, collect frame intervals and skip screenshots and encoding.
"""

import argparse
from datetime import datetime, timedelta, timezone
import json
import math
import re
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

from playwright.sync_api import sync_playwright
from render_checks import BROWSERS, launch, watch_renderer

VIEW = {"width": 420, "height": 910}
FPS = 60  # Gestures are expressed in 30 Hz ticks. Capture both animation frames per tick.
FRAMES = 78 * FPS // 30
MODALS = {"menu", "menu-item", "menu-separator", "actions", "popover", "sheet", "select", "alert", "color-well"}
FIXTURE = '<body style="margin:0"><canvas style="display:block;width:420px;height:910px"></canvas></body>'


def virtual_clock(page, address):
    now = datetime(2026, 12, 29, 12, tzinfo=timezone.utc)
    page.clock.install(time=now)
    page.goto(address)
    page.clock.pause_at(now + timedelta(minutes=5))
    # Map Playwright's large virtual timer IDs into the signed WebIDL range
    # used by requestAnimationFrame in the Wasm bindings.
    page.evaluate("""() => {
        let serial = 0
        for (const [start,end] of [['requestAnimationFrame','cancelAnimationFrame'],['setTimeout','clearTimeout']]) {
            const set = window[start].bind(window), clear = window[end].bind(window)
            const handles = new Map()
            window[start] = (callback,...args) => {
                const id = ++serial
                handles.set(id,set((...params) => { handles.delete(id); callback(...params) },...args))
                return id
            }
            window[end] = id => {
                if (handles.has(id)) { clear(handles.get(id)); handles.delete(id) }
            }
        }
    }""")


def prepare(page, args, html):
    page.route("**/shot.html", lambda route: route.fulfill(content_type="text/html", body=FIXTURE))
    address = args.url.rstrip("/") + "/shot.html"
    if args.measure:
        page.goto(address)
    else:
        virtual_clock(page, address)
    page.evaluate("window.changes = 0")
    if html:
        return page.evaluate("""async()=>{
          for(const name of ['style','workbench','live-glass','gallery']) {
            const style=document.createElement('link')
            style.rel='stylesheet'
            style.href='./'+name+'.css'
            const load=new Promise((ok,fail)=>{style.onload=ok;style.onerror=fail})
            document.head.append(style)
            await load
          }
          document.body.innerHTML='<div id="playground"><div id="live"></div><div hidden id="glass-bar"><button>‹</button><span aria-live="polite">Pearl</span><button>›</button></div><div hidden id="quick-search"><input><div></div></div></div><div hidden id="scenes"></div>'
          const host=document.getElementById('playground')
          const {liveGlass}=await import('./live-glass.js')
          const {glassDefaults}=await import('./controls.js')
          const {surfaceItems}=await import('./surface-items.js')
          const {artworkFiles}=await import('./snippets.js')
          const {preset}=await import('./collection.js')
          const names=Object.keys(artworkFiles)
          const labels={pearl:'Pearl',ink:'Pearl Dark',lagoon:'Lagoon'}
          const bar=document.querySelector('#glass-bar')
          let art,scene
          function draw(){
            const src='./liquiddroid/'+artworkFiles[art]
            bar.querySelector('[aria-live]').textContent=labels[art]
            host.style.backgroundImage='url("'+src+'")'
            ctrl.update({...glassDefaults,backdropRoot:host,backdrop:src,backdropPosition:[.5,.5],intro:false})
          }
          function cycle(step){
            art=names[(names.indexOf(art)+step+names.length)%names.length]
            draw()
            changes++
          }
          for(const [i,b] of bar.querySelectorAll('button').entries())b.onclick=()=>cycle(i?1:-1)
          // Decode all sample wallpapers before advancing the virtual clock.
          await Promise.all(names.map(name=>{
            const image=new Image()
            image.src='./liquiddroid/'+artworkFiles[name]
            return image.decode()
          }))
          window.ctrl=liveGlass(host,()=>{changes++},cycle)
          for(const type of ['input','pointerdown'])host.addEventListener(type,()=>{
            if(scene==='plain'&&type==='input'||scene==='shape'&&type==='pointerdown')changes++
          })
          window.pick=key=>{
            scene=surfaceItems.find(item=>item.id===key).scene
            art=preset(key).art
            ctrl.select(scene)
            draw()
            window.id=key
          }
          ctrl.close=()=>ctrl.destroy()
          return surfaceItems.map(item=>item.id)
        }""")
    return page.evaluate("""async renderer=>{
     const {featured,preset}=await import('./collection.js')
     const {artworkFiles}=await import('./snippets.js')
     const {glassDefaults,pickerStyle}=await import('./controls.js')
     const {mount}=await import('./liquiddroid/index.js')
     const url=art=>'./liquiddroid/'+artworkFiles[art]
     window.ctrl=await mount(document.querySelector('canvas'),{component:'app',renderer,backdrop:url('ink'),onChange:(_,id)=>{window.id=id;changes++}})
     window.pick=async key=>{
      const {art,appearance}=preset(key,true)
      window.id=null
      await ctrl.setBackdrop(url(art))
      ctrl.show(key,{...glassDefaults,appearance,galleryStyle:"mobile",...pickerStyle(key)})
      ctrl.pan(.5)
     }
     return featured.map(x=>x.id)
     }""", args.measure or "cpu")


def events(p, key):
    # Use Rune's live geometry for pages and full-screen controls. The
    # surrounding 6:13 viewport has the same dimensions as the gallery.
    offset = (VIEW["height"] - 400) / 2
    if key in ("list", "scaffold", "refresh", "color", "glass-tabs", "glass-wallpaper",
               "search", "editor", "message", "swipe", "reorder", "progress", "native",
               "unavailable", "page-control"):
        offset = 0

    def point(name, dx=.5, dy=.5, role='button'):
        # Buttons may expose their name as text, an aria-label or labelledby.
        # Use the accessibility tree to locate a real pointer target.
        r = p.locator('[data-rune-a11y]').get_by_role(
            role, name=re.compile('^'+re.escape(name))).first.bounding_box(timeout=2000)
        assert r and r["width"] and r["height"], (key, name, r)
        return r["x"] + r["width"]*dx, r["y"] + r["height"]*dy - offset

    def click(x=210, y=200, at=8, hold=9):
        y += offset
        yield (at - 2, lambda: p.mouse.move(x, y))
        yield (at, p.mouse.down)
        yield (at + hold, p.mouse.up)

    def tap_when_visible(name, at, hold, role="button"):
        # The command list is built before any input. Resolve conditional
        # targets at playback time, after their opening animation and layout.
        def move():
            x, y = point(name, role=role)
            p.mouse.move(x, y + offset)
        yield (at - 2, move)
        yield (at, p.mouse.down)
        yield (at + hold, p.mouse.up)

    def drag(x, y, dx, dy, at=8, n=31):
        y += offset
        yield (at - 1, lambda: p.mouse.move(x, y))
        yield (at, p.mouse.down)
        steps = n * FPS // 30
        for j in range(1, steps + 1):
            t = (1 - math.cos(math.pi * j / steps)) / 2
            yield (at + j * 30 / FPS, lambda t=t: p.mouse.move(x + dx * t, y + dy * t))
        yield (at + n + 2, p.mouse.up)

    def actions(k):
        if k == 'glass-tabs':
            targets = p.locator(".lens-tabs button").evaluate_all("""items=>items.map(b=>{
              const r=b.getBoundingClientRect()
              return [r.left+r.width/2,r.top+r.height/2]
            })""")
            x, y = targets[0]
            yield from drag(x, y, targets[-1][0] - x, -8, at=6, n=25)
            yield from click(*targets[1], 50, 9)
        elif k == 'glass-volume':
            yield from drag(235, 200, -115, 0, n=18)
            yield from drag(120, 200, 189, 0, at=36, n=22)
        elif k == 'glass-switch':
            yield from click(188, 200)
            yield from drag(188, 200, 46, 0, at=37, n=21)
        elif k == 'glass-surface':
            yield from click(210, 200, 5, 3)
            yield (11, lambda: p.keyboard.press('ControlOrMeta+a'))
            for i,letter in enumerate('LiquidDroid'):
                yield (13 + i*4, lambda l=letter:p.keyboard.type(l))
            yield from click(42, 300, 63, 4)
        elif k == 'glass-wallpaper':
            for i,tick in [(1,9),(0,40)]:
                button = p.locator('#glass-bar button').nth(i)
                r = button.bounding_box()
                yield from click(r['x']+r['width']/2, r['y']+r['height']/2,tick,7)
        elif k.startswith('glass-'):
            yield from click(210,200,9,13)
            yield from click(210,200,44,11)
        elif k == 'color':
            yield from click(91, 346, 4, 3)
            yield from click(254, 581, 12, 3)
            yield from click(210, 346, 21, 3)
            yield from drag(183, 549, 118, -68, at=30, n=20)
            yield from drag(302, 774, -87, 0, at=55, n=10)
            yield from click(359, 866, 69, 4)
        elif k == 'calendar':
            yield from click(*point('Tuesday, June 15, 2027', role='gridcell'), 4, 4)
            yield from click(*point('Next month'), 13, 4)
            yield from tap_when_visible('July 2027', 23, 4)
            yield from tap_when_visible('Month', 39, 3, role='spinbutton')
            yield (44, lambda: p.keyboard.press('ArrowDown'))
            yield (54, lambda: p.keyboard.press('Escape'))
            yield from tap_when_visible('Wednesday, August 11, 2027', 69, 4, role='gridcell')
        elif k == 'dock':
            x, y = point('Home', role='tab')
            yield from drag(x, y, point('Settings', role='tab')[0]-x, 0, n=30)
            yield from click(*point('Saved', role='tab'), 50, 9)
        elif k == 'tab-host':
            yield from click(*point('Play'), 4, 6)
            x,y = point('Library', role='tab')
            yield from drag(x, y, point('Saved', role='tab')[0]-x, 0, at=16, n=22)
            yield from click(*point('Play'), 46, 6)
            yield from click(x, y, 61, 6)
        elif k == 'time':
            yield from drag(215, 222, 0, -81)
        elif k == 'date':
            yield from drag(210, 222, 0, -80)
        elif k == 'month-year':
            yield from drag(139, 162, 0, 95)
        elif k == 'wheel':
            yield from drag(210, 220, 0, -75)
        elif k == 'date-time':
            yield from drag(121, 207, 0, -89, at=5, n=21)
            yield from drag(293, 212, 0, -73, at=33, n=17)
            yield from click(361, 232, 61, 5)
        elif k in ('volume-slider', 'slider', 'adaptive-slider'):
            row = 200 if k == 'volume-slider' else 218
            yield from drag(210 if k == 'adaptive-slider' else 150, row, -85, 0, n=21)
            yield from drag(80, row, 254, 0, at=34, n=25)
        elif k == 'segments':
            yield from drag(82, 200, 256, 0)
        elif k in ('switch', 'app', 'theme'):
            yield from click(360, 200, 7, 12)
            yield from click(360, 200, 43, 12)
        elif k in ('menu', 'menu-item', 'menu-separator', 'actions', 'popover', 'sheet', 'select', 'alert'):
            trigger = {'select':'Medium','actions':'Move track','popover':'Golden hour'}
            yield from click(*(point(trigger[k]) if k in trigger else (210, 200)))
            # The selected item can move when type, width or the anchor
            # changes. Use the rendered action, including destructive Delete.
            menu = {'menu': 'Oldest', 'menu-item': 'Pin to top',
                    'menu-separator': 'Favorites', 'select': 'Large'}
            if k in menu:
                yield from tap_when_visible(menu[k], 42, 8, 'menuitem')
            elif k == 'popover':
                yield from click(28, 26, 42, 8)
            else:
                label = {'alert': 'Delete', 'actions': 'Archive', 'sheet': 'Done'}[k]
                yield from tap_when_visible(label, 42, 8)
        elif k == 'color-well':
            yield from click(*point('Change accent color'))
            yield from drag(155, 185, 125, 36, at=28, n=24)
        elif k == 'editor':
            yield from click(*point('Name', role='textbox'), 4, 5)
            yield (12, lambda: p.keyboard.press('ControlOrMeta+a'))
            for i,letter in enumerate('Evening on the coast'):
                yield (14+i*2, lambda l=letter:p.keyboard.type(l))
        elif k == 'search':
            yield from click(*point('Remove Favorites'), 4, 6)
            yield from tap_when_visible('Search places', 15, 4)
            for i,letter in enumerate('car'):
                yield (34+i*5, lambda l=letter:p.keyboard.type(l))
            yield from tap_when_visible('Carmel', 51, 4)
            yield from tap_when_visible('Close search', 59, 4)
        elif k == 'countdown':
            yield from drag(275, 220, 0, -64, at=6, n=24)
            yield from drag(275, 178, 0, 96, at=40, n=23)
        elif k == 'timer':
            yield from drag(210, 220, 0, -96, at=5, n=24)
            yield from drag(312, 188, 0, 64, at=40, n=21)
        elif k == 'swipe':
            x,y=point('Monterey')
            yield from click(x, y, 4, 5)
            yield from drag(324, y+56, -126, 0, 18, 15)
            yield from click(350, y+56, 44, 6)
        elif k == 'reorder':
            yield from drag(374, 267, -2, 146)
        elif k in ('list', 'scaffold'):
            x,y=point('Play Sea breeze')
            yield from click(x,y,5,6)
            yield (21, lambda: p.mouse.move(x,y))
            for i in range(28):
                yield (22+i,lambda:p.mouse.wheel(0,10))
        elif k == 'refresh':
            yield from click(*point('Refresh'),5,6)
            yield from click(*point('Point Lobos'),45,6)
        elif k == 'stepper':
            yield from click(355, 200)
            yield from click(355, 200, 30)
            yield from click(292, 200, 51)
        elif k == 'page-control':
            yield from click(*point('Monterey'),5,7)
            yield from click(*point('Page 3 of 4', role='tab'),28,7)
            yield from click(*point('Page 4 of 4', role='tab'),49,7)
        elif k in ('toolbar','icon'):
            x,y=point('Favorite')
            yield from click(x,y)
            yield from click(x,y,43)
        elif k == 'message':
            yield from click(*point('Meet at the beach?'),6,7)
            yield from click(90,335,49,7)
        elif k == 'progress':
            yield from click(*point('Start'),4,6)
        elif k == 'unavailable':
            yield from click(*point('Browse places'))
            yield from click(210,321,46,6)
        elif k == 'native':
            yield from click(*point('Ocean waves'))
            yield from click(*point('Play sounds', role='switch'),28,6)
            yield from drag(141,436,168,0,at=40,n=21)
        elif k == 'material':
            yield from click(*point('Notifications',.9,role='switch'))
            yield from click(210,231,42,7)
        elif k in ('host','wallpaper','wallpaper-layer','portable'):
            yield from click(210,200,5,6)
            yield from click(210,200,43,6)
        elif k in ['button', 'pane', 'icon-button', 'badge']:
            yield from click(210, 200, 9, 14)
        else:
            raise ValueError(k)
    return actions(key)


def measure(page, key):
    """Replay the same timed gestures through Playwright, outside its virtual clock."""
    page.evaluate("key=>pick(key)", key)
    page.wait_for_function("key=>window.id===key", arg=key)
    if key.startswith("glass-"):
        page.wait_for_selector("[data-liquid-surface=refracted]")
    page.wait_for_timeout(430)
    time_actions(page, key, sorted(events(page, key), key=lambda pair: pair[0]))


def time_actions(page, key, commands, *, screen=False):
    """Measure input on a real clock. Only standalone controls expose draw counters."""
    page.evaluate("""async screen=>{
      const {summarize}=await import('./liquiddroid/index.js')
      const intervals=[]
      const before=screen?null:ctrl.metrics?.()
      let last,frame
      function sample(t){
        if(last!=null && t>last)intervals.push(t-last)
        last=t
        frame=requestAnimationFrame(sample)
      }
      changes=0
      frame=requestAnimationFrame(sample)
      window.finish=()=>{
        cancelAnimationFrame(frame)
        const now=screen?null:ctrl.metrics?.()
        const renderer=now?(now.fallback?'cpu':'webgpu'):screen?'app':'canvas2d'
        const samples=now ? now.samples-before.samples : 0
        return summarize(intervals,{renderer,changes,draws:now?now.draws-before.draws:null,
          samples,meanCpu:samples?(now.cpu-before.cpu)/samples:null})
      }
    }""", screen)
    previous = 0
    for tick, action in commands:
        if tick > previous:
            # Preserve the hold duration even if sending an event takes a
            # long time. The output contains actual rAF intervals, not 30 fps.
            page.wait_for_timeout((tick - previous) * 1000 / 30)
        action()
        previous = tick
    page.wait_for_timeout(max(250, (78 - previous) * 1000 / 30))
    sample = page.evaluate("finish()")
    print(json.dumps({"component": key, **sample}), flush=True)
    if sample["draws"] == 0:
        raise RuntimeError(f"No Rune draw during {key}")
    if sample["changes"] == 0:
        raise RuntimeError(f"No value change during {key}")


def record(page, key, output):
    page.evaluate("key=>pick(key)", key)
    page.clock.run_for(430)
    assert page.evaluate("window.id") == key, key
    if key.startswith("glass-"):
        # A paused clock cannot issue the render requested by image.decode().
        # Advance it until this scene has produced its own refracted frame.
        for _ in range(100):
            if page.locator("[data-liquid-surface=refracted]").count():
                break
            page.wait_for_timeout(20)
            page.clock.run_for(32)
        else:
            raise RuntimeError(f"No refracted pixels for {key}")
    # Components may notify their initial value on mount. Require a
    # subsequent callback from this gesture before accepting the take.
    page.evaluate("window.changes = 0")
    commands = list(events(page, key))
    # Keep empty menus out of the gallery by choosing the open pose.
    encode(page, key, output, commands, 35 if key in MODALS else 0)


def encode(page, key, output, commands, still):
    clip, poster = output / "clips" / (key + ".mp4"), output / "posters" / (key + ".webp")
    encoder = [
        "ffmpeg", "-nostdin", "-loglevel", "error", "-threads", "1", "-f", "image2pipe",
        "-vcodec", "mjpeg", "-framerate", str(FPS), "-i", "-", "-c:v", "libx264", "-preset",
        "veryfast", "-crf", "16", "-pix_fmt", "yuv420p", "-threads", "2", "-an",
        "-movflags", "+faststart", "-y", str(clip),
    ]
    previous, changes = None, 0
    page.evaluate("window.changes = 0")
    with subprocess.Popen(encoder, stdin=subprocess.PIPE) as process:
        for frame in range(FRAMES):
            for tick, action in commands:
                if tick * FPS == frame * 30:
                    action()
            page.clock.run_for(round((frame + 1) * 1000 / FPS) - round(frame * 1000 / FPS))
            image = page.screenshot(type="jpeg", quality=98, scale="device")
            process.stdin.write(image)
            if previous and image != previous:
                changes += 1
            previous = image
            if frame * 30 == still * FPS:
                with TemporaryDirectory() as tmp:
                    source = Path(tmp) / "frame.png"
                    page.screenshot(path=source, scale="device")
                    subprocess.run(["cwebp", "-quiet", "-q", "90", str(source), "-o", str(poster)], check=True)
    if page.locator('[data-liquid-surface="refracted"]').evaluate_all(
            "els=>els.some(el=>!el.querySelector('canvas'))"):
        raise RuntimeError(f"Missing glass layer on {key}")
    if not page.evaluate('window.changes'):
        raise RuntimeError(f'No control response from {key}')
    if process.returncode or changes < 2:
        raise RuntimeError(f"Review {key} before publishing. Changed frames {changes}")
    print(key, changes, "changed frames", flush=True)


def tour(browser, args, pending):
    from tour_gestures import gestures, POSTER
    page = browser.new_page(viewport=VIEW, device_scale_factor=1.6)
    problems = watch_renderer(page)
    base = args.url.rstrip("/") + "/demo.html?renderer=" + (args.measure or "cpu") + "#/"
    if args.measure:
        page.goto(base + "materials")
    else:
        virtual_clock(page, base + "materials")
    keys = page.evaluate("async()=> (await import('./tour-list.js')).screens.map(item=>item.id)")
    for key in keys:
        if args.keys and key not in pending:
            continue
        page.evaluate("key=>location.hash='/'+key", key)
        ready = "id=>document.getElementById('demo').dataset.ready===id"
        if args.measure:
            page.wait_for_function(ready, arg=key)
        else:
            for _ in range(240):
                page.clock.run_for(50)
                if page.evaluate(ready, key):
                    break
                page.wait_for_timeout(35)
            else:
                raise RuntimeError(f"Screen did not load: {key}, {problems}")
        page.evaluate("async()=>{await document.fonts.ready}")
        advance = page.wait_for_timeout if args.measure else page.clock.run_for
        advance(470)
        page.evaluate("""()=>{
          const demo=document.getElementById('demo')
          window.observer?.disconnect()
          window.changes=0
          const changed=()=>window.changes++
          window.observer=new MutationObserver(changed)
          observer.observe(demo,{subtree:true,attributes:true,childList:true,
            attributeFilter:['data-value','aria-checked','aria-pressed','data-screen']})
          demo.oninput=demo.onscroll=changed
          demo.querySelector('.page').onscroll=changed
          const lens=demo.querySelector('.loupe')
          if(lens)observer.observe(lens,{attributes:true,attributeFilter:['style']})
        }""")
        commands = gestures(page, key)
        if args.measure:
            time_actions(page, "tour/" + key, commands, screen=True)
        elif args.audit:
            last = 0
            for tick, action in commands:
                now = round(tick*1000/30)
                if now > last:
                    page.clock.run_for(now-last)
                action()
                last = now
            page.clock.run_for(360)
            state = page.evaluate("""()=>({
              changes,screen:document.querySelector('main').dataset.screen,
              value:document.querySelector('canvas[data-demo]')?.dataset.value,
              overflow:document.querySelector('.page').scrollWidth-innerWidth
            })""")
            print(key, json.dumps(state), flush=True)
            if not state["changes"] or state["overflow"] > 0:
                raise RuntimeError(f"Check controls on {key}")
        else:
            encode(page, key, args.output, commands, POSTER.get(key, 0))
        pending.discard(key)
        if problems:
            raise RuntimeError(problems)
    page.close()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:4521")
    parser.add_argument("--output", type=Path, default=Path("build/previews"))
    parser.add_argument("--browser", choices=BROWSERS, default="chromium")
    parser.add_argument("--measure", choices=("auto", "cpu"), help="Measure live gestures instead of recording")
    parser.add_argument("--tour", action="store_true", help="Capture the 32 live app screens")
    parser.add_argument("--audit", action="store_true", help="Replay tour gestures without encoding")
    parser.add_argument("keys", nargs="*")
    args = parser.parse_args()
    if args.audit and (not args.tour or args.measure):
        parser.error("Use --audit with --tour alone to replay on a virtual clock")
    if args.tour and args.output == Path("build/previews"):
        args.output = Path("build/app-previews")
    if not args.measure and not args.audit:
        for directory in ("clips", "posters"):
            (args.output / directory).mkdir(parents=True, exist_ok=True)
    pending = set(args.keys)
    with sync_playwright() as pw:
        browser = launch(pw, args.browser)
        try:
            if args.tour:
                tour(browser, args, pending)
            for html in (() if args.tour else (False, True)):
                if args.keys and not any(key.startswith("glass-") == html for key in pending):
                    continue
                page = browser.new_page(viewport=VIEW, device_scale_factor=1.6)
                problems = watch_renderer(page)
                ids = prepare(page, args, html)
                for key in ids:
                    if args.keys and key not in pending:
                        continue
                    if args.measure:
                        measure(page, key)
                    else:
                        record(page, key, args.output)
                    pending.discard(key)
                    if problems:
                        raise RuntimeError(problems)
                page.evaluate("ctrl.close()")
                page.close()
        finally:
            browser.close()
    if pending:
        parser.error(f"Unknown component IDs {sorted(pending)}")


if __name__ == "__main__":
    main()
