"""Exercise the distributed React entry in a temporary client.

Run from web/ after building the distribution and installing Python Playwright.
    npm install --prefix build/react-check --no-audit --no-fund react@19 react-dom@19 @types/react@19 @types/react-dom@19 typescript@5 esbuild@0.25
    python3 tests/react.py --browser chrome
Use matching React 18 packages and a separate --deps folder to check the older peer.
"""
import argparse
import json
import shutil
import subprocess
import tempfile
import threading
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from playwright.sync_api import sync_playwright

WEB = Path(__file__).resolve().parents[1]


class QuietServer(SimpleHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def do_GET(self):
        if self.path.endswith(".wasm"):
            self.server.loading.set()
            self.server.release.wait(timeout=90)
        super().do_GET()


def build_client(work, source):
    pkg = work / "node_modules" / "liquiddroid-web"
    shutil.copytree(WEB / "build/site/liquiddroid", pkg,
                    ignore=shutil.ignore_patterns("*.br", "*.gz"))
    if source:  # Test a source edit without overwriting a running studio.
        for name in ("react.js", "react.d.ts"):
            shutil.copyfile(WEB / "react" / name, pkg / name)
        manifest = json.loads((pkg / "package.json").read_text())
        manifest["exports"] = {".": "./index.js", "./react": "./react.js"}
        (pkg / "package.json").write_text(json.dumps(manifest))

    def run(command, *args):
        binary = work.parent / "node_modules/.bin" / command
        if not binary.exists():
            binary = command
        subprocess.run([binary, *args], cwd=work, check=True)

    shutil.copyfile(WEB / "tests/react-app.tsx", work / "app.tsx")
    run("tsc", "--noEmit", "--strict", "--moduleResolution", "bundler", "--module", "esnext",
        "--target", "es2022", "--jsx", "react", "app.tsx")
    run("node", "--input-type=module", "-e", """
      import { createElement } from 'react'
      import { renderToString } from 'react-dom/server'
      import * as bindings from 'liquiddroid-web/react'
      const views = Object.entries(bindings).filter(([name]) => name !== 'LiquidControl')
      if (views.length !== 51) throw Error('Expected 51 named controls')
      for (const [name, View] of views) {
        const html = renderToString(createElement(View, { label: name }))
        if (!html.includes('<canvas') || !html.includes('aria-label="' + name + '"')) throw Error(name)
      }
    """)
    # Bundle the test app's React peer locally. The package itself is served
    # unmodified so its imports, Wasm and wallpaper must resolve on their own.
    (work / "peer.js").write_text("""
      export { createElement, createRef, forwardRef, Fragment, StrictMode, useEffect,
        useImperativeHandle, useLayoutEffect, useReducer, useRef, useState } from 'react'
      export { createRoot } from 'react-dom/client'
    """)
    run("esbuild", "peer.js", "--bundle", "--format=esm", "--outfile=runtime.js", "--log-level=error")
    run("esbuild", "app.tsx", "--format=esm", "--outfile=app.js", "--log-level=error")
    (work / "index.html").write_text("""<!doctype html><meta charset="utf-8"><link rel="icon" href="data:,">
      <script type="importmap">{"imports":{
        "react":"./runtime.js","react-dom/client":"./runtime.js",
        "liquiddroid-web/react":"./node_modules/liquiddroid-web/react.js"}}</script>
      <main id="app"></main><script type="module" src="./app.js"></script>""")


def observer_timing(page, server):
    # The real renderer can coalesce writes before the next paint. Exercise the
    # other legal delivery orders deterministically in a separate client.
    page.route("**/liquiddroid-web/index.js", lambda route: route.fulfill(
        content_type="text/javascript", body="""
        export async function mount(canvas, options) {
          let value = options.value
          const emit = next => options.onChange(next, options.component)
          window.writes = []
          window.edit = next => { value = next; emit(next) }
          queueMicrotask(() => options.onSnapshot(value, options.component))
          return {
            setValue(next) {
              writes.push(next)
              if (next === value) return
              value = next
              if (window.delivery === 'each') queueMicrotask(() => emit(next))
              if (window.delivery === 'latest' && !next) queueMicrotask(() => emit(value))
            },
            async setBackdrop() {}, close() {}
          }
        }
        """))
    page.goto(f"http://127.0.0.1:{server.server_port}/")
    page.wait_for_function("() => window.demo?.ref.current?.surface")
    for delivery in ("each", "latest", "silent"):
        page.evaluate("mode => { window.delivery = mode; writes.length = 0 }", delivery)
        page.get_by_role("button", name="Pulse from React").click()
        assert page.evaluate("writes") == [True, False]
        assert not page.evaluate("demo.events"), page.evaluate("demo.events")
        # Suppression must expire even if one or both writes were coalesced.
        page.evaluate("edit(true)")
        page.wait_for_function("() => document.querySelector('output').textContent === 'true'")
        assert page.evaluate("demo.events.splice(0)") == [[True, "switch", "Spatial audio"]]
        page.get_by_role("button", name="Toggle from React").click()
    page.close()


def exercise(page, server):
    failures, requests = [], []
    def failed(error):
        failures.append(str(error)[:320])
        print(failures[-1], flush=True)

    page.on("pageerror", failed)
    page.on("request", lambda request: requests.append(request.url))
    page.on("console", lambda msg: failed(msg.text) if msg.type == "error" else None)
    page.set_default_timeout(30000)
    page.goto(f"http://127.0.0.1:{server.server_port}/", wait_until="domcontentloaded")
    wait = page.wait_for_function
    js = page.evaluate

    def switch(label, on):
        wait("""([label, on]) => {
            const node = document.querySelector('[data-rune-a11y] [role=switch]')
            return node?.getAttribute('aria-checked') === String(on) &&
              (node.getAttribute('aria-label') === label || node.textContent.includes(label))
        }""", arg=[label, on])

    def press(role, label, fraction=0.5):
        rect = page.locator("[data-rune-a11y]").get_by_role(role, name=label, exact=True).bounding_box()
        assert rect and rect["width"] > 0 and rect["height"] > 0
        page.mouse.click(rect["x"] + rect["width"] * fraction, rect["y"] + rect["height"] / 2)

    # Unmount an in-flight initialization and replace its props before the
    # shared Wasm promise settles. Neither obsolete mount may call the host.
    wait("() => window.demo?.ref.current?.canvas?.id")
    js("demo.clear()")
    wait("() => !demo.ref.current")
    js("demo.audio('Pending')")
    wait("() => demo.ref.current?.canvas?.id")
    js("demo.audio()")
    wait("() => demo.ref.current.canvas.getAttribute('aria-label') === 'Spatial audio'")
    assert server.loading.wait(timeout=10)
    server.release.set()
    wait("() => window.demo?.ref.current?.surface || window.demo?.errors.length", timeout=60000)
    assert not js("demo.errors"), js("demo.errors")
    switch("Spatial audio", False)
    wait("() => demo.ref.current.canvas.style.backgroundImage.includes('pearl.png')")
    assert js("demo.surfaces.length === 1 && !demo.events.length")
    assert js("demo.ref.current.surface === demo.surfaces[0]")
    page.get_by_role("button", name="Pulse from React").click()
    switch("Spatial audio", False)
    assert not js("demo.events"), js("demo.events")
    press("switch", "Spatial audio")
    wait("() => document.querySelector('output').textContent === 'true'")
    switch("Spatial audio", True)
    page.get_by_role("button", name="Toggle from React").click()
    switch("Spatial audio", False)
    js("demo.audio('Night mode', false)")
    switch("Night mode", False)
    press("switch", "Night mode")
    wait("() => demo.events.length >= 2")
    switch("Night mode", False)
    assert js("demo.events") == [[True, "switch", "Spatial audio"], [True, "switch", "Night mode"]]
    assert js("demo.surfaces.length") == 1
    js("demo.audio('Night mode', true, true)")
    wait("() => demo.surfaces.length === 2")
    switch("Night mode", False)
    assert not js("demo.ref.current.canvas.style.backgroundImage")
    assert js("document.querySelectorAll('[data-rune-a11y]').length") == 1
    js("demo.slider(.25)")
    wait("() => document.querySelector('[role=slider]')?.getAttribute('aria-valuenow') === '0.25'")
    js("demo.slider(.75)")
    press("slider", "Gain", 0.6)
    wait("() => demo.events.at(-1)?.[1] === 'slider'")
    assert abs(float(js("demo.events.at(-1)[0]")) - 0.6) < 0.08

    js("demo.scene('switch', undefined, true)")
    switch("Spatial audio", True)
    assert js("""async () => {
      try { await demo.ref.current.surface.measure({frames:4}) }
      catch (error) { return /motion/i.test(error.message) }
    }""")
    # Neither style change below changes the initial value. The first real
    # edit must be reported, then rolled back by the controlled prop.
    start = js("demo.events.length")
    assert start == 3, js("demo.events")
    for style in ("compact", "mobile", "compact"):
        js("""style=>demo.scene('switch', undefined, true,
          {galleryStyle:style, value:true, label:style})""", style)
        switch(style, True)
        assert js("demo.events.length") == start, js("demo.events")
        press("switch", style)
        wait("n=>demo.events.length>n", arg=start)
        switch(style, True)
        assert js("n=>demo.events.slice(n)", start) == [[False, "switch"]]
        start += 1
    js("demo.scene('timer', undefined, true, {durationStyle:'clock'})")
    page.get_by_role("button", name="Start", exact=True).wait_for(state="attached")
    js("demo.scene('timer', undefined, true, {durationStyle:'wheels',value:0})")
    wait("()=>document.querySelectorAll('[role=spinbutton]').length===3")
    assert js("demo.events.length") == start, js("demo.events")
    last = page.get_by_role("spinbutton").last
    r = last.bounding_box()
    page.mouse.click(r["x"] + r["width"] / 2, r["y"] + r["height"] / 2 + 38)
    wait("n=>demo.events.length>n", arg=start)
    assert js("n=>demo.events.slice(n)", start) == [[1, "timer"]], js("demo.events")
    wait("()=>[...document.querySelectorAll('[role=spinbutton]')].every(n=>n.getAttribute('aria-valuetext')==='0')")
    count = js("demo.surfaces.length")
    js("demo.scene('calendar', './node_modules/liquiddroid-web/lagoon.svg')")
    page.get_by_role("button", name="Next month").wait_for(state="attached")
    wait("() => demo.ref.current.canvas.style.backgroundImage.includes('lagoon.svg')")
    # Sorting and removing duplicates are normalization, not user edits. The
    # range and multiple modes must not emit a transient empty selection.
    start = js("demo.events.length")
    for kind, value, selected in [
        ('multiple', '2028-02-20,2028-02-07,2028-02-20', 2),
        ('range', '2028-02-11/2028-02-07', 5),
        ('single', '2028-02-07', 1),
    ]:
        js("([mode,value])=>demo.calendar(mode,value)", [kind, value])
        wait("""n => document.querySelectorAll('[id^=calendar-day-][aria-selected=true]').length===n &&
          document.querySelector('[role=gridcell][id^=calendar-day-2028-02-07]')?.getAttribute('aria-selected')==='true'""", arg=selected)
        assert js("demo.events.length") == start, js("demo.events")
    for kind, columns in [('timer', 3), ('countdown', 2)]:
        js("id=>demo.duration(id,4530)", kind)
        wait("n=>document.querySelectorAll('[role=spinbutton]').length===n", arg=columns)
        js("id=>demo.duration(id,8492)", kind)
        page.wait_for_function("""()=>document.querySelector('[role=spinbutton]').getAttribute('aria-valuetext')==='2'""")
        assert js("demo.events.length") == start, js("demo.events")
    # The Mobile examples have different stop counts from compact embeds.
    # A rounded prop should never loop back through the owner's event handler.
    for value, caption in [(.52, 'Auto'), (.89, 'Strong'), (.1, 'Soft')]:
        js("v=>demo.mobileBrightness(v)", value)
        wait("s=>document.querySelector('[role=slider]')?.getAttribute('aria-valuetext')===s", arg=caption)
        assert js("demo.events.length") == start, js("demo.events")
    for value, minute in [('08:28', '25'), ('12:57', '55')]:
        js("v=>demo.mobileTime(v)", value)
        wait("s=>[...document.querySelectorAll('[role=spinbutton]')].some(e=>e.getAttribute('aria-valuetext')===s)", arg=minute)
        assert js("demo.events.length") == start, js("demo.events")
    js("demo.color('#29A9FFFF')")
    page.get_by_role('button', name='Close color picker').wait_for(state="attached")
    js("demo.color('#144200FF')")
    wait("""()=>document.querySelector('[data-rune-a11y]').innerText.includes('#144200')""")
    assert js("demo.events.length") == start, js("demo.events")
    js("demo.scene('switch')")
    switch("Spatial audio", True)
    wait("() => demo.ref.current.canvas.style.backgroundImage.includes('pearl.png')")
    # Compare the actual transmitted pixels and the callback/scene lifetime,
    # both when props disappear in place and when they disappear on show().
    js("""() => {
      window.sampleGlass = () => {
        const canvas = document.querySelector('[data-liquiddroid-optics]')?.shadowRoot.querySelector('canvas')
        if (!canvas || canvas.width < 100) return ''
        const rgba = canvas.getContext('2d').getImageData(0,0,canvas.width,canvas.height).data
        let samples = ''
        for (let i=0; i<rgba.length; i+=4*67)
          if (rgba[i+3]) samples += String.fromCharCode(rgba[i], rgba[i+1], rgba[i+2], rgba[i+3])
        return samples
      }
      window.customLens = { appearance:'light', quality:'full', label:'Custom audio',
        tint:'#c40020', tintOpacity:.92, refraction:1.4, strength:.2, depth:15,
        frost:12, zoom:1.12, dispersion:.49, shine:.45, lightAngle:42, shadow:.08,
        saturation:.48, brightness:.73, elasticity:.65, merge:7, followPointer:true }
    }""")
    wait("() => sampleGlass().length > 30")
    js("window.baseline = sampleGlass(); demo.scene('switch', undefined, false, customLens)")
    switch("Custom audio", True)
    wait("() => sampleGlass().length && sampleGlass() !== baseline")
    js("demo.scene('switch')")
    switch("Spatial audio", True)
    wait("() => sampleGlass() === baseline")
    js("demo.scene('slider', undefined, false, customLens)")
    page.locator("[data-rune-a11y]").get_by_role("slider", name="Custom audio").wait_for(state="attached")
    wait("() => sampleGlass().length && sampleGlass() !== baseline")
    js("demo.scene('switch')")
    switch("Spatial audio", True)
    wait("() => sampleGlass() === baseline")
    assert js("demo.surfaces.length") == count
    assert js("demo.events.length") == 7, js("demo.events")
    names = js("demo.names")
    assert len(names) == 51
    for name in names:
        count += 1
        js("name => demo.named(name)", name)
        wait("""count => {
          const mirror = document.querySelector('[data-rune-a11y]')
          return demo.surfaces.length > count || (demo.surfaces.length === count &&
            demo.ref.current?.surface?.metrics().draws > 0 &&
            document.querySelectorAll('[data-rune-a11y]').length === 1 &&
            !!(mirror.innerText.trim() || mirror.querySelector('[aria-label]')))
        }""", arg=count)
        assert js("demo.surfaces.length") == count, (name, count)
        assert not js("demo.errors"), name
    js("demo.clear()")
    wait("() => !demo.ref.current && !document.querySelector('[data-rune-a11y], canvas')")
    js("demo.audio('Remounted')")
    switch("Remounted", False)
    page.locator("[data-rune-a11y]").get_by_role("switch", name="Remounted").press("Space")
    switch("Remounted", True)
    js("demo.unmount()")
    assert js("!demo.ref.current && !document.querySelector('[data-rune-a11y], canvas')")
    assert js("""demo.surfaces.every(surface => {
      try { surface.metrics() } catch (error) { return /disposed/.test(error.message) }
    })""")
    assert sum(url.endswith(".wasm") for url in requests) == 1
    assert not js("demo.errors"), js("demo.errors")
    assert not failures, failures
    print("Passed type checks, 51 server and browser controls, Strict Mode, real input, controlled and uncontrolled "
          "updates, optical reset, scene reuse, reduced motion, backdrop, unmount, remount and one Wasm fetch")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--browser", choices=("chrome", "chromium", "webkit"), default="chrome")
    parser.add_argument("--deps", type=Path, default=WEB / "build/react-check")
    parser.add_argument("--source", action="store_true")
    args = parser.parse_args()
    deps = args.deps.resolve()
    with tempfile.TemporaryDirectory(dir=deps) as folder:
        work = Path(folder)
        build_client(work, args.source)
        with ThreadingHTTPServer(("127.0.0.1", 0), partial(QuietServer, directory=str(work))) as server:
            server.loading = threading.Event()
            server.release = threading.Event()
            threading.Thread(target=server.serve_forever, daemon=True).start()
            with sync_playwright() as pw:
                engine = pw.webkit if args.browser == "webkit" else pw.chromium
                browser = engine.launch(channel="chrome" if args.browser == "chrome" else None)
                page = browser.new_page()
                try:
                    observer_timing(browser.new_page(), server)
                    exercise(page, server)
                except Exception:
                    print(page.evaluate("""() => [window.demo?.errors, window.demo?.events?.slice(-3),
                      window.demo?.surfaces.length, window.demo?.ref.current?.surface?.metrics(),
                      window.demo?.readyLog?.slice(-12),
                      document.querySelector('canvas')?.getAttribute('aria-label'),
                      document.querySelectorAll('[data-rune-a11y]').length,
                      document.querySelector('[data-rune-a11y]')?.innerText.slice(0,100),
                      document.querySelector('[role=switch], [role=slider]')?.outerHTML.slice(0,500)]"""))
                    raise
                finally:
                    server.release.set()
                    browser.close()
                    server.shutdown()


if __name__ == "__main__":
    main()
