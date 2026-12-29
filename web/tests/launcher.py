"""Exercise the actual Liquid Home preview, including gesture handoff from a child."""
from argparse import ArgumentParser
from pathlib import Path
from time import monotonic
import re
from playwright.sync_api import sync_playwright


def until(page, predicate, arg=None):
    # Playwright's wait_for_function uses eval in some browsers. The same tests
    # must also work under the deployed site's script-src policy.
    end = monotonic() + 12
    while not page.evaluate(predicate, arg):
        if monotonic() >= end:
            raise AssertionError("Timed out waiting for " + predicate[:120])
        page.wait_for_timeout(40)


def check_skins(page, options):
    page.set_viewport_size({"width": 1200, "height": 864})
    page.emulate_media(reduced_motion="reduce", contrast="no-preference")
    full = page.get_by_role("radio", name="Full launcher")
    partial = page.get_by_role("radio", name="Selected apps only")
    picker = page.locator("#picker")
    names = sorted(page.locator(".choices input").evaluate_all("all => all.map(e => e.value)"))
    assert len(set(names)) == len(names) == 20
    assert page.locator('.choices label svg[aria-hidden="true"]').count() == 20

    def verify_icons(expected):
        # Verify actual refracted canvas coverage, not a matching CSS class.
        until(page, """expected => {
          const icons=[...document.querySelectorAll('.app .plate')]
          if (!icons.length) return !expected.length && !document.querySelector('#home [data-liquid-surface]')
          if (icons.length !== 20) return false
          return icons.every(icon => {
            const layer=icon.querySelector('[data-liquid-surface=refracted] canvas')
            const want=expected.includes(icon.closest('.app').dataset.open)
            if (!layer) return !want && !icon.querySelector('canvas')
            const alpha=layer.getContext('2d').getImageData(layer.width/2, layer.height/2, 1, 1).data[3]
            return want && layer.width > 30 && alpha > 100
          })
        }""", arg=expected)

    def open_picker():
        page.locator("#choose").click()
        picker.wait_for(state="visible")
        assert page.evaluate("document.activeElement.closest('dialog')?.id==='picker'")

    assert full.is_checked()
    verify_icons(names)
    partial.check()
    verify_icons([])
    open_picker()
    assert picker.get_by_role("checkbox").count() == 20
    find = picker.get_by_label("Find an app")
    find.fill("wrong")
    assert picker.get_by_role("checkbox").count() == 0
    assert page.locator("#no-results").is_visible()
    find.fill("CaLEn")
    assert picker.get_by_role("checkbox").count() == 1
    chosen = ["Calendar", "Weather", "Timer", "Music", "Settings"]
    picker.get_by_role("checkbox", name=chosen[0]).check()
    find.fill("")
    for app in chosen[1:]:
        picker.get_by_role("checkbox", name=app).check()
    page.locator("#done").click()
    assert page.locator("#chosen-count").text_content() == "5 of 20 selected"
    verify_icons(chosen)
    if options.pictures:
        page.screenshot(path=options.pictures / "Selected-icons.png", full_page=True)
    full.check()
    verify_icons(names)
    partial.check()
    verify_icons(chosen)
    page.reload()
    page.wait_for_selector(".loading[hidden]", state="attached", timeout=65000)
    assert partial.is_checked()
    verify_icons(chosen)
    page.set_viewport_size({"width": 375, "height": 760})
    page.locator('[data-page="Control Center"]').click()
    page.locator('[data-page="Control Center"][aria-pressed="true"]').wait_for()
    verify_icons([])
    open_picker()
    checked = picker.locator("input:checked").evaluate_all("all => all.map(e=>e.value)")
    assert sorted(checked) == sorted(chosen)
    assert picker.evaluate("p=>p.scrollWidth<=p.clientWidth && p.scrollHeight<=p.clientHeight")
    if options.pictures:
        page.screenshot(path=options.pictures / "Choose-apps.png")
    page.keyboard.press("Escape")
    picker.wait_for(state="hidden")
    assert page.locator('[data-page="Control Center"]').get_attribute("aria-pressed") == "true"
    open_picker()
    page.locator("#clear").click()
    assert picker.locator("input:checked").count() == 0
    page.locator("#done").click()
    page.locator('[data-page="Home"]').click()
    full.check()
    verify_icons(names)


def check_personalization(page):
    """A compatible app, an icon-only app and the dock follow different rules."""
    page.set_viewport_size({"width": 1200, "height": 864})
    choose = page.locator("#choose")

    def change(name, value):
        option = page.locator(f'[data-options="{name}"] [value="{value}"]')
        option.click()
        assert option.get_attribute("aria-pressed") == "true"

    change("pack", "color")
    page.locator(".plate.color [data-liquid-surface=refracted]").first.wait_for(state="attached")
    change("dock", "floating")
    assert page.locator(".dock.floating > [data-liquid-surface]").count() == 0
    change("dock", "capsule")
    page.locator(".dock.capsule > [data-liquid-surface=refracted]").wait_for(state="attached")
    change("glass", "ocean")
    change("wall", "ink")
    page.locator('#wall[src$="ink.png"]').wait_for()
    change("pack", "tinted")
    page.locator(".plate.tinted").first.wait_for()
    page.locator('[data-open="Lists"]').tap()
    page.locator(".checklist [data-liquid-surface=refracted]").wait_for(state="attached")
    pill = page.locator("[data-list] [data-liquid-surface=refracted] canvas")
    pill.wait_for(state="attached")
    page.locator('.checklist input[value="Pasta"]').tap()
    assert pill.is_visible()
    assert page.locator("progress").get_attribute("value") == "3"
    page.locator('.scopes [value="selected"]').check()
    assert page.locator(".checklist [data-liquid-surface]").count() == 0
    assert page.locator('.checklist input[value="Pasta"]').is_checked()
    choose.click()
    page.locator('[data-show="follows"]').click()
    assert page.locator(".choices label:visible").count() == 1
    page.locator('.choices [value="Lists"]').check()
    page.locator('[data-show="all"]').click()
    page.locator('.choices [value="Messages"]').check()
    page.locator('[data-show="selected"]').click()
    assert page.locator(".choices label:visible").count() == 2
    page.locator("#done").click()
    page.locator(".checklist [data-liquid-surface=refracted]").wait_for(state="attached")
    assert page.locator('.checklist input[value="Pasta"]').is_checked()
    page.locator("[data-list]").click()
    assert page.locator(".checklist input:checked").count() == 6
    assert page.locator("[data-list]").inner_text() == "Uncheck all"
    assert pill.is_visible()
    page.keyboard.press("Escape")
    assert page.locator(".plate.tinted").count() == 2
    page.locator('[data-open="Messages"]').tap()
    assert page.locator(".sample").is_visible()
    assert page.locator("#home [data-liquid-surface]").count() == 0
    page.keyboard.press("Escape")
    page.locator('.scopes [value="full"]').check()
    page.locator(".status-trigger").tap()
    page.locator('[data-level="Brightness"] [data-glass-lens]').wait_for(state="attached")
    page.locator('[data-level="Brightness"]').press("ArrowRight")
    assert page.locator('[data-level="Brightness"]').get_attribute("aria-valuetext") == "81%"
    page.locator("[data-layout]").click()
    assert page.locator(".tools.compact").is_visible()
    page.reload()
    page.wait_for_selector(".loading[hidden]", state="attached")
    assert page.locator(".dock.capsule .plate.tinted").count() == 4
    page.locator('[data-page="Control Center"]').click()
    assert page.locator(".tools.compact").is_visible()
    page.set_viewport_size({"width": 320, "height": 710})
    assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
    assert page.locator(".device").bounding_box()["height"] < 710


def exercise(page, options):
    errors, wasm = [], []
    page.on("pageerror", lambda exc: errors.append(str(exc)[:240]))
    page.on("request", lambda req: wasm.append(req.url) if req.url.endswith(".wasm") else None)
    page.set_default_timeout(12000)
    if options.cpu:
        page.add_init_script("window.RUNE_CPU_FIRST='only'")
    page.goto(options.url.rstrip("/") + "/launcher.html?theme=light", wait_until="domcontentloaded")
    page.wait_for_selector(".loading[hidden]", state="attached", timeout=65000)
    screen = page.locator(".screen")
    canvas = page.locator("#home")

    def check(title):
        page.locator(f'[data-page="{title}"][aria-pressed="true"]:enabled').wait_for()
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
        if options.pictures:
            options.pictures.mkdir(parents=True, exist_ok=True)
            page.wait_for_timeout(750)
            page.screenshot(path=options.pictures / (title.replace(" ", "-") + ".png"), full_page=True)

    def point(x, y):
        box = canvas.bounding_box()
        return box["x"] + x * box["width"], box["y"] + y * box["height"]

    def target(role, name, fraction=.5):
        node = screen.get_by_role(role, name=re.compile(name, re.I)).first
        node.wait_for(state="attached")
        box = node.bounding_box()
        assert box and box["width"] > 3 and box["height"] > 3, (role, name, box)
        return box["x"] + fraction * box["width"], box["y"] + .5 * box["height"]

    def drag(start, end):
        page.mouse.move(*start)
        page.mouse.down()
        page.mouse.move(*end, steps=12)
        page.mouse.up()

    check("Home")
    page.mouse.click(*target("button", "^Clock widget"))
    until(page, "document.querySelector('#hint').textContent.startsWith('Clock')")
    page.keyboard.press("Escape")
    check("Home")
    canvas.scroll_into_view_if_needed()
    if options.browser != "webkit":
        # Use Chrome's multi-point touch input to cancel a partially open
        # panel. Playwright's higher-level Touchscreen currently only taps.
        client = page.context.new_cdp_session(page)
        for kind, y in (("touchStart", .12), ("touchMove", .18), ("touchMove", .34)):
            x, y = point(.8, y)
            client.send("Input.dispatchTouchEvent", {"type": kind, "touchPoints": [{"x": x, "y": y}]})
        client.send("Input.dispatchTouchEvent", {"type": "touchCancel", "touchPoints": []})
        client.detach()
        page.wait_for_timeout(700)
        check("Home")
    # A swipe beginning on a clock/calendar widget must not open that widget.
    drag(point(.21, .12), point(.21, .5))
    check("App Search")
    page.keyboard.press("Escape")
    check("Home")
    page.wait_for_timeout(500)
    drag(point(.8, .12), point(.8, .56))
    check("Control Center")
    page.wait_for_timeout(700)
    slider = screen.get_by_role("slider", name="Home brightness")
    drag(target("slider", "Home brightness", .76), target("slider", "Home brightness", .29))
    until(page, """() => parseFloat(document.querySelector(
        '[aria-label="Home brightness"]').getAttribute("aria-valuetext")) < 40""")
    page.mouse.click(*target("button", "Reset levels"))
    page.wait_for_selector('[aria-label="Home brightness"][aria-valuetext="76%"]', state="attached")
    assert slider.count() == 1
    page.mouse.click(*target("button", "Close Control Center"))
    check("Home")
    page.wait_for_timeout(650)
    drag(point(.39, .9), point(.39, .56))
    check("App Search")
    page.wait_for_timeout(650)
    # The search field remains keyboard-accessible during gesture handoff.
    page.mouse.click(*point(.52, .095))
    page.keyboard.type("notes", delay=40)
    screen.get_by_role("button", name="Calendar", exact=True).wait_for(state="detached")
    page.keyboard.press("Enter")
    until(page, "document.querySelector('#hint').textContent.startsWith('Notes')")
    # Let the newly opened app settle before targeting its moving close button.
    screen.get_by_role("button", name="Return home").click()
    check("Home")
    page.locator('[data-page="App Search"]').click()
    check("App Search")
    until(page, "document.activeElement.getAttribute('aria-label') === 'Filter apps'")
    page.keyboard.type("timer", delay=45)
    page.keyboard.press("Enter")
    until(page, "document.querySelector('#hint').textContent.startsWith('Timer')")
    page.keyboard.press("Escape")
    page.emulate_media(reduced_motion="reduce", contrast="more")
    page.evaluate("window.postMessage({type:'liquiddroid-theme',theme:'dark'}, location.origin)")
    page.wait_for_selector("html[data-theme=dark]")
    page.set_viewport_size({"width": 375, "height": 760})
    for title in ("Control Center", "App Search", "Home"):
        button = page.locator(f'[data-page="{title}"]')
        button.focus()
        page.keyboard.press("Space")
        check(title)
    page.set_viewport_size({"width": 844, "height": 390})
    check("Home")
    assert not wasm, "DOM Home must not load the standalone Rune bundle"
    # Also exercise the public binding without the page's minute timer.
    page.emulate_media(reduced_motion="reduce", contrast="no-preference")
    page.evaluate("""async () => {
        const host = document.createElement('aside')
        host.style.cssText='position:fixed;top:0;left:0;width:300px;height:650px'
        host.innerHTML='<canvas style="width:100%;height:100%"></canvas>'
        document.body.append(host)
        const {mount}=await import('./liquiddroid/index.js')
        window.changes=[]
        window.api=await mount(host.firstChild,{
            component:'launcher',renderer:'cpu',backdrop:'./liquiddroid/lagoon.svg',
            onChange:(value,id)=>changes.push([value,id])
        })
        api.clock(new Date(2032,1,29,21,58))
    }""")
    page.locator("aside").get_by_role("button", name=re.compile("Clock widget, 21:58")).wait_for(state="attached")
    page.locator("aside").get_by_role("button", name=re.compile("February 29")).wait_for(state="attached")
    if options.cpu:
        # Keep covering the separate canvas renderer, including its app mask
        # and pixel alignment. These names and bit positions match launcher.rs.
        backing = """full => {
          const canvas=document.querySelector('aside canvas')
          const rect=canvas.getBoundingClientRect()
          const layer=canvas.previousElementSibling?.shadowRoot?.querySelector('canvas')
          const buttons=[...document.querySelectorAll('aside button')]
          const selected=['Calendar','Weather','Timer','Music','Settings']
          return layer && [...selected,'Glass','Messages','Search','Library','Clock'].every(name=>{
            const b=buttons.find(e=>e.textContent===name)?.getBoundingClientRect()
            if (!b) return false
            const x=(b.left-rect.left+b.width/2)*layer.width/rect.width
            const y=(b.top-rect.top+b.width/2)*layer.height/rect.height
            const lit=layer.getContext('2d').getImageData(x,y,1,1).data[3]>100
            return lit===(full || selected.includes(name))
          })
        }"""
        until(page, backing, True)
        page.evaluate("api.launcherSkin(false,1 | 1 << 6 | 1 << 9 | 1 << 17 | 1 << 19)")
        until(page, backing, False)
        page.evaluate("api.launcherSkin(false,0)")
        until(page, "document.querySelector('aside canvas').previousElementSibling?.style.display==='none'")
        page.evaluate("api.launcherSkin(true,0)")
    page.evaluate("api.setValue(1)")
    until(page, "changes.at(-1)?.[0]==='Control Center'")
    page.wait_for_timeout(500)
    settled = page.evaluate("api.metrics().draws")
    page.evaluate("api.setValue(1)")
    page.wait_for_timeout(750)
    assert page.evaluate("api.metrics().draws") == settled, "Settled panel kept drawing"
    page.evaluate("api.show('switch')")
    until(page, "changes.at(-1)?.[1]==='switch'")
    page.evaluate("api.show('launcher')")
    until(page, "changes.at(-1)?.[0]==='Home'")
    page.evaluate("api.close();document.querySelector('aside').remove()")
    assert len(wasm) == 1, wasm
    check_skins(page, options)
    check_personalization(page)
    assert not errors, errors
    print("Liquid Home gestures, search, keyboard, contrast, rotation, clock, idle, skin, Lists, dock and persistence checks passed.")


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:4521")
    parser.add_argument("--browser", choices=("chrome", "chromium", "webkit"), default="chromium")
    parser.add_argument("--cpu", action="store_true")
    parser.add_argument("--pictures", type=Path)
    args = parser.parse_args()
    with sync_playwright() as driver:
        browser = (driver.webkit.launch() if args.browser == "webkit" else
                   driver.chromium.launch(channel="chrome" if args.browser == "chrome" else None))
        try:
            exercise(browser.new_page(viewport={"width": 1200, "height": 864}, has_touch=True), args)
        finally:
            browser.close()
