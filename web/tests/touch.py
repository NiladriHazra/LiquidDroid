"""Exercise actual touch input with a mobile viewport and browser gesture handling."""
from argparse import ArgumentParser
from math import hypot
import re

from playwright.sync_api import expect, sync_playwright
from render_checks import watch_renderer


def check(page, url, chromium):
    errors = watch_renderer(page)
    page.set_default_timeout(20000)
    page.goto(url.rstrip("/") + "/#/glass-tabs", wait_until="domcontentloaded")
    page.wait_for_selector(".lens-set [data-liquid-surface=refracted]")
    tabs = page.locator(".lens-tabs button")
    lens = page.locator(".lens-tabs [data-glass-lens]")

    def center(node):
        r = node.bounding_box()
        return r["x"] + r["width"] / 2, r["y"] + r["height"] / 2

    def at_rest(index):
        expect(tabs.nth(index)).to_have_attribute("aria-pressed", "true")
        page.wait_for_function("""i => {
            let a=document.querySelectorAll('.lens-tabs button')[i].getBoundingClientRect()
            let b=document.querySelector('.lens-tabs [data-glass-lens]').getBoundingClientRect()
            return Math.abs(a.left-b.left)<.6 && Math.abs(a.width-b.width)<.6 && Math.abs(a.height-b.height)<.6
        }""", arg=index)

    tabs.nth(2).tap()
    at_rest(2)
    if chromium:
        session = page.context.new_cdp_session(page)

        def touch(phase, x=0, y=0):
            points = [] if phase in ("End", "Cancel") else [{"x": x, "y": y, "id": 4, "force": .7}]
            session.send("Input.dispatchTouchEvent", {"type": "touch" + phase, "touchPoints": points})

        # The first horizontal drag transfers implicit pointer capture from
        # the native tab button. The raised lens may stretch but must stop.
        sx, sy = center(tabs.nth(2))
        tx, ty = center(tabs.nth(3))
        width = tabs.last.bounding_box()["width"]
        touch("Start", sx, sy)
        for i in range(1, 8):
            touch("Move", sx + i * (tx - sx) / 7, ty)
        touch("Move", 387, ty + 7)
        page.wait_for_function("""() => {
            const lens=document.querySelector('.lens-tabs [data-glass-lens]').getBoundingClientRect()
            const target=document.querySelector('.lens-tabs button:last-child').getBoundingClientRect()
            return lens.width>target.width*1.22 && lens.left+lens.width/2>target.left+target.width/2
        }""")
        box = lens.bounding_box()
        assert box["width"] < width * 1.8 and hypot(center(lens)[0] - tx, center(lens)[1] - ty) < 24, box
        # Check the held pose too. A single frame of inertial overshoot
        # can cross the stretch threshold and then contract too early.
        held = page.evaluate("""async () => {
            const lens=document.querySelector('.lens-tabs [data-glass-lens]')
            const target=document.querySelector('.lens-tabs button:last-child')
            let last, stable=0
            for (let i=0;i<100;i++){
                await new Promise(requestAnimationFrame)
                const b=lens.getBoundingClientRect()
                stable=last && Math.abs(b.x-last.x)<.02 && Math.abs(b.width-last.width)<.02 ? stable+1 : 0
                if(stable>=5)return [b.width/target.getBoundingClientRect().width,b.x+b.width/2,b.y+b.height/2]
                last=b
            }
        }""")
        assert held and 1.22 < held[0] < 1.8 and hypot(held[1]-tx,held[2]-ty)<24, held
        touch("Cancel")
        at_rest(2)
        touch("Start", sx, sy)
        for i in range(1, 10):
            touch("Move", sx + (center(tabs.first)[0] - sx) * i / 9, sy)
        touch("End")
        at_rest(0)

    page.get_by_role("button", name="Find a destination").tap()
    field = page.get_by_role("searchbox", name="Find a tab")
    field.fill("pro")
    page.locator("#quick-search button").tap()
    at_rest(3)
    page.evaluate("location.hash='/glass-switch'")
    toggle = page.get_by_role("switch", name="Liquid Glass")
    # The backdrop and thumb are siblings at z-index -1. The fill needs
    # to paint between them even when the backdrop is a solid bitmap.
    track = toggle.locator("[data-liquid-surface] + .live-track")
    expect(track.locator("+ [data-glass-lens]")).to_have_count(1)
    expect(track).to_have_css("z-index", "-1")
    expect(track).to_have_css("background-color", "rgba(42, 210, 117, 0.867)")
    toggle.tap()
    expect(toggle).to_have_attribute("aria-checked", "false")
    expect(track).to_have_css("background-color", "rgba(18, 22, 35, 0.314)")
    page.evaluate("location.hash='/glass-volume'")
    volume = page.get_by_role("slider", name="Volume")
    fill = volume.locator("[data-liquid-surface] + .live-track")
    expect(fill.locator("+ [data-glass-lens]")).to_have_count(1)
    expect(fill).to_have_css("z-index", "-1")
    expect(fill).to_have_css("background-image", re.compile("linear-gradient"))
    original = fill.evaluate("el => getComputedStyle(el).backgroundImage")
    volume.tap(position={"x": 60, "y": 20})
    assert float(volume.get_attribute("aria-valuenow")) < .34
    expect(fill).not_to_have_css("background-image", original)
    page.evaluate("location.hash='/glass-tabs'")
    page.emulate_media(reduced_motion="reduce")
    tabs.nth(1).tap()
    at_rest(1)

    page.emulate_media(reduced_motion="no-preference")
    page.evaluate("location.hash='/dock'")
    page.wait_for_selector("#scene.ready")
    value = page.locator(".value")
    expect(value).to_have_text("Explore")
    mirror = page.locator('#stage [data-rune-a11y][data-rune-canvas-id="scene"]')
    first = mirror.get_by_role("tab", name="Explore", exact=True).first
    last = mirror.get_by_role("tab", name="Library", exact=True).first
    first.wait_for(state="attached")
    last.wait_for(state="attached")
    if chromium:
        # Drag beyond the last hit target. Contact cancellation must
        # return the lens to Explore, and releasing must select Library.
        x, y = center(first)
        end = min(382, center(last)[0] + 52)
        for phase in ("Cancel", "End"):
            touch("Start", x, y)
            for i in range(1, 15):
                touch("Move", x + (end - x) * i / 14, y - i * .4)
            touch(phase)
            if phase == "Cancel":
                page.wait_for_timeout(350)
                expect(value).to_have_text("Explore")
    else:
        page.touchscreen.tap(*center(last))
    expect(value).to_have_text("Library")
    page.touchscreen.tap(*center(first))
    expect(value).to_have_text("Explore")
    page.emulate_media(reduced_motion="reduce")
    page.evaluate("location.hash='/swipe'")
    records = "Alpine lake · Evening tide · Daybreak"
    expect(value).to_have_text(records)
    row = mirror.get_by_role("button", name="Alpine lake", exact=True).first
    row.wait_for(state="attached")
    box = row.bounding_box()
    x, y = box["x"] + box["width"] * .85, box["y"] + box["height"] * .5
    if chromium:
        # Cancel a fully armed swipe. Native touch cancellation must never
        # remove a recording, even when the finger passes the commit point.
        for phase in ("Cancel", "End"):
            touch("Start", x, y)
            for i in range(1, 11):
                touch("Move", x - box["width"] * .078 * i, y)
            touch(phase)
            if phase == "Cancel":
                page.wait_for_timeout(250)
                expect(value).to_have_text(records)
    else:
        # Playwright WebKit exposes taps but no low-level contact stream.
        page.touchscreen.tap(x, y)
        page.wait_for_function("""() => Array.from(document.querySelectorAll('#stage button, #stage [role=button]'))
          .some(b => (b.ariaLabel || b.textContent) === 'Remove' && b.getBoundingClientRect().width > 40)""")
        page.touchscreen.tap(box["x"] + box["width"] - 38, y)
    expect(value).to_have_text("Evening tide · Daybreak")
    restore = mirror.get_by_role("button", name="Restore all", exact=True)
    restore.wait_for(state="attached")
    page.touchscreen.tap(*center(restore))
    expect(value).to_have_text(records)
    assert not errors, errors
    print("Touch taps, search, slider, switch, Rune dock, removal, restoration and reduced motion passed. Native drag and cancellation", chromium)


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:4521/")
    parser.add_argument("--browser", choices=("webkit", "chrome", "chromium"), default="chrome")
    args = parser.parse_args()
    with sync_playwright() as pw:
        browser = pw.chromium.launch(channel="chrome") if args.browser == "chrome" else getattr(pw, args.browser).launch()
        try:
            page = browser.new_page(viewport={"width": 390, "height": 820}, is_mobile=True,
                                    has_touch=True, device_scale_factor=2)
            check(page, args.url, args.browser != "webkit")
        finally:
            browser.close()
