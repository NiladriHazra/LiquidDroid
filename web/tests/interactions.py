"""Send actual pointer and keyboard input, using Rune's semantics for geometry."""
from argparse import ArgumentParser
from base64 import b64encode
from render_checks import BROWSERS, launch, virtual_clock, watch_renderer
from playwright.sync_api import sync_playwright, expect
from re import compile, I
from calendar import month_name


def controls(page, url):
    errors = watch_renderer(page)
    page.set_default_timeout(12000)
    page.goto(url.split("#")[0], wait_until="domcontentloaded")
    page.locator('.home-actions a[href="#/components"]').click()
    page.locator('.web-card[data-id=dock]').click()
    stage = page.locator('#stage [data-rune-a11y][data-rune-canvas-id="scene"]')
    page.wait_for_selector("#scene.ready", timeout=65000)
    value = page.locator(".value")

    def select(key):
        page.evaluate("key=>location.hash='/'+key", key)
        page.wait_for_function("""key=>document.querySelector('.value').textContent &&
          document.querySelector('nav [aria-current]').hash==='#/'+key""", arg=key)

    def check(expected):
        page.wait_for_function("v=>document.querySelector('.value').textContent===v", arg=expected)
        print("OK", page.url.split("#/")[-1], expected, flush=True)

    def point(role, name, x=.5, y=.5):
        # Attribute geometry comes from the real accessibility tree. Dispatch to
        # the visible control, never to an invisible DOM test duplicate.
        node = stage.get_by_role(role, name=compile(name, I)).first
        node.wait_for(state="attached")
        rect = node.bounding_box()
        assert rect and rect['width'] > 2 and rect['height'] > 2, (role, name, rect)
        return rect["x"] + rect["width"] * x, rect["y"] + rect["height"] * y

    def tap(role, name, x=.5, y=.5):
        page.mouse.click(*point(role, name, x, y))

    def settled_plane():
        plane.wait_for(state="attached")
        return plane.evaluate("""async el => {
          let previous, identical = 0
          for (let i = 0; i < 120; ++i) {
            await new Promise(requestAnimationFrame)
            const {x, y, width, height} = el.getBoundingClientRect()
            const key = [x, y, width, height].join()
            identical = key === previous ? identical + 1 : 0
            if (identical >= 4 && height > 0) return {x, y, width, height}
            previous = key
          }
          throw Error('Spectrum did not settle')
        }""")

    try:
        tap("tab", "Listen")
        check("Listen")
        tap("tab", "Saved")
        check("Saved")
        # Changing the photo while the canvas is hidden must change the
        # sampled wallpaper too, even if the next preview shares that preset.
        page.evaluate("location.hash='/glass-follow'")
        expect(page.locator('[data-art="pearl"]')).to_have_attribute("aria-pressed", "true")
        select("slider")
        page.wait_for_function("""() => {
            const layer = document.querySelector('[data-liquiddroid-optics]')
            return !layer || layer.style.backgroundImage.includes('pearl.png')
        }""")
        print("OK inactive canvas follows the scene backdrop", flush=True)
        select("switch")
        tap("switch", "Spatial audio")
        check("Off")
        tap("switch", "Spatial audio")
        check("On")
        select("stepper")
        tap("button", "Increase")
        check("4 copies")
        select("slider")
        start = point("slider", "Brightness", .62)
        end = point("slider", "Brightness", .22)
        page.mouse.move(*start)
        page.mouse.down()
        page.mouse.move(*end, steps=9)
        page.mouse.up()
        page.wait_for_function("()=>parseInt(document.querySelector('.value').textContent)<40")
        print("OK slider", value.text_content(), flush=True)
        select("color")
        # Sample the actual painted pixels before moving the selection ring.
        # A correct reported hex value alone misses a reversed gradient.
        label = "Hue and lightness"
        # WebKit delivers the canvas resize after the first accessibility
        # update. Wait for a stable rectangle before cropping the screenshot.
        plane = stage.get_by_role("slider", name=label)
        region = settled_plane()
        png = page.screenshot(clip=region)
        probes = [(.5, 1 / 3, (0, 255, 0)), (.5, 2 / 3, (0, 0, 255)),
                  (.25, .5, (153, 255, 255)), (.75, .5, (0, 153, 153))]
        pixels = page.evaluate("""async ([data, probes]) => {
          const img = new Image()
          img.src = "data:image/png;base64," + data
          await img.decode()
          const c = document.createElement("canvas")
          c.width = img.width
          c.height = img.height
          const ctx = c.getContext("2d", {willReadFrequently:true})
          ctx.drawImage(img, 0, 0)
          return probes.map(([u,v]) =>
            [...ctx.getImageData(u*c.width,v*c.height,1,1).data].slice(0,3))
        }""", [b64encode(png).decode(), probes])
        for (u, v, expected), pixel in zip(probes, pixels):
            assert max(abs(a - b) for a, b in zip(pixel, expected)) < 18, (u, v, pixel, expected)
            previous = value.text_content()
            tap("slider", label, u, v)
            page.wait_for_function("v=>document.querySelector('.value').textContent!==v", arg=previous)
            actual = bytes.fromhex(value.text_content()[1:7])
            assert max(abs(a - b) for a, b in zip(actual, expected)) < 10, (u, v, actual, expected)
        before = value.text_content()
        tap("slider", "Hue and lightness", .68, .46)
        page.wait_for_function("v=>document.querySelector('.value').textContent!==v", arg=before)
        first = value.text_content()
        tap("slider", "Saturation", .45, .65)
        page.wait_for_function("v=>document.querySelector('.value').textContent!==v", arg=first)
        assert value.text_content() != first
        print("OK color", value.text_content(), flush=True)
        tap("slider", "Opacity", .5)
        page.wait_for_function("()=>/^#[a-f0-9]{8}$/i.test(document.querySelector('.value').textContent)")
        saved = value.text_content()
        alpha = saved[-2:]
        tap("button", "^Save current color$")
        tap("button", "^Preset #007AFF$")
        check("#007aff" + alpha)
        tap("button", "^Saved " + saved[:7])
        check(saved)
        tap("tab", "^Grid$")
        expect(stage.get_by_role("button", name=compile("^#[A-F0-9]{6}$"))).to_have_count(120)
        tap("button", "^#FE6250$")
        check("#fe6250" + alpha)
        tap("button", "^#FFFFFF$")
        check("#ffffff" + alpha)
        tap("tab", "^Sliders$")
        tap("slider", "^Red", .3)
        page.wait_for_function("()=>!document.querySelector('.value').textContent.startsWith('#ff')")
        assert value.text_content().endswith(alpha)
        tap("tab", "^Spectrum$")
        point("slider", "Hue")
        edited = value.text_content()
        tap("button", "^Close color picker$")
        plane.wait_for(state="detached")
        tap("button", "^Show colors$")
        plane.wait_for(state="attached")
        check(edited)
        # The spring should finish with the sheet in place and the same
        # saved swatches. Escape closes it from a focused control too.
        page.wait_for_function("""(bottom)=>{
          const el = document.querySelector('[aria-label="Hue and lightness"]')
          return el && Math.abs(el.getBoundingClientRect().bottom-bottom)<1
        }""", arg=region['y'] + region['height'])
        tap("button", "^Saved " + saved[:7])
        check(saved)
        page.keyboard.press("Escape")
        plane.wait_for(state="detached")
        select("color-well")
        check("#29a9ff")
        well = "^Change accent color"
        tap("button", well)
        settled_plane()
        tap("slider", label, .5, 1 / 3)
        page.wait_for_function("()=>document.querySelector('.value').textContent!=='#29a9ff'")
        chosen = value.text_content()
        assert int(chosen[3:5], 16) > 220 and int(chosen[1:3], 16) < 30, chosen
        page.keyboard.press("Escape")
        plane.wait_for(state="detached")
        check(chosen)
        tap("button", well)
        settled_plane()
        check(chosen)
        tap("button", well)
        plane.wait_for(state="detached")
        select("swipe")
        check("Alpine lake · Evening tide · Daybreak")
        # The row has the same keyboard order as its visual actions.
        # A reveal can be dismissed without changing the list.
        page.locator("#scene").focus()
        page.keyboard.press("Tab")
        page.keyboard.press("ArrowRight")
        expect(stage.get_by_role("button", name="Save", exact=True).last).to_be_attached()
        page.keyboard.press("Escape")
        page.keyboard.press("ArrowLeft")
        page.wait_for_function("""() => Array.from(document.querySelectorAll('#stage button, #stage [role=button]'))
          .some(b => (b.ariaLabel || b.textContent) === 'Remove' && b.getBoundingClientRect().width > 40)""")
        page.keyboard.press("Tab")
        page.keyboard.press("Enter")
        check("Evening tide · Daybreak")

        def restore():
            tap("button", "^Restore all$")
            check("Alpine lake · Evening tide · Daybreak")
            # No pointer movement to refresh a stale tree. All three rows
            # must be available as soon as the restoration completes.
            expect(stage.get_by_role("button", name="Restore all", exact=True)).to_have_count(0)
            expect(stage.get_by_role("button", name="Alpine lake", exact=True)).to_have_count(1)

        restore()
        # The kit's default swipe is touch-only. Exercise the full mouse
        # path, including the separate action button and full-swipe commit.
        start = point("button", "^Alpine lake$", .8)
        right = point("button", "^Alpine lake$", 1)
        page.mouse.move(*start)
        page.mouse.down()
        page.mouse.move(start[0] - 115, start[1], steps=12)
        page.mouse.up()
        page.wait_for_function("""() => Array.from(document.querySelectorAll('#stage button, #stage [role=button]'))
            .some(b => (b.ariaLabel || b.textContent) === 'Remove' && b.getBoundingClientRect().width > 40)""")
        page.mouse.click(right[0] - 38, right[1])
        check("Evening tide · Daybreak")
        restore()
        # A partial swipe and restore can finish before the prior removal
        # has settled. Get the restored row's own position for both ends.
        start = point("button", "^Alpine lake$", .8)
        end = point("button", "^Alpine lake$", .05)
        page.mouse.move(*start)
        page.mouse.down()
        page.mouse.move(*end, steps=14)
        page.mouse.up()
        check("Evening tide · Daybreak")
        restore()
        select("alert")
        tap("button", "^Delete photo$")
        page.wait_for_timeout(450)
        tap("button", "^Cancel$")
        check("In album")
        page.wait_for_timeout(450)
        tap("button", "^Delete photo$")
        page.wait_for_timeout(450)
        tap("button", "^Delete$")
        check("Deleted")
        stage.get_by_role("button",name="Delete",exact=True).wait_for(state="detached")
        tap("button", "^Undo delete$")
        check("In album")
        select("badge")
        tap("button", "Read notifications")
        check("On")
        tap("button", "Mark as unread")
        check("Off")
        select("icon-button")
        tap("button", "^Save$")
        check("On")
        tap("button", "^Unsave$")
        check("Off")
        select("app")
        tap("switch", "Dark mode")
        check("Off")
        select("theme")
        tap("switch", "Reduce transparency")
        check("On")
        select("button")
        tap("button", "Save changes")
        check("Complete")
        select("message")
        tap("button", "^React$")
        tap("button", "^Like$")
        check("Like")
        select("editor")
        tap("button", "^Clear$")
        tap("textbox", "Recording name")
        page.keyboard.type("Blue hour", delay=45)
        check("Blue hour")
        select("search")
        # Rune hands editing to a native text control outside the canvas
        # mirror. Both expose the same name and text baseline.
        field = page.get_by_role("textbox", name="Search recordings", exact=True).first
        start = field.bounding_box()["y"]
        tap("textbox", "Search recordings")
        page.keyboard.type("lake", delay=75)
        check("lake")
        expect(stage.get_by_role("button", name=compile("^Evening tide$"))).to_have_count(0)
        assert abs(field.bounding_box()["y"] - start) <= 1
        page.keyboard.type("s")
        check("lakes")
        expect(stage.get_by_role("button", name="Clear search", exact=True)).to_be_attached()
        assert abs(field.bounding_box()["y"] - start) <= 1
        tap("button", "^Clear search$")
        expect(stage.get_by_role("button", name=compile("^Evening tide$"))).to_be_attached()
        assert abs(field.bounding_box()["y"] - start) <= 1
        select("sheet")
        tap("button", "Recording details")
        check("On")
        page.locator("#reset").click()
        check("Off")
        select("refresh")
        tap("button", "^Refresh$")
        check("4")
        select("calendar")
        heading = stage.get_by_text(compile(r"^[A-Z][a-z]+ [0-9]{4}$")).first
        name, year = heading.text_content().strip().split()
        month = list(month_name).index(name)
        tap("button", "Next month")
        following = month_name[month % 12 + 1]
        expect(heading).to_have_text(f"{following} {int(year) + (month == 12)}")
        print("OK calendar navigation", flush=True)
        # Route switches replace the whole accessibility tree. Check the
        # mirror when the new value appears, independent of the host speed.
        page.evaluate("""async () => {
          const value=document.querySelector('.value')
          const mirror=document.querySelector('#stage [data-rune-a11y]')
          const label=()=>mirror.textContent+' '+Array.from(
            mirror.querySelectorAll('[aria-label]'),n=>n.getAttribute('aria-label')).join(' ')
          for(const [key,expected] of [['dock','Listen'],['stepper','Increase'],
            ['button','Save changes'],['switch','Spatial audio'],['calendar','Previous month']]){
            await new Promise((resolve,reject)=>{
              const end=error=>{clearTimeout(deadline);observer.disconnect()
                if(error)reject(Error(error));else resolve()}
              const deadline=setTimeout(()=>end('No route change '+key),8000)
              const observer=new MutationObserver(()=>{
                if(!value.textContent)return
                end(label().includes(expected)?null:'Stale controls on '+key)
              })
              observer.observe(value,{childList:true})
              location.hash='/'+key
            })
          }
        }""")
        print("OK accessibility tree at component change", flush=True)
        # Pause Pearl's renderer-side decode, then reject a newer choice. The
        # previously accepted image, selected swatch and React snippet must agree.
        page.evaluate("""() => {
          const original=HTMLImageElement.prototype.decode
          let calls=0
          HTMLImageElement.prototype.decode=async function () {
            if (this.src.endsWith('/ink.png')) {
              HTMLImageElement.prototype.decode=original
              throw Error('Unreadable wallpaper')
            }
            await original.call(this)
            if (this.src.endsWith('/pearl.png') && ++calls===2) {
              await new Promise(resolve=>{window.resumePearl=resolve})
            }
          }
        }""")
        page.locator("#tune").click()
        page.locator('[data-art="pearl"]').click()
        page.wait_for_function("() => typeof window.resumePearl === 'function'")
        page.locator('[data-art="ink"]').click()
        page.locator('#code-tab').click()
        page.evaluate("() => window.resumePearl()")
        expect(page.locator('[data-art="pearl"]')).to_have_attribute('aria-pressed','true')
        expect(page.locator('pre code')).to_contain_text('liquiddroid-web/pearl.png')
        print("OK wallpaper, picker and live source stay in sync", flush=True)
        wasm = page.evaluate("""()=>performance.getEntriesByType('resource')
          .filter(r=>r.name.endsWith('.wasm')).map(r=>r.encodedBodySize)""")
        assert len(wasm) == 1, wasm
        assert not errors, errors
        print("OK one Wasm request", wasm, flush=True)
    except Exception:
        print("Stopped on", page.url, "observed", value.text_content(), errors,
              stage.inner_text()[:190].replace("\n", " "), flush=True)
        raise


def restore_during_removal(page, url):
    """A returning row must own the same swipe even during the previous exit."""
    errors = watch_renderer(page)
    address = url.rstrip("/") + "/swipe-restore.html"
    page.route(address, lambda r: r.fulfill(content_type="text/html", body="""<!doctype html>
      <meta charset="utf-8"><style>body{margin:0}canvas{display:block;width:420px;height:520px}</style>
      <canvas aria-label="Tracks"></canvas>"""))
    virtual_clock(page, address)
    page.evaluate("""async () => {
      const { mount } = await import('./liquiddroid/index.js')
      const { glassDefaults } = await import('./controls.js')
      window.ctrl = await mount(document.querySelector('canvas'), {
        ...glassDefaults, component:'swipe', renderer:'cpu',
        backdrop:'./liquiddroid/pearl.png', appearance:'light', onChange:v=>window.order=v
      })
    }""")
    stage = page.locator("[data-rune-a11y]")

    def center(name):
        # Each row also exposes a 1 px assistive action named Remove.
        # The revealed tray alone has a painted hit target.
        boxes = stage.get_by_role("button", name=name, exact=True).evaluate_all("""nodes => nodes
            .map(node => node.getBoundingClientRect().toJSON())
            .filter(r => Math.min(r.width, r.height) >= 40)""")
        assert len(boxes) == 1, (name, boxes)
        box = boxes[0]
        return box["x"] + box["width"] / 2, box["y"] + box["height"] / 2

    def drag(x, y, travel):
        page.mouse.move(x, y)
        page.mouse.down()
        page.clock.run_for(16)
        for step in range(1, 15):
            page.mouse.move(x - travel * step / 14, y)
            page.clock.run_for(8)
        page.mouse.up()
        page.clock.run_for(24)

    page.clock.run_for(800)
    for remove_ms, restore_ms in [(90, 16), (150, 32), (180, 90), (340, 20)]:
        page.evaluate("ctrl.show('swipe')")
        page.mouse.move(2, 2)
        page.clock.run_for(790)
        cx, y = center("Alpine lake")
        x = cx + 102
        drag(x, y, 110)
        page.clock.run_for(140)
        page.mouse.click(*center("Remove"))
        page.clock.run_for(remove_ms)
        assert page.evaluate("order") == "1,2"
        if remove_ms >= 300:
            # The other rows have moved. Their published targets must
            # follow them without waiting for another pointer or key.
            assert abs(center("Evening tide")[1] - y) < 5
        page.mouse.click(*center("Restore all"))
        page.clock.run_for(restore_ms)
        assert page.evaluate("order") == "0,1,2"
        assert abs(center("Alpine lake")[1] - y) < 5
        drag(x, y, 266)
        page.clock.run_for(100)
        assert page.evaluate("order") == "1,2", (remove_ms, restore_ms, page.evaluate("order"))
    page.clock.run_for(1200)
    draws = page.evaluate("ctrl.metrics().draws")
    page.clock.run_for(800)
    assert page.evaluate("ctrl.metrics().draws") == draws
    page.evaluate("ctrl.close()")
    assert not errors, errors
    print("OK repeated swipes throughout removal and restore, then idle", flush=True)


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--browser", choices=BROWSERS, default="chromium")
    parser.add_argument("--url", default="http://127.0.0.1:4521/")
    args = parser.parse_args()
    with sync_playwright() as pw:
        browser = launch(pw, args.browser)
        try:
            page = browser.new_page(viewport={"width": 1330, "height": 955})
            controls(page, args.url)
            page.close()
            restore_during_removal(browser.new_page(viewport={"width": 420, "height": 520},
                                                    device_scale_factor=1.6), args.url)
        finally:
            browser.close()
