"""Run with the isolated dependencies in tests/react.py after building the package."""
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
PAGE = """<!doctype html><meta charset=utf-8><link rel=icon href="data:,">
<style>
*{box-sizing:border-box}
body{margin:0;color:white;background:#212329;font:16px system-ui}
#stage{height:440px;position:relative;background:url('./pearl.png') center/cover}
.controls{display:flex;justify-content:center;gap:14px;position:absolute;left:0;right:0;top:40%}
.tabs,.search{display:flex;align-items:center;padding:7px;gap:2px}
button{font:600 17px system-ui;border:0;color:inherit;background:none;border-radius:40px;
  cursor:pointer;text-shadow:0 1px 3px #10203044;display:grid;place-items:center;height:50px;width:114px}
button[aria-pressed=true]{background:#ffffff47;box-shadow:inset 0 1px 1px #ffffff70}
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


def prepare(work, source):
    package = work / "node_modules/liquiddroid-web"
    package.mkdir(parents=True)
    library = WEB / "build/site/liquiddroid"
    for name in ["surface.js", "surface-core.js", "surface.d.ts", "surface-core.d.ts"]:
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
    """], cwd=work, check=True)
    subprocess.run([tools / "esbuild", "app.tsx", "--bundle", "--format=esm",
                    "--outfile=app.js", "--log-level=error"], cwd=work, check=True)


def check(page, address, picture):
    faults = []
    page.on("pageerror", lambda error: faults.append(str(error)[:240]))
    page.set_default_timeout(20000)
    page.goto(address)
    js, wait = page.evaluate, page.wait_for_function
    wait("""() => document.querySelectorAll('[data-liquid-surface=refracted]').length === 2""")
    assert js("window.pill.current === document.querySelector('.tabs')")
    assert js("document.querySelectorAll('[data-liquid-surface=blur]').length === 1")
    assert js("""() => {
      const style = getComputedStyle(document.querySelector('[data-liquid-surface=blur]'))
      return (style.backdropFilter || style.webkitBackdropFilter).includes('blur(9px)')
    }""")
    if picture:
        page.locator("#stage").screenshot(path=picture)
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
    js("Object.assign(window, probe()); void 0")
    wait("() => !!host.querySelector('[data-liquid-surface=refracted]')")
    assert js("read(32,30)") == [102, 150, 252, 255], js("read(32,30)")
    js("host.style.left = '100px'; lens.update()")
    wait("() => read(32,30)[0] === 132")
    js("host.style.width = '280px'")
    wait("() => host.querySelector('canvas').width === 280")
    js("lens.update({refraction:1})")
    wait("() => read(2,40)[0] > 109")
    js("lens.update({followPointer:true, elasticity:0})")
    baseline = js("read(2,40)[0]")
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
      lens.update({backdrop:photo, backdropRoot:undefined, backdropFit:undefined, refraction:0})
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
    assert js("host.querySelector('canvas').width === 1")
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
    print("Passed typed React and DOM surfaces, native controls, alignment, refraction, "
          "pointer, resize, reduced motion, image fallback and teardown")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", action="store_true")
    parser.add_argument("--browser", choices=("chrome", "webkit"), default="chrome")
    parser.add_argument("--picture", type=Path)
    parser.add_argument("--deps", type=Path, default=WEB / "build/react-check")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(dir=args.deps.resolve()) as tmp, sync_playwright() as pw:
        work = Path(tmp)
        prepare(work, args.source)
        with ThreadingHTTPServer(("127.0.0.1", 0), partial(Quiet, directory=tmp)) as server:
            threading.Thread(target=server.serve_forever, daemon=True).start()
            browser = pw.webkit.launch() if args.browser == "webkit" else pw.chromium.launch(channel="chrome")
            page = browser.new_page(viewport={"width": 800, "height": 800}, device_scale_factor=1)
            try:
                check(page, f"http://127.0.0.1:{server.server_port}/", args.picture)
            finally:
                browser.close()
                server.shutdown()


if __name__ == "__main__":
    main()
