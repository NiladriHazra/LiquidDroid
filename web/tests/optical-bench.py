"""Exercise the live Glass Surface benchmark without building Rune or opening the studio."""
import argparse
import json
import math
import shutil
import tempfile
import threading
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from playwright.sync_api import sync_playwright


WEB = Path(__file__).resolve().parents[1]
PAGE = """<!doctype html>
<meta charset="utf-8"><meta name="viewport" content="width=device-width">
<link rel="icon" href="data:,">
<link rel="stylesheet" href="./style.css">
<link rel="stylesheet" href="./optical-bench.css">
<style>
  body{max-width:820px;margin:auto;padding:240px 16px 580px}
  #playground{position:relative;display:grid;place-items:center;height:260px;
    background:url('./lagoon.svg') center/cover;border-radius:22px}
  #glass{width:min(300px,94%);height:62px;display:grid;place-items:center;font-size:17px}
  h2{letter-spacing:-.03em}
</style>
<div id="playground"><div id="glass">Glass Surface</div></div>
<section id="measure" hidden></section>
<script type="module">
import {mountGlassSurface} from './surface-core.js'
import {opticalBench} from './optical-bench.js'
const stage=document.querySelector('#playground')
const settings={refraction:1.25,lightAngle:10,zoom:1,depth:20,frost:5,elasticity:1,
  tint:'auto',tintOpacity:.7,brightness:1,backdrop:'./lagoon.svg',intro:false,radius:31}
const surface=mountGlassSurface(document.querySelector('#glass'),settings)
const calls=[], writes=[]
let measuring = false
const ctx=stage.querySelector('canvas').getContext('2d')
// Verify that the rendering hook tracks real writes to this specific canvas.
const put=ctx.putImageData
ctx.putImageData=function(...args){
  if(measuring)writes.push(performance.now())
  return put.apply(this,args)
}
const panel=opticalBench(document.querySelector('#measure'),()=>({
  stage, settings, scene:'tabs', artwork:'blob:private-photo-url', pan:.5,
  update:patch=>{measuring=Boolean(patch.onDraw);calls.push(patch);surface.update(patch)}
}))
panel.select(true)
Object.assign(window,{panel,surface,settings,calls,writes,stage})
</script>"""


class Quiet(SimpleHTTPRequestHandler):
    def log_message(self, *_):
        pass


def fixture(folder):
    (folder / "index.html").write_text(PAGE)
    (folder / "type").mkdir()
    for name in ["style.css", "optical-bench.css", "optical-bench.js", "download.js",
                 "glyphs.js", "measurements.js", "surface-items.js", "type/DM-Sans.ttf"]:
        shutil.copyfile(WEB / "site" / name, folder / name)
    for name in ["surface-core.js", "surface-light.js", "surface-lens.js", "projection.js"]:
        shutil.copyfile(WEB / "react" / name, folder / name)
    shutil.copyfile(WEB / "static/lagoon.svg", folder / "lagoon.svg")


def check(page, url, picture):
    failures = []
    page.on("pageerror", lambda error: failures.append(str(error)))
    page.set_default_timeout(14000)
    page.goto(url)
    wait, js = page.wait_for_function, page.evaluate
    wait("() => !!document.querySelector('[data-liquid-surface=refracted]')")
    js("async () => { await document.fonts.ready; await new Promise(requestAnimationFrame) }")
    run = page.locator("#optical-run")
    results = page.locator("#optical-results")
    status = page.locator("#optical-status")
    assert js("calls.length === 0 && document.querySelector('#measure').hidden")
    assert run.is_enabled() and not results.is_visible()

    def start(partial_view=False):
        js("calls.length = writes.length = 0")
        if partial_view:
            # Locator.click() scrolls into position before the click handler.
            # Use the visible coordinates to isolate the benchmark's behavior.
            rect = run.bounding_box()
            page.mouse.click(rect["x"] + rect["width"]/2, rect["y"] + rect["height"]/2)
        else:
            run.click()
        wait("() => calls.length > 10")

    def restored():
        wait("() => !document.querySelector('#optical-stop')")
        assert js("""() => {
          const last = calls.at(-1)
          return last.lightAngle === settings.lightAngle && last.refraction === settings.refraction && !last.onDraw
        }""")
        assert run.text_content() == "Run benchmark"

    start()
    page.keyboard.press("Escape")
    restored()
    assert "cancel" in status.text_content().lower()
    assert not results.is_visible()
    start()
    page.get_by_role("button", name="Cancel benchmark").click()
    restored()
    start()
    js("window.dispatchEvent(new Event('blur'))")
    restored()
    assert "foreground" in status.text_content()
    start()
    js("panel.select(false)")
    restored()
    assert not run.is_visible()
    js("panel.select(true)")
    start()
    js("stage.querySelector('#glass').style.width='260px'")
    restored()
    assert "size" in status.text_content()
    start()
    page.emulate_media(reduced_motion="reduce")
    wait("() => document.querySelector('#optical-run').disabled")
    restored()
    assert not results.is_visible()
    page.emulate_media(reduced_motion="no-preference")
    wait("() => !document.querySelector('#optical-run').disabled")
    js("settings.opaque=true; panel.reset()")
    assert run.is_disabled()
    js("settings.opaque=false; panel.reset(); window.scrollTo(0,340)")
    top = js("window.scrollY")
    assert js("stage.getBoundingClientRect().top < 0 && stage.getBoundingClientRect().bottom > 0")
    start(partial_view=True)
    results.wait_for()
    restored()
    assert js("window.scrollY") == top, (top, js("[scrollY,stage.getBoundingClientRect().top,document.activeElement.id]"))
    assert js("writes.length") == 128
    assert js("calls.some(p => p.refraction > 1.6) && calls.some(p => p.lightAngle > 80)")
    assert page.locator("#optical-results rect").count() == 120
    scrub = page.get_by_role("slider", name="Inspect frame interval")
    scrub.press("Home")
    assert "Interval 1 of 120" in scrub.get_attribute("aria-valuetext")
    scrub.press("End")
    assert "Interval 120 of 120" in scrub.get_attribute("aria-valuetext")
    with page.expect_download() as saved:
        page.get_by_role("button", name="Save measurements").click()
    download = saved.value
    assert download.suggested_filename == "liquiddroid-tabs-optics.json"
    raw = download.path().read_text()
    assert "private-photo-url" not in raw and "lagoon.svg" not in raw
    data = json.loads(raw)
    values = sorted(data["intervals"])
    assert len(values) == 120 and all(value > 0 for value in values)
    assert data["draws"] == len(data["drawTimes"]) == 120
    assert data["drawTimes"] == sorted(data["drawTimes"])
    assert data["clock"] == "requestAnimationFrame timestamp"
    assert data["warmup"] == 8 and data["settings"]["refraction"] == 1.25
    assert math.isclose(sum(values), data["duration"])
    assert math.isclose(data["drawTimes"][-1], data["duration"])
    assert data["median"] == values[59] and data["p95"] == values[113]
    assert data["longFrames"] == sum(x > 33.34 for x in values)
    page.get_by_role("button", name="Table", exact=True).click()
    rows = page.locator(".frame-table tbody tr")
    assert rows.count() == 120 and rows.last.evaluate("el=>el.classList.contains('marked')")
    assert rows.last.locator("td").last.text_content() == f"{data['duration']:.2f}"
    assert rows.first.locator("td").first.text_content() == f"{data['intervals'][0]:.2f}"
    page.get_by_role("button", name="Charts", exact=True).click()
    assert scrub.input_value() == "120" and not rows.first.is_visible()
    if picture:
        page.locator("#optical-measure").screenshot(path=picture)
    page.set_viewport_size({"width": 320, "height": 700})
    js("document.documentElement.dataset.theme='light'")
    assert js("document.body.scrollWidth <= innerWidth && document.documentElement.scrollWidth <= innerWidth")
    if picture:
        page.locator("#optical-measure").screenshot(path=picture.with_name(picture.stem+"-narrow.png"))
    js("panel.destroy(); surface.destroy()")
    assert not js("document.querySelector('#optical-measure, #optical-stop')")
    assert not failures, failures
    print(f"Passed {len(values)} intervals, {data['draws']} writes, nearest-rank percentiles, "
          "keyboard chart, JSON privacy, cancellation, reduced motion, partial scroll and cleanup.")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--browser", choices=["chrome", "webkit"], default="chrome")
    parser.add_argument("--picture", type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as tmp, sync_playwright() as engine:
        fixture(Path(tmp))
        handler = partial(Quiet, directory=tmp)
        with ThreadingHTTPServer(("127.0.0.1", 0), handler) as server:
            threading.Thread(target=server.serve_forever, daemon=True).start()
            browser = engine.webkit.launch() if args.browser == "webkit" else engine.chromium.launch(channel="chrome")
            try:
                page = browser.new_page(viewport={"width": 920, "height": 840})
                check(page, f"http://127.0.0.1:{server.server_port}/", args.picture)
            finally:
                browser.close()
                server.shutdown()


if __name__ == "__main__":
    main()
