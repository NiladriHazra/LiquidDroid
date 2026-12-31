"""Regenerate silent Web previews from real pointer and keyboard input.

Requires a running gallery, Python Playwright, Chromium, ffmpeg and cwebp.
The virtual clock is only for deterministic media. With --measure, use real
browser input, collect frame intervals and skip screenshots and encoding.
"""

import argparse
from datetime import datetime, timedelta, timezone
import json
import math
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
      const {art,appearance}=preset(key)
      window.id=null
      await ctrl.setBackdrop(url(art))
      ctrl.show(key,{...glassDefaults,appearance,...pickerStyle(key)})
      ctrl.pan(.5)
     }
     return featured.map(x=>x.id)
     }""", args.measure or "cpu")


def events(p, key):
    # Center the gestures in the 6:13 phone. Bottom bars follow the inset.
    # The lists start at the top and the spectrum expands on taller screens.
    offset = (VIEW["height"] - 400) / 2
    if key in ("list", "refresh", "color", "glass-tabs", "glass-wallpaper"):
        offset = 0
    if key == "dock":
        offset = VIEW["height"]/2 - 331
    if key == "tab-host":
        offset = VIEW["height"] - 56 - 31 - 331
    if key == "scaffold":
        offset = VIEW["height"] - 400

    def click(x=210, y=200, at=8, hold=9):
        y += offset
        yield (at - 2, lambda: p.mouse.move(x, y))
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
            yield from click(158, 211)
            yield from click(328, 56, 33, 6)
            yield from click(92, 56, 56, 5)
        elif k in ('dock', 'tab-host', 'scaffold'):
            yield from drag(60 if k != 'scaffold' else 71, 331 if k != 'scaffold' else 351, 230 if k != 'scaffold' else 281, 0, n=30)
            yield from click(137 if k != 'scaffold' else 164, 331 if k != 'scaffold' else 351, 53, 6)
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
        elif k in ['volume-slider', 'slider', 'adaptive-slider', 'wallpaper-layer']:
            row = 200 if k == 'volume-slider' else 218
            yield from drag(241, row, -120, 0, n=21)
            yield from drag(121, row, 191, 0, at=34, n=25)
        elif k == 'segments':
            yield from drag(82, 200, 256, 0)
        elif k in ('switch', 'app', 'theme'):
            yield from click(360, 200, 7, 12)
            yield from click(360, 200, 43, 12)
        elif k in ('menu', 'menu-item', 'menu-separator', 'actions', 'popover', 'sheet', 'select', 'alert'):
            yield from click()
            # Portrait menus have room below the anchor. Action sheets
            # attach to the bottom edge rather than the center of the phone.
            target = {'menu': (152, 315), 'menu-item': (142, 267), 'menu-separator': (132, 315),
                      'select': (152, 315), 'alert': (286, 246), 'actions': (210, 495),
                      'sheet': (210, 310)}
            (x, y) = target.get(k, (28, 26))
            yield from click(x, y, 45, 12)
        elif k == 'color-well':
            yield from click(364, 200)
            yield from drag(155, 185, 125, 36, at=28, n=24)
        elif k == 'editor':
            yield from click(312, 185, 6, 5)
            yield from click(150, 185, 17, 4)
            for (j, letter) in enumerate('Blue hour'):
                yield (27 + j * 4, lambda l=letter: p.keyboard.type(l))
        elif k == 'search':
            yield from click(160, 110)
            for (j, letter) in enumerate('day'):
                yield (20 + j * 5, lambda l=letter: p.keyboard.type(l))
            yield (45, lambda: p.keyboard.type('s'))
            yield from click(210, 210, 60, 6)
        elif k == 'countdown':
            yield from drag(275, 220, 0, -64, at=6, n=24)
            yield from drag(275, 178, 0, 96, at=40, n=23)
        elif k == 'timer':
            yield from drag(210, 220, 0, -96, at=5, n=24)
            yield from drag(312, 188, 0, 64, at=40, n=21)
        elif k == 'swipe':
            yield from drag(324, 146, -126, 0, 6, 14)
            yield from click(350, 146, 32, 5)
            yield from click(210, 264, 57, 5)
        elif k == 'reorder':
            yield from drag(380, 141, -2, 113)
        elif k == 'list':
            yield from click(212, 210)
            yield (34, lambda: p.mouse.move(210, 290))
            for i in range(16):
                yield (35 + i, lambda: p.mouse.wheel(0, 10))
        elif k == 'refresh':
            yield from click(210, 332)
        elif k == 'stepper':
            yield from click(355, 200)
            yield from click(355, 200, 30)
            yield from click(292, 200, 51)
        elif k == 'page-control':
            yield from click(186, 218)
            yield from click(234, 218, 28)
            yield from click(282, 218, 48)
        elif k == 'toolbar':
            yield from click(132, 200)
            yield from click(184, 200, 38)
        elif k == 'icon':
            yield from click(210, 200)
            yield from click(210, 200, 38)
        elif k == 'message':
            yield from click(210, 258)
            yield from click(210, 257, 44, 8)
        elif k == 'progress':
            yield from click(210, 222)
        elif k == 'unavailable':
            yield from click(210, 236)
        elif k == 'host':
            yield from click(210, 218)
            yield from click(210, 218, 45)
        elif k in ['native', 'material', 'wallpaper', 'portable']:
            y = 186 if k == 'native' else 218
            yield from click(210, y)
            yield from click(327, y, 40)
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
