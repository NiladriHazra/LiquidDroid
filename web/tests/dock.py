"""Test the public Rune dock on CPU or WebGPU, including pixels during a grab."""

import argparse
from io import BytesIO

from PIL import Image, ImageChops
from playwright.sync_api import expect, sync_playwright

from render_checks import BROWSERS, launch, watch_renderer


def exercise(page, args):
    errors = watch_renderer(page)
    page.set_default_timeout(30000)
    page.route("**/dock.html", lambda r: r.fulfill(content_type="text/html", body="""<!doctype html>
      <meta name="viewport" content="width=device-width"><style>
      body { margin:0 } canvas { display:block; width:100%; height:310px }
      </style><canvas aria-label="Dock"></canvas>"""))
    page.goto(args.url.rstrip("/") + "/dock.html")
    page.evaluate("""async renderer => {
      const { mount } = await import('./liquiddroid/index.js')
      const { glassDefaults } = await import('./controls.js')
      const canvas = window.surface = document.querySelector('canvas')
      canvas.addEventListener('pointerdown',event=>window.pointer=event.pointerId,true)
      window.changes = []
      window.ctrl = await mount(canvas,{...glassDefaults,renderer,component:'dock',
        galleryStyle:'mobile',appearance:'light',backdrop:'./liquiddroid/pearl.png',
        onChange:value=>changes.push(value)})
    }""", args.renderer)
    tabs = page.locator("[data-rune-a11y] [role=tab]")
    expect(tabs).to_have_count(4)
    fallback = page.evaluate("ctrl.metrics().fallback")
    assert fallback == (args.renderer == "cpu"), (args.renderer, fallback)

    def selected(i):
        expect(tabs.nth(i)).to_have_attribute("aria-selected", "true")
        page.wait_for_function("i=>changes.at(-1)===i", arg=i)

    def point(i):
        rect = tabs.nth(i).bounding_box()
        assert rect and min(rect["height"], rect["width"]) >= 44, rect
        return rect["x"] + rect["width"] / 2, rect["y"] + rect["height"] / 2

    def settle():
        # Count quiet paints, so a slow WebGPU implementation cannot pass
        # simply because no animation frame arrived before a timer fired.
        page.evaluate("window.lastDraw = window.quiet = 0")
        page.wait_for_function("""() => {
          const {draws} = ctrl.metrics()
          quiet = draws && draws===lastDraw ? quiet+1 : 0
          lastDraw = draws
          return quiet >= 8
        }""")

    def snap():
        image = Image.open(BytesIO(page.screenshot(scale="css"))).convert("RGB")
        y = round(point(0)[1])
        crop = image.crop((0, y - 55, image.width, y + 55))
        lo, hi = crop.convert("L").getextrema()
        assert hi - lo > 105, (lo, hi)
        return crop

    def changes(a, b):
        diff = ImageChops.difference(a, b).convert("L")
        return sum(diff.histogram()[16:])

    selected(0)
    settle()
    start = snap()
    first, y = point(0)
    last = point(3)[0]
    page.mouse.move(first, y)
    page.mouse.down()
    page.wait_for_timeout(250)
    held = snap()
    page.mouse.move((first + last) / 2, y - 5, steps=7)
    page.wait_for_timeout(90)
    middle = snap()
    page.mouse.move(args.width - 1, y + 5, steps=6)
    page.wait_for_timeout(115)
    far = snap()
    selected(0)
    page.mouse.up()
    selected(3)
    page.mouse.move(last, y)
    page.mouse.down()
    page.mouse.move(first + 24, y, steps=5)
    page.evaluate("""surface.dispatchEvent(new PointerEvent('pointercancel',
        {bubbles:true,isPrimary:true,pointerId:pointer}))""")
    page.mouse.up()
    settle()
    selected(3)
    assert page.evaluate("changes.every(n=>n===0||n===3)"), page.evaluate("changes")
    deltas = [changes(start, held), changes(held, middle), changes(middle, far)]
    assert min(deltas) > 350, deltas
    assert page.evaluate("surface.style.filter===''")
    for key, index in [("ArrowLeft", 2), ("Home", 0), ("ArrowLeft", 3), ("ArrowRight", 0), ("End", 3)]:
        page.keyboard.press(key)
        selected(index)
    page.evaluate("ctrl.configure({reducedMotion:true,opaque:true})")
    page.mouse.click(first, y)
    selected(0)
    settle()
    assert page.evaluate("surface.style.filter===''")
    before = page.evaluate("ctrl.metrics().draws")
    page.wait_for_timeout(800)
    assert page.evaluate("ctrl.metrics().draws") == before
    page.evaluate("ctrl.close()")
    assert page.locator('[id^=ld-project-]').count() == 0
    assert not errors, errors
    print(args.browser, "CPU" if fallback else "WebGPU", args.width, args.dpr,
          "press / drag / overtravel changed pixels", deltas, "cancel, keyboard and idle OK")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--url", required=True)
    parser.add_argument("--browser", choices=BROWSERS, default="chrome")
    parser.add_argument("--renderer", choices=["auto", "cpu", "webgpu"], default="cpu",
                        help="auto requires hardware WebGPU, webgpu also accepts software adapters")
    parser.add_argument("--width", type=int, default=420)
    parser.add_argument("--dpr", type=float, default=1.6)
    options = parser.parse_args()
    with sync_playwright() as driver:
        browser = launch(driver, options.browser)
        try:
            exercise(browser.new_page(viewport={"width": options.width, "height": 360},
                                      device_scale_factor=options.dpr), options)
        finally:
            browser.close()
