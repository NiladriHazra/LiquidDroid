"""Record the same Studio tab gesture at phone, tablet and desktop widths.

Optionally serve a previous static build through Playwright routes to compare
it without another server. Nothing outside the selected site directory is read.
"""

from argparse import ArgumentParser
from pathlib import Path
from urllib.parse import unquote, urlsplit

from playwright.sync_api import expect, sync_playwright

from render_checks import BROWSERS, launch, watch_renderer

HEIGHT = {320: 680, 390: 844, 844: 1050, 1280: 800, 1440: 960, 1920: 1080}


def exercise(browser, options, width, light, reduced):
    height = HEIGHT.get(width, 920)
    mode = ("light" if light else "dark") + ("-reduced" if reduced else "")
    page = browser.new_page(viewport={"width": width, "height": height},
                            color_scheme="light" if light else "dark",
                            reduced_motion="reduce" if reduced else "no-preference",
                            device_scale_factor=options.dpr, has_touch=width <= 844)
    page.set_default_timeout(20000)
    errors = watch_renderer(page)
    url = options.url.rstrip("/") + "/"
    if options.site:
        root = options.site.resolve()

        def serve(route):
            path = (root / (unquote(urlsplit(route.request.url).path).strip("/") or "index.html")).resolve()
            if path.is_relative_to(root) and path.is_file():
                route.fulfill(path=path)
            else:
                route.fulfill(status=404)

        page.route(url + "**", serve)

    def snap(name):
        dx = page.evaluate("document.documentElement.scrollWidth - innerWidth")
        assert dx <= 1 and abs(page.evaluate("scrollX")) <= 1, (width, name, dx)
        if options.pictures:
            page.screenshot(path=options.pictures / f"{width}-{mode}-{name}.png")

    page.goto(url + "#/glass-tabs", wait_until="domcontentloaded")
    page.wait_for_selector(".lens-set [data-liquid-surface=refracted]")
    page.evaluate("document.fonts.ready")
    if light:
        page.locator("#theme").click()
        page.locator("#tune").click()
        page.locator("[data-art=pearl]").click()
        page.locator("#tune").click()
        page.evaluate("window.scrollTo({top:0,behavior:'instant'})")
    tabs = page.locator(".lens-tabs nav button")
    expect(tabs).to_have_count(4)
    page.wait_for_timeout(580)
    tabs.first.scroll_into_view_if_needed()
    items = [tab.bounding_box() for tab in tabs.all()]
    assert all(item and min(item["width"], item["height"]) >= 44 for item in items), items
    first = items[0]["x"] + items[0]["width"] / 2
    last = items[-1]["x"] + items[-1]["width"] / 2
    y = items[0]["y"] + items[0]["height"] / 2
    snap("rest")
    page.mouse.move(first, y)
    page.mouse.down()
    page.wait_for_timeout(185)
    snap("press")
    page.mouse.move((first + last) / 2, y - 4, steps=9)
    page.wait_for_timeout(86)
    snap("mid")
    page.mouse.move(last, y, steps=6)
    page.wait_for_timeout(350)
    snap("join")
    page.mouse.up()
    expect(tabs.last).to_have_attribute("aria-pressed", "true")
    page.wait_for_timeout(600)
    snap("settled")
    page.locator(".lens-search button").click()
    field = page.locator("#quick-search input")
    expect(field).to_be_focused()
    field.fill("ave")
    field.press("Enter")
    expect(tabs.nth(2)).to_have_attribute("aria-pressed", "true")
    expect(tabs.nth(2)).to_be_focused()
    page.locator("#code-tab").click()
    expect(page.locator("#code")).to_be_visible()
    snap("code")
    assert not errors, errors
    page.close()
    print(width, mode, "selection, search, focus, code and scroll bounds OK", flush=True)


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:4521/")
    parser.add_argument("--site", type=Path)
    parser.add_argument("--browser", choices=BROWSERS, default="chrome")
    parser.add_argument("--pictures", type=Path)
    parser.add_argument("--dpr", type=float, default=1)
    parser.add_argument("--widths", type=int, nargs="+", default=list(HEIGHT))
    parser.add_argument("--modes", nargs="+", choices=["dark", "light", "reduced"],
                        default=["dark", "light", "reduced"])
    args = parser.parse_args()
    if args.pictures:
        args.pictures.mkdir(exist_ok=True, parents=True)
    with sync_playwright() as driver:
        browser = launch(driver, args.browser)
        try:
            for w in args.widths:
                for theme in args.modes:
                    exercise(browser, args, w, theme == "light", theme == "reduced")
        finally:
            browser.close()
