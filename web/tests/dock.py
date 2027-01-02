"""Test the public Rune dock on CPU or WebGPU, including pixels during a grab."""

import argparse
from io import BytesIO

from PIL import Image, ImageChops
from playwright.sync_api import expect, sync_playwright

from render_checks import BROWSERS, launch, virtual_clock, watch_renderer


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


def compact(page, args):
    """Check the pair's optical bridge separately from the two hit areas."""
    errors = watch_renderer(page)
    page.set_default_timeout(25000)
    page.route("**/pair.html", lambda route: route.fulfill(content_type="text/html", body="""<!doctype html>
      <style>body{margin:0}canvas{display:block;width:100vw;height:100vh}</style>
      <canvas aria-label="Navigation"></canvas>"""))
    page.goto(args.url.rstrip("/") + "/pair.html")
    page.evaluate("""async renderer=>{
      const {mount}=await import('./liquiddroid/index.js')
      const {glassDefaults}=await import('./controls.js')
      window.dock=await mount(document.querySelector('canvas'),{
        ...glassDefaults,renderer,component:'dock',galleryStyle:'compact',appearance:'light',
        backdrop:'./liquiddroid/pearl.png',merge:0})
    }""", args.renderer)
    assert page.evaluate("dock.metrics().fallback") == (args.renderer == "cpu")
    tabs = page.get_by_role("tab")
    expect(tabs).to_have_count(4)
    opener = page.get_by_role("button", name="Search recordings", exact=True)
    close = page.get_by_role("button", name="Close search", exact=True)
    field = page.locator('textarea[aria-label="Search recordings"],input[aria-label="Search recordings"]')

    def pose():
        page.evaluate("window.last = window.still = 0")
        page.wait_for_function("""()=>{
          const {draws}=dock.metrics()
          still=draws&&draws===last?still+1:0
          last=draws
          return still>=8
        }""")
        cells = [tabs.nth(i).bounding_box() for i in range(4)]
        for box in cells:
            assert min(box["width"], box["height"]) >= 44, box
        button = opener.bounding_box()
        assert button and min(button["width"], button["height"]) >= 44
        edge = cells[-1]["x"] + cells[-1]["width"] + 6
        assert abs(button["x"] - edge - 12) < 1, (button, edge)
        center = (round(edge+6), round(button["y"]+button["height"]/2))
        image = Image.open(BytesIO(page.screenshot(scale="css"))).convert("RGB")
        x, y = center
        return (cells, button), image.crop((x-4, y-8, x+4, y+8))

    def configure(merge):
        page.evaluate("merge=>dock.configure({merge})", merge)
        return pose()

    def tap(rect):
        page.touchscreen.tap(rect["x"]+rect["width"]/2, rect["y"]+rect["height"]/2)

    for width, height in [(320, 310), (390, 360)]:
        page.set_viewport_size({"width": width, "height": height})
        # The radius of the shared field can change without moving any target.
        slots, apart = configure(0)
        narrow, natural = configure(3)
        joined, bridge = configure(16)
        assert slots == narrow == joined
        def delta(a, b):
            return max(high for _, high in ImageChops.difference(a, b).getextrema())

        assert delta(apart, natural) <= 4 and delta(apart, bridge) > 10, (delta(apart, natural), delta(apart, bridge))
        configure(3)
        # Pull the last tab toward Search. A real stretch reaches into
        # the gap. Its cached image must clear completely on the way back.
        first, *_, last = slots[0]
        x, y = first["x"] + first["width"]/2, first["y"] + first["height"]/2
        travel = last["x"] + last["width"]/2 - x
        page.mouse.move(x, y)
        page.mouse.down()
        page.mouse.move(x + travel * 1.21, y, steps=5)
        stretched, held = pose()
        assert stretched == slots and delta(held, natural) > 10, (stretched, delta(held, natural))
        page.mouse.move(x, y, steps=5)
        page.mouse.up()
        settled, cleared = pose()
        assert settled == slots and delta(cleared, natural) <= 4, (settled, delta(cleared, natural))
        tap(slots[1])
        expect(close).to_have_count(1)
        expect(field).to_be_focused()
        assert close.bounding_box() == slots[1]
        last_name = "Evening tide" if width == 320 else "Daybreak"
        row = page.get_by_role("button", name=last_name).first
        expect(row).to_have_count(1)
        bounds = row.bounding_box()
        assert bounds["y"] + bounds["height"] < slots[1]["y"], bounds
        page.keyboard.type("pine", delay=50)
        expect(page.get_by_role("button", name="Pine forest")).to_have_count(1)
        expect(row).to_have_count(0)
        page.keyboard.press("Escape")
        # Rune's focus proxy may arrive after the first frame of the dock.
        # Check the actual active descendant before counting the buttons.
        page.wait_for_function("""() => {
          const canvas=document.querySelector('canvas')
          const target=document.getElementById(canvas.getAttribute('aria-activedescendant'))
          const mirror=target?.closest('[data-rune-a11y]')
          return document.activeElement===canvas && mirror &&
            (canvas.getAttribute('aria-owns')||'').split(' ').includes(mirror.id) &&
            (target.getAttribute('aria-label')||target.textContent)==='Search recordings'
        }""", timeout=8000)
        expect(opener).to_have_count(1)
        expect(close).to_have_count(0)
        page.keyboard.press("Enter")
        expect(close).to_have_count(1)
        expect(field).to_be_focused()
        # The compact dock keeps its query on dismissal. Check it before
        # clearing so the next viewport starts with the full list again.
        expect(page.get_by_role("button", name="Pine forest")).to_have_count(1)
        page.keyboard.press("ControlOrMeta+a")
        page.keyboard.press("Backspace")
        expect(row).to_have_count(1)
        tap(close.bounding_box())
        expect(opener).to_have_count(1)
        expect(page.get_by_role("textbox", name="Search recordings")).to_have_count(0)
    page.evaluate("dock.close()")
    assert not errors, errors
    print(args.browser, args.renderer, "fixed search gap, merging, stretch, return, touch, filtering and keyboard OK")


def gesture(page, args):
    """Measure the projected lens as it travels over the real, focusable tabs."""
    errors = watch_renderer(page)
    page.route("**/trajectory.html", lambda r: r.fulfill(content_type="text/html", body="""<!doctype html>
      <style>body{margin:0}canvas{width:100%;height:360px;display:block}</style>
      <canvas aria-label="Navigation"></canvas>"""))
    virtual_clock(page, args.url.rstrip("/") + "/trajectory.html")
    page.evaluate("""async renderer => {
        const {mount}=await import('./liquiddroid/index.js')
        const {glassDefaults}=await import('./controls.js')
        const canvas=window.rail=document.querySelector('canvas')
        canvas.addEventListener('pointerdown',e=>window.pointer=e.pointerId,true)
        window.values=[]
        window.dock=await mount(canvas,{...glassDefaults,component:'dock',renderer,
            appearance:'dark',galleryStyle:'mobile',backdrop:'./liquiddroid/ink.png',
            onChange:value=>values.push(value)})
        window.pose=()=>{
          const projection=document.querySelector('filter feImage')
          if(!rail.style.filter||!projection)return null
          const [x,w,h]=['x','width','height'].map(k=>Number(projection.getAttribute(k)))
          return [x+w/2,w,h]
        }
        window.pixel=()=>{
          const field=document.querySelector('[data-liquiddroid-optics]').shadowRoot.querySelector('canvas')
          const point=field.getContext('2d').getImageData(Math.round(field.width*.66),field.height/2,1,1).data
          return Array.from(point)
        }
    }""", args.renderer)
    tabs = page.get_by_role("tab")
    for _ in range(24):
        page.clock.run_for(150)
        if tabs.count() == 4 and page.evaluate("dock.metrics().draws"):
            break
        page.wait_for_timeout(100)
    page.clock.run_for(1200)
    assert tabs.count() == 4
    cpu = page.evaluate("dock.metrics().fallback")
    assert cpu == (args.renderer == "cpu")
    tab = tabs.first.bounding_box()
    assert tab and tab["width"] >= 44
    step = tab["width"]
    start, y = tab["x"]+step/2, tab["y"]+tab["height"]/2
    stop = start+3*step
    edge = page.viewport_size["width"] - 1
    if cpu:
        original = page.evaluate("pixel()")
        assert original[3] == 255, original
        # A rejected update must leave the current scene and settings usable.
        rejected = page.evaluate('''()=>{
          const invalid=[()=>dock.show('switch',{tintOpacity:NaN}),
                         ()=>dock.configure({galleryStyle:'compact',refraction:Infinity}),
                         ()=>dock.configure({value:[],tintOpacity:0})]
          return invalid.every(f=>{try{f()}catch(e){return e instanceof TypeError}return false})
        }''')
        assert rejected
        page.clock.run_for(140)
        assert tabs.count() == 4 and tabs.first.bounding_box() == tab and page.evaluate("pixel()") == original
        page.evaluate("dock.configure({tintOpacity:0})")
        page.clock.run_for(160)
        clear = page.evaluate("pixel()")
        assert max(abs(a-b) for a, b in zip(clear, original)) > 6, (clear, original)
        page.evaluate("dock.configure({tintOpacity:.7})")
        page.clock.run_for(160)
        assert page.evaluate("pixel()") == original

    def icon_ink():
        # Only the white Home icon on the dark photograph. A moving
        # perimeter with no live magnification also changes many pixels,
        # but it cannot increase the amount of light in this crop.
        image = Image.open(BytesIO(page.screenshot())).convert("L")
        scale = image.width / page.viewport_size["width"]
        rect = tuple(round(p*scale) for p in (start-25, y-28, start+20, y+5))
        histogram = image.crop(rect).histogram()
        return round(sum(n*min(1, max(0, (i-165)/75))
                         for i, n in enumerate(histogram)) / scale**2)

    ink = {}
    page.mouse.move(start, y)
    poses, elapsed = {}, 0
    for k in range(99 if cpu else 9):
        if k == 3:
            page.mouse.down()
        slow = start+1.45*step
        if 9 <= k <= 26:
            page.mouse.move(start+(slow-start)*(k-9)/17, y-8*(k-9)/17)
        if 31 <= k <= 34:
            page.mouse.move(slow+(edge-slow)*(k-31)/3, y-8+15*(k-31)/3)
        if k in (41, 76):
            page.mouse.up()
        if k in (44, 70):
            page.mouse.move(stop, y)
            page.mouse.down()
        if 45 <= k <= 52:
            page.mouse.move(stop+(start+.74*step-stop)*(k-44)/8, y+2)
        if k == 55:
            page.evaluate("""rail.dispatchEvent(new PointerEvent('pointercancel',
                {pointerId:pointer,bubbles:true,isPrimary:true}))""")
            page.mouse.up()
        if 72 <= k <= 75:
            page.mouse.move(stop+(start+step-stop)*(k-72)/3, y)
        target = round((k+1)*1000/30)
        page.clock.run_for(target-elapsed)
        elapsed = target
        if k in (0, 3, 5, 8):
            ink[k] = icon_ink()
        poses[k] = page.evaluate("pose()")
        if poses[k]:
            center, w, h = poses[k]
            assert start-17 <= center <= stop+17 and w <= step*1.5 and h <= 90, (k, poses[k])
    # The first pressed frame used to double-paint the selection. The
    # isolated layer that followed it then sampled an empty backdrop.
    assert 175 < ink[0] < 310 and min(ink[3], ink[5]) >= ink[0]*.92, ink
    assert ink[8] > ink[0]*1.16, ink
    print(args.browser, args.renderer, "Home coverage in CSS square pixels", ink)
    if not cpu:
        page.mouse.up()
        page.evaluate("dock.close()")
        assert not errors, errors
        return
    # The target stays put until release. The rim first resists a flick,
    # then expands horizontally. A re-grab never falls through to rest.
    assert page.evaluate("values") == [0, 3, 1]
    assert all(poses[k] for k in range(3, 61))
    assert poses[3][2] > 52 and 70 < poses[8][2] < 76, poses[8]
    assert 1.22 < poses[8][1]/step < 1.32
    assert abs(poses[26][0]-slow) < 19
    assert max(poses[k][2] for k in (32, 33)) > poses[8][2]+1
    assert stop < poses[39][0] <= stop+17
    assert poses[39][1] > poses[33][1] > poses[44][1]
    assert poses[47][0] < poses[44][0]
    assert abs(poses[55][0]-poses[54][0]) < .35*step, poses[55]
    assert poses[58][0] > poses[55][0]
    assert not poses[98]
    draws = page.evaluate("dock.metrics().draws")
    page.clock.run_for(900)
    assert draws == page.evaluate("dock.metrics().draws")
    page.evaluate("dock.close()")
    assert not errors, errors
    print(args.browser, "99 dock poses, automatic tint, cancel, re-grab and idle OK")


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
            pair = browser.new_page(viewport={"width": 320, "height": 310},
                                    device_scale_factor=2, has_touch=True)
            compact(pair, options)
            pair.close()
            trace = browser.new_page(viewport={"width": 420, "height": 360}, device_scale_factor=2)
            gesture(trace, options)
            trace.close()
            siblings(browser.new_page(viewport={"width": options.width, "height": 500},
                                      device_scale_factor=options.dpr), options)
        finally:
            browser.close()
