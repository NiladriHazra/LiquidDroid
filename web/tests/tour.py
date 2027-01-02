"""Exercise the live screens behind the Web app tour in a real browser."""
import argparse
from pathlib import Path
from time import monotonic

from playwright.sync_api import expect, sync_playwright
from render_checks import BROWSERS, launch, watch_renderer


def delayed_start(page, args):
    """Drive real fields with the first Wasm request still in flight."""
    failures = watch_renderer(page)
    page.set_default_timeout(20000)
    for screen, value in [("date-time", "2028-02-29T21:43"), ("hours", "15:27")]:
        requests = []
        page.route("**/*.wasm*", lambda route: requests.append(route))
        page.goto(args.url.rstrip("/") + "/demo.html?renderer=" + args.renderer + "#/" + screen,
                  wait_until="domcontentloaded")
        page.get_by_role("button", name="Compact", exact=True).click()
        field = page.locator(".compact-picker input")
        field.fill(value)
        field.dispatch_event("change")
        if screen == "date-time":
            page.get_by_role("button", name="Wheels", exact=True).click()
        header = page.locator('[data-click="theme"]')
        header.click()
        # A slow dynamic import can still be resolving when the first edit
        # lands. Hold the real request until all input is complete, whether
        # the route callback runs before or after the theme button.
        deadline = monotonic() + 15
        while not requests and monotonic() < deadline:
            page.wait_for_timeout(10)
        assert len(requests) == 1, (screen, len(requests))
        requests[0].continue_()
        expect(page.locator("#demo")).to_have_attribute("data-ready", screen, timeout=70000)
        page.unroute("**/*.wasm*")
        if screen == "hours":
            expect(field).to_have_value(value)
            page.get_by_role("button", name="Wheels", exact=True).click()
        control = page.locator('canvas[data-demo]')
        expect(control).to_have_attribute("data-value", value)
        if screen == "date-time":
            expect(page.locator(".stage [role=spinbutton]")).to_have_count(4)
            box = control.bounding_box()
            print("Wheels screen geometry", box, control.evaluate("e=>getComputedStyle(e).height"), flush=True)
            expect(control).to_have_css("height", "260px")
            assert abs(box["height"] - 260) < .1, box
        node = control.element_handle()
        header.focus()
        header.press("Enter")
        expect(header).to_be_focused()
        assert node.evaluate("n=>n.isConnected")
        expect(control).to_have_attribute("data-value", value)
        page.get_by_role("button", name="Compact", exact=True).click()
        expect(field).to_have_value(value)
        # Ensure this is a fresh module download on the next iteration.
        page.goto("about:blank")
    assert not failures, failures


def check(page, args):
    errors = watch_renderer(page)
    page.set_default_timeout(20000)
    page.goto(args.url.rstrip("/") + "/demo.html?renderer=" + args.renderer + "#/date-time",
              wait_until="domcontentloaded")
    demo = page.locator('#demo')

    def visit(key):
        page.evaluate("id=>location.hash='/'+id", key)
        expect(demo).to_have_attribute("data-ready", key, timeout=70000)
        assert page.evaluate("document.querySelector('.page').scrollWidth <= innerWidth")

    def button(name):
        return page.get_by_role("button", name=name, exact=True).first

    def capture(key):
        if args.pictures:
            page.screenshot(path=args.pictures / (key + '.png'))

    def control(key):
        return page.locator('canvas[data-demo="' + key + '"]')

    # Freeform dates stay local. Editing a leap day in Compact must update
    # both the calendar and the wheel, even after changing modes twice.
    visit('date-time')
    expect(page.locator('#selection')).not_to_be_empty()
    capture('inline')
    button('Compact').click()
    field = page.locator('.compact-picker input')
    expect(field).to_be_visible()
    field.fill('2028-02-29T23:45')
    field.dispatch_event("change")
    date = control("date-time")
    # Hidden canvases sleep. Check the native field now and the Rune
    # value once it has produced a visible frame again.
    expect(field).to_have_value('2028-02-29T23:45')
    for label in ("Wheels", "Inline"):
        button(label).click()
        expect(date).to_be_visible()
        expect(date).to_have_attribute("data-value", "2028-02-29T23:45")
    expect(page.locator('.stage').get_by_text('February 2028', exact=True).first).to_be_attached()
    button('Wheels').click()
    for width in (320, 375, 420):
        page.set_viewport_size({"width":width, "height":910})
        page.wait_for_function("""()=>{
          const box = document.querySelector('canvas[data-demo]').getBoundingClientRect()
          const parts = [...document.querySelectorAll('.stage [data-rune-a11y] [role=spinbutton]')]
          const bounds = parts.map(part=>part.getBoundingClientRect())
          const left = bounds[0]?.left - box.left, right = box.right - bounds[3]?.right
          return bounds.length===4 && left>14 && Math.abs(left-right)<2 &&
            bounds.every(b=>b.width>=44 && b.top>=box.top && b.bottom<=box.bottom)
        }""", timeout=6500)
        if args.pictures:
            page.wait_for_timeout(450)
            capture('appointment-' + str(width))
    # Scroll into March, then make sure the other views inherit both parts.
    day_box = page.get_by_role('spinbutton', name='Day', exact=True).first.bounding_box()
    page.mouse.click(day_box['x'] + day_box['width']/2, day_box['y'] + day_box['height']/2 + 32)
    expect(date).to_have_attribute("data-value", "2028-03-01T23:45")
    button('Compact').click()
    expect(field).to_have_value('2028-03-01T23:45')
    visit('calendar')
    calendar = control('calendar')
    # Rune creates a separate mirror for keyboard focus after a click.
    cells = page.locator('.stage [role=gridcell][id^=calendar-day-]')

    def select_day(index):
        # The mirror exposes bounds while pointer input goes to the canvas.
        box = cells.nth(index).bounding_box()
        page.mouse.click(box['x'] + box['width']/2, box['y'] + box['height']/2)
        return calendar

    button('Multiple').click()
    expect(calendar).to_have_attribute('data-value', '')
    select_day(16)
    expect(cells.nth(16)).to_have_attribute('aria-selected', 'true')
    day = calendar.get_attribute('data-value')
    select_day(9)
    expect(cells.nth(9)).to_have_attribute('aria-selected', 'true')
    assert calendar.get_attribute('data-value').split(',')[1:] == [day]
    expect(cells.nth(16)).to_have_attribute('aria-selected', 'true')
    capture('multiple')
    expect(select_day(9)).to_have_attribute('data-value', day)
    button('Clear selection').click()
    expect(calendar).to_have_attribute('data-value', '')
    expect(page.locator('.stage [role=gridcell][id^=calendar-day-][aria-selected=true]')).to_have_count(0)
    button('Range').click()
    expect(select_day(16)).to_have_attribute('data-value', day)
    select_day(9)
    expect(page.locator('.stage [role=gridcell][id^=calendar-day-][aria-selected=true]')).to_have_count(8)
    assert calendar.get_attribute('data-value').split('/')[1:] == [day]
    capture('range')
    visit('hours')
    button('Compact').click()
    field.fill('16:08')
    field.dispatch_event('change')
    button('Wheels').click()
    expect(control('time')).to_have_attribute('data-value', '16:08')
    expect(page.locator('#selection')).to_have_text('16:08')

    visit('layers')
    shade = page.locator('.modal-shade')
    for confirm in (False, True):
        box = control('alert').bounding_box()
        center = (box['x'] + box['width']/2, box['y'] + box['height']/2)
        page.mouse.click(*center)
        page.wait_for_function("()=>Number(document.querySelector('.modal-shade').style.opacity)>.12")
        expect(page.locator('.head')).to_have_attribute("inert", "")
        target = button("Delete" if confirm else "Cancel")
        target.wait_for(state="attached")
        page.wait_for_timeout(350)
        if confirm:
            capture('alert')
        rect = target.bounding_box()
        page.mouse.click(rect["x"]+rect["width"]/2, rect["y"]+rect["height"]/2)
        expect(shade).to_have_css("opacity", "0", timeout=10000)
        expect(control('alert')).to_have_attribute('data-value', str(confirm).lower())
        assert not page.locator('.head[inert]').count()

    # Moving the loupe samples the same still as the full-resolution view.
    # Drag beyond the top of the board, then move inward with a single key.
    visit('lens')
    loupe = page.locator('.loupe')
    board = page.locator('.art-board')
    size = loupe.locator('canvas')
    page.wait_for_function("""() => {
        const el = document.querySelector('.loupe')
        return el.querySelector('canvas')?.width >= el.offsetWidth - 1
    }""")
    rest = size.evaluate('c=>c.width')
    bounds = board.bounding_box()
    middle = bounds['x'] + bounds['width']/2
    page.mouse.move(middle, bounds['y'] + bounds['height']/2)
    page.mouse.down()
    page.mouse.move(middle, max(1, bounds['y'] - 40), steps=7)
    page.mouse.up()
    top = loupe.bounding_box()['y']
    assert abs(top-bounds['y']) < 2, (top, bounds)
    loupe.press('ArrowDown')
    assert loupe.bounding_box()['y'] > top+5
    page.wait_for_function("width=>document.querySelector('.loupe canvas').width===width", arg=rest)
    capture('lens')

    # A second drag starting on the Glass label must not start a native
    # text selection and cancel the pointer capture.
    visit('light-shift')
    bounds = board.bounding_box()
    middle = bounds['x'] + bounds['width']/2
    for fraction in (.24, .76):
        box = loupe.bounding_box()
        page.mouse.move(box['x']+box['width']/2, box['y']+box['height']/2)
        page.mouse.down()
        target = bounds['y'] + bounds['height'] * fraction
        page.mouse.move(middle, target, steps=9)
        page.mouse.up()
        box = loupe.bounding_box()
        assert abs(box['y'] + box['height']/2 - target) < 2, (box, target)
        assert page.evaluate("getSelection().isCollapsed")
    capture('light-shift')

    visit('timer')
    button('Start').click()
    expect(button('Pause')).to_be_visible()
    face = page.locator('.counter span')
    page.locator('[data-click=theme]').click()
    expect(button('Pause')).to_be_visible()
    expect(face).not_to_have_text("07:00")
    button('Pause').click()
    remaining = face.inner_text()
    page.locator('[data-click=theme]').click()
    expect(button('Resume')).to_be_visible()
    expect(face).to_have_text(remaining)

    visit('appearance')
    button('System').click()
    page.emulate_media(color_scheme="dark")
    expect(demo).to_have_attribute('data-theme', 'dark')
    page.emulate_media(color_scheme="light")
    expect(demo).to_have_attribute('data-theme', 'light')
    page.get_by_role("switch", name="Reduce motion").click()
    expect(demo).to_have_class("reduce")
    visit('morph')
    button('Separate buttons').click()
    assert page.locator('#spacing').input_value() == '39'
    button('Join buttons').click()
    assert page.locator('#spacing').input_value() == '1'
    visit('index')
    search = page.get_by_role('searchbox')
    search.fill('audio controls')
    search.press("Enter")
    expect(demo).to_have_attribute("data-ready", "mix-console", timeout=40000)
    visit('materials')
    for size, detail in [('Small', 'Compact controls'), ('Medium', 'Floating controls'), ('Large', 'Large surfaces')]:
        button(size).click()
        expect(page.locator('.regular .material-detail')).to_have_text(detail)
        expect(page.locator('.clear .material-detail')).to_have_text('Deeper refraction')
        expect(page.locator('.material-pane canvas')).to_have_count(2)
    button('Fine tune').click()
    page.locator('#frost').press('Home')
    expect(page.locator('.sliders output')).to_have_text('0 px')
    for width in [320, 375, 420, 768]:
        page.set_viewport_size({"width":width,"height":745})
        assert page.evaluate("document.documentElement.scrollWidth<=innerWidth")
    assert not errors, errors
    print("Tour passed inline, compact, leap date, multiple, range, modal shade, cancellation, appearance, reduced motion, search and resize")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:4521/")
    parser.add_argument("--browser", choices=BROWSERS, default="chrome")
    parser.add_argument("--renderer", choices=("cpu", "auto"), default="cpu")
    parser.add_argument("--pictures", type=Path)
    options = parser.parse_args()
    with sync_playwright() as pw:
        browser = launch(pw, options.browser)
        try:
            page = browser.new_page(viewport={"width":420, "height":910})
            delayed_start(page, options)
            check(page, options)
        finally:
            browser.close()
