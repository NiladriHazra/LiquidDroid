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

    def check_tabs(selected_index, focus_index):
        # Query the whole page. A duplicate Rune focus proxy outside the
        # semantic mirror used to show an extra tab to assistive technologies.
        expect(page.get_by_role("tablist")).to_have_count(1)
        expect(page.get_by_role("tab")).to_have_count(4)
        expect(page.get_by_role("tab", selected=True)).to_have_count(1)
        expect(tabs.nth(selected_index)).to_have_attribute("aria-selected", "true")
        page.wait_for_function("""index => {
          const target=document.getElementById(surface.getAttribute('aria-activedescendant'))
          const mirror=target?.closest('[data-rune-a11y]')
          return mirror && (surface.getAttribute('aria-owns')||'').split(' ').includes(mirror.id)
            && mirror.querySelectorAll('[role=tab]')[index]===target
        }""", arg=focus_index, timeout=4500)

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
        check_tabs(index, index)
    page.evaluate("ctrl.configure({reducedMotion:true,opaque:true})")
    page.mouse.click(first, y)
    selected(0)
    settle()
    check_tabs(0, 0)
    # The accessible focus can move a frame before the new focus ring paints.
    previous = page.evaluate("ctrl.metrics().draws")
    page.keyboard.press("Tab")
    check_tabs(0, 1)
    page.wait_for_function("n => ctrl.metrics().draws > n", arg=previous)
    assert page.evaluate("surface.style.filter===''")
    before = page.evaluate("ctrl.metrics().draws")
    page.wait_for_timeout(800)
    assert page.evaluate("ctrl.metrics().draws") == before
    # Reusing a focused canvas must release its previous tablist.
    page.evaluate("ctrl.show('switch')")
    expect(page.locator('[data-rune-a11y] [role=switch]')).to_have_count(1)
    expect(page.get_by_role('tablist')).to_have_count(0)
    expect(page.get_by_role('tab')).to_have_count(0)
    page.wait_for_function("""() => {
      const target = surface.getAttribute('aria-activedescendant')
      return !target || document.getElementById(target)?.getAttribute('role')==='switch'
    }""", timeout=4500)
    page.evaluate("ctrl.close()")
    assert page.locator('[id^=ld-project-]').count() == 0
    assert not page.evaluate("surface.hasAttribute('aria-activedescendant') || surface.hasAttribute('aria-owns')")
    expect(page.get_by_role('tab')).to_have_count(0)
    if fallback:
        # Start in a fresh document so a previously registered font cannot
        # mask a missing family on the launcher -> gallery path.
        page.reload()
        fonts = []
        page.on("response", lambda r: fonts.append(r.status) if r.url.endswith("/Roboto.ttf") else None)
        page.evaluate("""async () => {
          const {mount} = await import('./liquiddroid/index.js')
          window.surface=document.querySelector('canvas')
          window.changes=[]
          window.ctrl=await mount(surface,{component:'launcher',renderer:'cpu',reducedMotion:true,
            onChange:v=>changes.push(v)})
        }""")
        page.wait_for_function("() => changes.length && ctrl.metrics().draws")
        assert fonts == [], fonts
        with page.expect_response("**/Roboto.ttf"):
            page.evaluate("ctrl.show('dock',{galleryStyle:'mobile'})")
        expect(tabs).to_have_count(4)
        page.mouse.click(*point(1))
        selected(1)
        page.keyboard.press("ArrowRight")
        selected(2)
        settle()
        check_tabs(2, 2)
        assert fonts == [200], fonts
        page.evaluate("ctrl.close()")
        expect(page.get_by_role('tab')).to_have_count(0)
        assert not page.evaluate("surface.hasAttribute('aria-activedescendant') || surface.hasAttribute('aria-owns')")
    assert not errors, errors
    print(args.browser, "CPU" if fallback else "WebGPU", args.width, args.dpr,
          "press / drag / overtravel changed pixels", deltas, "cancel, keyboard and idle OK")


def siblings(page, args):
    """Keep each mounted dock's focus, redraws and lifecycle independent."""
    errors = watch_renderer(page)
    url = args.url.rstrip("/") + "/sibling-docks.html"
    page.route(url, lambda r: r.fulfill(content_type="text/html", body="""<!doctype html>
      <meta charset="utf-8"><style>body{margin:0}canvas{display:block;width:100%;height:250px}</style>
      <section><canvas id="north:dock" aria-label="North"></canvas></section>
      <section><canvas aria-label="South"></canvas></section>"""))
    page.goto(url)
    page.evaluate("""async renderer => {
      const {mount} = await import('./liquiddroid/index.js')
      window.nodes=Array.from(document.querySelectorAll('section>canvas'))
      window.docks=[]
      window.values=[[],[]]
      window.openDock=async i=>{
        docks[i]=await mount(nodes[i], {renderer,component:'dock',galleryStyle:'mobile',
          reducedMotion:true,appearance:i?'dark':'light',onChange:v=>values[i].push(v)})
      }
      await Promise.all([openDock(0),openDock(1)])
    }""", args.renderer)
    mirrors = page.locator('[data-rune-a11y]')

    def check(count, items=4):
        expect(mirrors).to_have_count(count)
        expect(page.get_by_role("tablist")).to_have_count(count)
        expect(page.get_by_role("tab")).to_have_count(items * count)
        expect(page.get_by_role("tab", selected=True)).to_have_count(count)
        # Read IDs on the rendered elements, not the transient focus proxy.
        groups = page.evaluate("""() => nodes.map(canvas => {
          const owner = Array.from(document.querySelectorAll('[data-rune-a11y]'))
            .find(m => m.dataset.runeCanvasId === canvas.id)
          return Array.from(owner?.querySelectorAll('[role=tablist],[role=tab]') || [], n=>n.id)
        })""")
        ids = groups[0] + groups[1]
        assert len(ids) == len(set(ids)) == (items + 1) * count and all(ids), groups
        return groups

    def focused(i, selected, target):
        page.wait_for_function("""([i,selected,target])=>{
          const c=nodes[i], item=document.getElementById(c.getAttribute('aria-activedescendant'))
          const mirror=item?.closest('[data-rune-a11y]')
          if(!mirror || mirror.dataset.runeCanvasId!==c.id || !mirror.id ||
             !(c.getAttribute('aria-owns')||'').split(' ').includes(mirror.id))return false
          const tabs=mirror.querySelectorAll('[role=tab]')
          return tabs[target]===item && tabs[selected]?.getAttribute('aria-selected')==='true'
            && values[i].at(-1)===selected
        }""", arg=[i, selected, target], timeout=8000)

    def click(i, index):
        owner = page.locator("section").nth(i)
        box = owner.locator("[data-rune-a11y] [role=tab]").nth(index).bounding_box()
        assert box and min(box["width"], box["height"]) >= 44
        page.mouse.click(box["x"] + box["width"]/2, box["y"] + box["height"]/2)
        focused(i, index, index)

    initial = check(2)
    click(1, 1)
    page.keyboard.press("ArrowRight")
    focused(1, 2, 2)
    page.keyboard.press("Tab")
    focused(1, 2, 3)
    # A geometry-only patch used to strip the active tab's generated id.
    page.evaluate("nodes[1].style.width='92%'")
    page.wait_for_function("""() => nodes[1].width > 0 &&
        nodes[1].width < nodes[0].width * .98""")
    page.evaluate("nodes[1].dispatchEvent(new Event('liquiddroid-scene'))")
    assert check(2) == initial
    focused(1, 2, 3)

    # Dispose the first mount while its sibling holds keyboard focus.
    page.evaluate("docks[0].close()")
    assert check(1)[1] == initial[1]
    page.keyboard.press("Home")
    focused(1, 0, 0)
    assert page.evaluate("values[0].every(n=>n===0)")
    page.evaluate("openDock(0)")
    assert check(2)[1] == initial[1]
    click(0, 2)
    page.evaluate("docks[1].close()")
    check(1)
    page.keyboard.press("ArrowRight")
    focused(0, 3, 3)
    page.evaluate("openDock(1)")
    check(2)
    page.evaluate("docks.forEach(d=>d.configure({galleryStyle:'compact'}))")
    expect(page.get_by_role("tab", name="Explore", exact=True)).to_have_count(2)
    assert page.evaluate("docks.every(d=>d.metrics().draws>0)")
    check(2)
    page.evaluate("docks.forEach(d=>d.show('segments'))")
    check(2, 3)
    page.evaluate("docks.forEach(d=>d.close())")
    check(0)
    assert page.evaluate("""nodes[0].id==='north:dock' && !nodes[1].id &&
        nodes.every(c=>!c.hasAttribute('aria-owns')&&!c.hasAttribute('aria-activedescendant'))""")
    assert not errors, errors
    print(args.browser, "independent dock IDs, resize, keyboard, teardown and remount OK")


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
            page = browser.new_page(viewport={"width": options.width, "height": 360},
                                    device_scale_factor=options.dpr)
            exercise(page, options)
            page.close()
            siblings(browser.new_page(viewport={"width": options.width, "height": 500},
                                      device_scale_factor=options.dpr), options)
        finally:
            browser.close()
