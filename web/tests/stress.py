"""Measure the public canvas mount against a running gallery, one renderer at a time."""

import argparse
import json
from playwright.sync_api import sync_playwright
from render_checks import BROWSERS, launch, watch_renderer

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--url", required=True)
parser.add_argument("--renderer", choices=["auto", "cpu", "webgpu"], default="auto")
parser.add_argument("--browser", choices=BROWSERS, default="chrome")
parser.add_argument("--frames", type=int, default=24)
parser.add_argument("--component", action="append", help="Limit to this catalog ID. Repeat for a matched subset.")
args = parser.parse_args()

with sync_playwright() as pw:
    browser = launch(pw, args.browser)
    page = browser.new_page(viewport={"width": 820, "height": 690}, device_scale_factor=1.5)
    errors = watch_renderer(page)
    page.route("**/lab.html", lambda route: route.fulfill(
        content_type="text/html",
        body='<div style="width:390px"><canvas style="display:block;width:100%;height:500px"></canvas></div>',
    ))
    page.goto(args.url.rstrip("/") + "/lab.html")
    ids = page.evaluate("""async renderer => {
        const {mount,controlReplay} = await import('./liquiddroid/index.js')
        const {catalog} = await import('./catalog.js')
        window.control = await mount(document.querySelector('canvas'), {
            renderer, component:'dock', followPointer:true,
            onChange:(value,id) => { window.readyScene = id }
        })
        window.replay = controlReplay
        return catalog.map(item => item.id)
    }""", args.renderer)
    if args.component:
        unknown = sorted(set(args.component) - set(ids))
        if unknown:
            parser.error(f"Unknown components {unknown}")
        ids = list(dict.fromkeys(args.component))
    # Exercise the animated spectrum first, before switching to other controls.
    for key in sorted(ids, key=lambda item: item != "color"):
        page.evaluate("id => {window.readyScene = null; control.show(id)}", key)
        page.wait_for_function("id => window.readyScene === id", arg=key)
        result = page.evaluate("""([id, frames]) => control.measure({
            frames, workload: replay(id) ? 'control' : 'backdrop'
        })""", [key, max(120, args.frames) if key == "color" else args.frames])
        if errors:
            raise RuntimeError(key, errors)
        if args.renderer == "webgpu" and result["fallback"]:
            raise RuntimeError(f"No WebGPU rendering during {key}")
        browser_pan = result["browserBackdrop"] and result["workload"] == "backdrop"
        if browser_pan and not result["backdropUpdates"]:
            raise RuntimeError(f"No backdrop updates during {key}")
        if not browser_pan and not result["draws"]:
            raise RuntimeError(f"No Rune draws during {key}")
        print(json.dumps({"component": key, **result}), flush=True)
    page.evaluate("control.close()")
    browser.close()
    if errors:
        raise RuntimeError(errors)
