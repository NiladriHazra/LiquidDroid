"""Mobile gallery geometry, controls and software color over a real backing."""
from argparse import ArgumentParser
from playwright.sync_api import expect, sync_playwright
from render_checks import BROWSERS, launch, watch_renderer


def exercise(page, url):
    errors = watch_renderer(page)
    fonts = []
    page.on("response", lambda response: fonts.append(response.status)
            if response.url.endswith("/Roboto.ttf") else None)
    page.set_default_timeout(15000)
    address = url.rstrip("/") + "/mobile-example.html"
    page.route(address, lambda route: route.fulfill(content_type="text/html", body="""<!doctype html>
      <meta charset="utf-8"><style>body{margin:0}main{width:420px;height:910px}canvas{display:block;width:100%;height:100%}</style>
      <main><canvas aria-label="Mobile example"></canvas></main>"""))
    page.goto(address)
    page.evaluate("""async () => {
      const {mount} = await import('./liquiddroid/index.js')
      const canvas = window.surface = document.querySelector('canvas')
      window.historyOfValues = []
      window.ctrl = await mount(canvas, {
        component:'dock', galleryStyle:'mobile', appearance:'light', renderer:'cpu',
        backdrop:'./liquiddroid/pearl.png',
        onChange:(v,key) => { window.state = [key,v]; historyOfValues.push(state) }
      })
      window.backing = () => document.querySelector('[data-liquiddroid-optics]')?.shadowRoot
      window.plane = () => backing()?.querySelector('canvas[width="257"][height="385"]')
    }""")
    stage = page.locator("[data-rune-a11y]")

    def role(kind, name):
        return stage.get_by_role(kind, name=name, exact=True).first

    def expect_value(key, value):
        page.wait_for_function("""([key,value]) => window.state?.[0] === key &&
          (state[1] === value || typeof value === 'number' && Math.abs(value-state[1]) < 1e-5)""",
                               arg=[key, value])

    def show(key, value, **options):
        page.evaluate("([k,v]) => {window.state=null;ctrl.show(k,v)}", [key, options])
        expect_value(key, value)

    def tap(kind, name, x=.5, y=.5):
        rect = role(kind, name).bounding_box()
        assert rect and min(rect["width"], rect["height"]) > 2, name
        page.mouse.click(rect["x"] + x * rect["width"], rect["y"] + y * rect["height"])

    def set_value(key, value, expected=None):
        page.evaluate("v=>ctrl.setValue(v)", value)
        expect_value(key, value if expected is None else expected)

    def check_replay():
        result = page.evaluate("""async () => {
          const count=historyOfValues.length
          const {changes,draws}=await ctrl.measure({workload:"control",frames:48})
          await new Promise(requestAnimationFrame)
          return [changes,draws,historyOfValues.length-count]
        }""")
        assert result[0] >= 3 and result[1] >= 3 and result[2] == 0, result

    expect_value("dock", 0)
    role("tab", "Settings").wait_for(state="attached")
    assert fonts and all(200 <= status < 400 for status in fonts), fonts
    rect = stage.get_by_role("tablist").bounding_box()
    assert abs(rect["x"] - 38) < 1 and abs(rect["width"] - 344) < 1, rect
    tap("tab", "Settings")
    expect_value("dock", 3)
    show("host", False, galleryStyle="compact")
    page.evaluate("""() => {
      ctrl.pan(.8)
      ctrl.configure({galleryStyle:'mobile'})
    }""")
    role("button", "Live backdrop").wait_for(state="attached")
    # A repeated pan must be a no-op even though neither layout emitted a
    # new value. Equality of the bound value says nothing about the crop.
    positions = page.evaluate("""() => {
      const before = surface.style.backgroundPosition
      ctrl.pan(.8)
      return [before,surface.style.backgroundPosition]
    }""")
    assert positions[0] and positions[0] == positions[1], positions
    page.evaluate("ctrl.pan(.5)")
    show("portable", 0)
    floating = role("button", "Frosted glass")
    start_x = floating.bounding_box()["x"]
    tap("button", "Frosted glass")
    expect_value("portable", 1)
    expect(floating).to_be_attached()
    page.wait_for_function("x => document.querySelector('[aria-label=\"Frosted glass\"]').getBoundingClientRect().x > x+80",
                           arg=start_x)
    tap("button", "Frosted glass")
    expect_value("portable", 0)
    show("tab-host", 0)
    tap("button", "Play")
    role("button", "Pause").wait_for(state="attached")
    set_value("tab-host", 3, 1)
    role("button", "Play").wait_for(state="attached")
    set_value("tab-host", 0)
    role("button", "Pause").wait_for(state="attached")
    check_replay()
    role("button", "Pause").wait_for(state="attached")
    show("scaffold", -1)
    check_replay()
    show("adaptive-slider", .5)
    set_value("adaptive-slider", .89, 1)
    set_value("adaptive-slider", .32, .5)
    check_replay()
    print("OK dock, retained player state, track and brightness replays", flush=True)

    show("calendar", "2027-06-16")
    heading = role("button", "June 2027")
    expect(heading).to_have_attribute("aria-expanded", "false")
    previous = role("button", "Previous month").bounding_box()
    following = role("button", "Next month").bounding_box()
    title = heading.bounding_box()
    assert title["x"] < previous["x"] < following["x"]
    assert min(previous["width"], following["width"], title["height"]) >= 44
    # Reverse the page while July is still sliding in. Adjacent-month
    # padding must expose neither an invisible focus stop nor a day target.
    expect(stage.get_by_role("gridcell")).to_have_count(30)
    before = page.evaluate("historyOfValues.length")
    tap("button", "Next month")
    expect(role("button", "July 2027")).to_be_attached()
    expect(stage.get_by_role("gridcell")).to_have_count(31)
    tap("button", "Previous month")
    expect(heading).to_be_attached()
    expect(stage.get_by_role("gridcell")).to_have_count(30)
    expect(role("gridcell", "Wednesday, June 16, 2027")).to_have_attribute("aria-selected", "true")
    assert page.evaluate("historyOfValues.length") == before
    tap("button", "June 2027")
    expect(heading).to_have_attribute("aria-expanded", "true")
    month = role("spinbutton", "Month")
    year = role("spinbutton", "Year")
    expect(month).to_have_attribute("aria-valuetext", "June")
    expect(year).to_have_attribute("aria-valuetext", "2027")
    expect(stage.get_by_role("grid")).to_have_count(0)

    # Opening routes keyboard focus to Month without another click.
    # Browsing, including changing the year, never commits a day.
    page.wait_for_function("""() => document.getElementById(surface.getAttribute(
        'aria-activedescendant'))?.getAttribute('aria-label') === 'Month'""")
    page.keyboard.press("ArrowDown")
    expect(month).to_have_attribute("aria-valuetext", "July")
    tap("spinbutton", "Year")
    page.keyboard.press("ArrowDown")
    expect(year).to_have_attribute("aria-valuetext", "2028")
    expect(page.get_by_role("spinbutton")).to_have_count(2)
    page.keyboard.press("Escape")
    expect(role("button", "July 2028")).to_have_attribute("aria-expanded", "false")
    expect_value("calendar", "2027-06-16")
    # Wait through the entire closing animation to catch a replaced focus scope.
    page.wait_for_timeout(500)
    expect(page.get_by_role('button', name='July 2028')).to_have_count(1)
    page.wait_for_function("""() => {
        const focused=document.getElementById(surface.getAttribute('aria-activedescendant'))
        return focused?.closest('[data-rune-a11y]') &&
          (focused.getAttribute('aria-label') || focused.textContent) === 'July 2028'
    }""")
    tap("gridcell", "Wednesday, July 19, 2028")
    expect_value("calendar", "2028-07-19")
    expect(page.get_by_role("gridcell", name="Wednesday, July 19, 2028")).to_have_count(1)
    page.evaluate("ctrl.configure({reducedMotion:true})")
    tap("button", "July 2028")
    expect(year).to_have_attribute("aria-valuetext", "2028")
    set_value("calendar", "2024-02-29")
    expect(month).to_have_attribute("aria-valuetext", "February")
    expect(year).to_have_attribute("aria-valuetext", "2024")
    tap("button", "February 2024")
    expect(role("gridcell", "Thursday, February 29, 2024")).to_have_attribute("aria-selected", "true")
    expect(stage.get_by_role("gridcell")).to_have_count(29)
    tap("gridcell", "Thursday, February 29, 2024")
    page.keyboard.press("ArrowRight")
    expect(role("button", "March 2024")).to_be_attached()
    expect(role("gridcell", "Friday, March 1, 2024")).to_be_attached()
    expect_value("calendar", "2024-02-29")
    page.keyboard.press("Enter")
    expect_value("calendar", "2024-03-01")
    set_value("calendar", "1900-01-01")
    expect(role("button", "Previous month")).to_be_disabled()
    set_value("calendar", "2100-12-31")
    expect(role("button", "Next month")).to_be_disabled()
    page.evaluate("ctrl.configure({reducedMotion:false})")
    print("OK calendar browsing, keyboard focus, controlled leap date and year limits", flush=True)

    show("date-time", "2027-06-16T09:30")
    set_value("date-time", "2027-06-20T21:29", "2027-06-20T21:25")
    show("time", "09:30")
    hour = role("spinbutton", "Hour")
    minute = role("spinbutton", "Minute")
    period = role("spinbutton", "Period")
    page.wait_for_function("""() => document.querySelector('[role=spinbutton][aria-label=Hour]')
                            ?.getAttribute('aria-valuetext') === '9'""")
    set_value("time", "11:55")
    tap("spinbutton", "Minute")
    page.keyboard.press("ArrowDown")
    expect_value("time", "12:00")
    expect(period).to_have_attribute("aria-valuetext", "PM")
    expect(hour).to_have_attribute("aria-valuetext", "12")
    page.keyboard.press("ArrowUp")
    expect_value("time", "11:55")
    expect(hour).to_have_attribute("aria-valuetext", "11")
    expect(minute).to_have_attribute("aria-valuetext", "55")
    expect(period).to_have_attribute("aria-valuetext", "AM")
    page.keyboard.press("ArrowRight")
    page.keyboard.press("ArrowDown")
    expect_value("time", "23:55")
    set_value("time", "09:57", "09:55")
    page.evaluate("ctrl.configure({galleryStyle:'compact'})")
    page.wait_for_function("state[1]!=='09:55'")
    set_value("time", "09:57")
    show("color-well", "#5e30eb", galleryStyle="mobile")
    print("OK five-minute time wheels, compact precision and accent", flush=True)

    show("actions", -1, reducedMotion=True)
    move = role("button", "Move track")
    opener = move.bounding_box()
    assert opener["width"] >= 370 and opener["y"] < 260, opener
    tap("button", "Move track")
    tap("button", "Archive")
    expect_value("actions", 1)
    tap("button", "Move track")
    tap("button", "Cancel")
    role("button", "Archive").wait_for(state="detached")
    expect_value("actions", 1)
    show("popover", False)
    trigger = role("button", "Golden hour").bounding_box()
    assert trigger["width"] >= 370 and trigger["y"] < 260, trigger
    tap("button", "Golden hour")
    expect_value("popover", True)
    bubble = role("dialog", "Golden hour").bounding_box()
    assert 0 < bubble["y"] - trigger["y"] - trigger["height"] < 32, bubble
    page.keyboard.press("Escape")
    expect_value("popover", False)
    print("OK archive, cancel, anchored popover and Escape", flush=True)

    # Cancel once during the entrance, then complete a destructive action.
    # Late Escape or another tap on the outgoing sheet cannot roll it back.
    show("alert", False, reducedMotion=False)
    tap("button", "Delete photo")
    role("button", "Cancel").wait_for(state="attached")
    page.keyboard.press("Escape")
    role("button", "Delete").wait_for(state="detached")
    expect_value("alert", False)
    tap("button", "Delete photo")
    role("button", "Delete").wait_for(state="attached")
    page.wait_for_timeout(420)
    tap("button", "Delete")
    expect_value("alert", True)
    page.keyboard.press("Escape")
    role("button", "Delete").wait_for(state="detached")
    expect_value("alert", True)
    tap("button", "Undo delete")
    expect_value("alert", False)
    set_value("alert", True)
    role("button", "Undo delete").wait_for(state="attached")
    set_value("alert", False)
    for key in ["actions", "menu-item", "menu-separator"]:
        show(key, -1)
        set_value(key, 1)
        set_value(key, -1)
    for key in ["popover", "sheet"]:
        show(key, False)
        set_value(key, True)
        set_value(key, False)
    print("OK interrupted confirmation, Delete, undo and controlled overlays", flush=True)

    show("search", "", reducedMotion=False)
    role("button", "Big Sur").wait_for(state="attached")
    assert not role("button", "Carmel").count()
    tap("button", "Remove Favorites")
    role("button", "Carmel").wait_for(state="attached")
    opener = role("button", "Search places").bounding_box()
    assert opener["x"] > 320 and opener["y"] > 810, opener
    tap("button", "Search places")
    # Rune exposes the real IME textarea outside its accessibility mirror
    # while editing. Check actual keyboard ownership before sending input.
    field = page.get_by_role("textbox", name="Search places", exact=True).first
    page.wait_for_function("""() => document.activeElement?.matches(
        'textarea[aria-label="Search places"],input[aria-label="Search places"]')""")
    page.keyboard.type("car", delay=70)
    expect_value("search", "car")
    role("button", "Big Sur").wait_for(state="detached")
    tap("button", "Carmel")
    role("button", "Carmel Saved").wait_for(state="attached")
    expect_value("search", "car")
    tap("button", "Close search")
    expect_value("search", "")
    role("button", "Search places").wait_for(state="attached")
    tap("button", "Search places")
    field.wait_for(state="attached")
    page.keyboard.type("xyz", delay=60)
    expect_value("search", "xyz")
    tap("button", "Clear search")
    expect_value("search", "")
    role("button", "Big Sur").wait_for(state="attached")
    tap("button", "Close search")
    role("button", "Search places").wait_for(state="attached")
    tap("button", "Search places")
    field.wait_for(state="attached")
    page.keyboard.press("Escape")
    role("button", "Search places").wait_for(state="attached")
    set_value("search", "mon")
    field.wait_for(state="attached")
    role("button", "Monterey").wait_for(state="attached")
    print("OK floating search, focus, query, clearing and programmatic open", flush=True)

    show("color", "#fe6250", colorStyle="sheet", reducedMotion=True)
    page.wait_for_function("!!plane()")

    def aligned():
        page.wait_for_function("""() => {
          const target = [...document.querySelectorAll('[data-rune-a11y] [role="slider"]')]
            .find(x=>x.getAttribute('aria-label')==='Hue and lightness')
          const field = plane()?.getBoundingClientRect()
          const hit = target?.getBoundingClientRect()
          return field && field.width > 10 && hit &&
            ['width','height','x','y'].every(k=>Math.abs(field[k]-hit[k]) < 1.25)
        }""")

    aligned()
    page.evaluate("window.texture=plane()")
    tap("slider", "Hue and lightness", .5, 1/3)
    page.wait_for_function("state[1].startsWith('#0') && parseInt(state[1].slice(3,5),16)>240")
    assert page.evaluate("plane()===texture")
    before = page.evaluate("state[1]")
    tap("slider", "Saturation", .35)
    page.wait_for_function("prev=>state[1]!==prev", arg=before)
    tap("slider", "Opacity", .5)
    page.wait_for_function("state[1].length===9 && Math.abs(parseInt(state[1].slice(-2),16)-128)<3")
    page.evaluate("ctrl.configure({reducedMotion:false})")
    bar = role("slider", "Opacity").bounding_box()
    page.mouse.move(bar["x"] + bar["width"] * .5, bar["y"] + bar["height"] / 2)
    page.mouse.down()
    try:
        page.mouse.move(bar["x"] + bar["width"] * .8, bar["y"] + bar["height"] / 2, steps=6)
        # A zero-size absolute element with a border still draws a dot.
        # The resting thumb must fully disappear while the lens is raised.
        page.wait_for_function("""()=>[...backing().querySelectorAll('div')].some(
          e=>e.style.borderRadius==='50%' && e.hidden && !e.getClientRects().length)""")
    finally:
        page.mouse.up()
    page.wait_for_function("""()=>![...backing().querySelectorAll('div')].some(
      e=>e.style.borderRadius==='50%' && e.hidden)""")
    page.evaluate("ctrl.configure({reducedMotion:true})")
    picked = page.evaluate("state[1]")
    page.evaluate("surface.parentElement.style.width='320px'")
    # A compositor frame can have both old rectangles aligned before the
    # accessibility mirror and the optical layer receive the resize.
    page.wait_for_function("plane()?.getBoundingClientRect().width < 300")
    aligned()
    tap("tab", "Grid")
    page.wait_for_function("!plane()")
    tap("tab", "Spectrum")
    aligned()
    tap("button", "Close color picker")
    page.wait_for_function("!plane()")
    tap("button", "Show colors")
    aligned()
    expect_value("color", picked)
    page.evaluate("ctrl.configure({opaque:true})")
    page.wait_for_function("!plane()")
    tap("slider", "Saturation", .8)
    page.wait_for_function("prev=>state[1]!==prev", arg=picked)
    page.evaluate("ctrl.configure({opaque:false})")
    aligned()
    show("stepper", 2)
    assert page.evaluate("!plane()")
    page.evaluate("ctrl.close()")
    assert page.evaluate("!backing()")
    assert not errors, errors
    print("OK spectrum, opacity, resizing, fallback, restoration and cleanup", flush=True)


if __name__ == "__main__":
    parser = ArgumentParser()
    parser.add_argument("--url", required=True)
    parser.add_argument("--browser", choices=BROWSERS, default="chrome")
    args = parser.parse_args()
    with sync_playwright() as driver:
        browser = launch(driver, args.browser)
        try:
            exercise(browser.new_page(viewport={"width": 480, "height": 960},
                                      device_scale_factor=1.6), args.url)
        finally:
            browser.close()
