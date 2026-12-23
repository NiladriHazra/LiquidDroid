"""Exercise the built or live component site, without touching a real profile or clipboard.

python3 -B site/tests/browser.py [--base https://example.org/path/]
Requires Python Playwright and a Chromium installation with H.264 playback.
"""
import argparse
import re
import statistics
import sys
from pathlib import Path
from urllib.parse import urlsplit

from playwright.sync_api import Error, sync_playwright

DEVICES = {"duo": [620, 460], "fold": [496, 488], "pixel": [293, 564], "phone": [297, 568]}
VIEWPORTS = [(1440, 900), (390, 844)]
CATALOG = Path(__file__).resolve().parents[1] / "catalog.mjs"
# Compare with the checkout even when the server is running an older deployment.
IDS = re.findall(r"^  (?:foundation|control|picker|navigation|overlay|native)\('([\w-]+)'", CATALOG.read_text(), re.M)
DEMO = ".device-stage .display > :is(.ld-demo,.layer-demo,.picker-demo,.scene-demo)"
# Chromium must never get the chance to invoke an OS clipboard API, even on HTTP.
FAKE_CLIPBOARD = """
Object.defineProperty(navigator, 'clipboard', {value: {
  writeText: async text => { window.copiedText = String(text) }
}})
document.execCommand = () => false
"""


def check(condition, message):
    if not condition:
        raise AssertionError(message)


def navigate(page, key):
    """Time a client-side deep link through the first two animation frames following mount."""
    return page.evaluate("""async id => {
        const before = performance.now()
        const hash = '#/components/' + id
        if (location.hash !== hash) {
            const changed = new Promise(resolve => addEventListener('hashchange', resolve, {once: true}))
            location.hash = hash
            await changed
        }
        await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))
        return performance.now() - before
    }""", key)


def sizes(page, width, ident):
    # Keep each demo mounted while exercising all four device sizes in both themes.
    issues = page.evaluate("""async ({devices, demo, id}) => {
      const issues = []
      const query = s => document.querySelector(s)
      const stage = query('.device-stage')
      const picker = query('select[aria-label="Preview device"]')
      const root = document.documentElement
      const active = query('.rail a[aria-current="page"]')
      if (active?.dataset.id !== id || active.textContent !== query('.component-page h1').textContent)
        issues.push('route, title and sidebar disagree')
      if (!query('#usage pre code')?.textContent.trim()) issues.push('missing Kotlin')
      const view = query(demo)
      if (!view || !view.childElementCount) return [...issues, 'no mounted demo']
      if (view.dataset.scene && view.dataset.scene !== id) issues.push('wrong native scene')
      for (const [name,[w,h]] of Object.entries(devices)) {
        picker.value = name
        picker.dispatchEvent(new Event('change', {bubbles:true}))
        const frame = query('.fixture')
        // A reduced-motion resize still has a 0.01 ms CSS transition. Give the
        // layout pass and ResizeObserver a chance to commit the requested size.
        for (let i=0; i<6 && (frame.offsetWidth !== w || frame.offsetHeight !== h); i++)
          await new Promise(resolve => requestAnimationFrame(resolve))
        for (const theme of ['light','dark']) {
          if (root.dataset.theme !== theme) query('#theme').click()
          await new Promise(resolve => requestAnimationFrame(resolve))
          const label = name + '/' + theme + ' '
          const display = query('.display')
          if (root.dataset.theme !== theme || stage.dataset.device !== name ||
              frame.offsetWidth !== w || frame.offsetHeight !== h)
            issues.push(label + 'settings became ' + [root.dataset.theme, stage.dataset.device, frame.offsetWidth, frame.offsetHeight])
          if (stage.classList.contains('unfolding') || query('.device-body').inert)
            issues.push(label + 'motion or input lock despite reduced motion')
          if (root.scrollWidth > root.clientWidth + 1) issues.push(label + 'window overflow ' + (root.scrollWidth-root.clientWidth))
          if (display.scrollWidth > display.clientWidth + 1)
            issues.push(label + 'demo overflow ' + (display.scrollWidth-display.clientWidth))
          if (view !== query(demo) || !view.checkVisibility({visibilityProperty:true,opacityProperty:true}) ||
              !view.offsetWidth || !view.offsetHeight) issues.push(label + 'hidden or remounted demo')
        }
      }
      return issues
    }""", {"devices": DEVICES, "demo": DEMO, "id": ident})
    return [f"{width}px {ident} {problem}" for problem in issues]


def dock(page):
    # Sample the lens, not the newly selected icon. Text may change in the first frame.
    target = page.locator(".ld-dock")
    buttons = target.locator("button")
    check(buttons.count() == 4, "missing dock buttons")
    target.scroll_into_view_if_needed()
    target.evaluate("""el => {
      window.travel = []
      const sample = () => {
        const css = getComputedStyle(el, '::before')
        window.travel.push(new DOMMatrixReadOnly(css.transform).m41 / parseFloat(css.width))
        if (window.travel.at(-1) < 2.99 && window.travel.length < 90) requestAnimationFrame(sample)
      }
      sample()
    }""")
    buttons.last.click()
    page.wait_for_function("() => window.travel.at(-1) >= 2.99")
    check(page.locator(".ld-destination").inner_text() == "Settings", "dock missed far end")
    samples = page.evaluate("window.travel")
    check(any(.05 < x < 2.95 for x in samples), f"dock skipped from first to last in {len(samples)} frames")
    # Exercise real pointer capture and a keyboard wrap in the other direction.
    last, first = buttons.last.bounding_box(), buttons.first.bounding_box()
    y = last["y"] + last["height"] / 2
    page.mouse.move(last["x"] + last["width"] / 2, y)
    page.mouse.down()
    page.mouse.move(first["x"] + first["width"] / 2, y, steps=12)
    page.mouse.up()
    check(buttons.first.get_attribute("aria-pressed") == "true", "dock drag did not return Home")
    buttons.first.press("ArrowLeft")
    check(buttons.last.get_attribute("aria-pressed") == "true", "dock keyboard wrap failed")
    print(f"Dock first to last crossed {sum(.05 < x < 2.95 for x in samples)} intermediate frames")


def interactions(page):
    page.keyboard.press("Control+k")
    finder = page.locator("#finder input")
    finder.fill("LiquidCalendar")
    page.keyboard.press("ArrowDown")
    check(page.locator("#finder a:focus").get_attribute("data-id") == "calendar", "symbol search ranked wrong")
    page.keyboard.press("Escape")
    page.locator("#finder").wait_for(state="hidden")
    # Slash belongs to the focused text field. Try the shortcut outside the filter.
    page.locator("#find").focus()
    page.keyboard.press("/")
    finder.fill("LiquidSwitch")
    page.keyboard.press("Enter")
    page.locator('.rail [data-id="switch"][aria-current="page"]').wait_for()
    toggle = page.locator('.display [role="switch"]')
    before = toggle.get_attribute("aria-checked")
    toggle.click()
    check(before != toggle.get_attribute("aria-checked"), "switch click had no effect")
    page.locator('[data-action="expand"]').click()
    page.locator("dialog.expanded .display").wait_for()
    page.keyboard.press("Escape")
    page.locator("dialog.expanded").wait_for(state="detached")
    check(before != toggle.get_attribute("aria-checked"), "larger preview lost the switch state")
    page.locator('[data-action="reset"]').click()
    check(before == toggle.get_attribute("aria-checked"), "reset did not restore switch")
    page.locator('.rail a[data-id="dock"]').drag_to(page.locator(".device-stage"))
    page.locator('.rail [data-id="dock"][aria-current="page"]').wait_for()
    dock(page)
    example = page.locator("#usage pre code").first.text_content()
    page.locator('[data-action="copy"]').click()
    page.wait_for_function("example => window.copiedText === example", arg=example)
    page.locator('[data-action="prompt"]').click()
    page.wait_for_function("example => window.copiedText.includes(example) && window.copiedText.length > example.length", arg=example)
    page.locator('[data-action="link"]').click()
    page.wait_for_function("() => window.copiedText === location.href")


def play(page, key):
    page.locator('[data-action="recording"]').click()
    page.wait_for_function("""id => {
      const v = document.querySelector('#film[open] video')
      if (v?.error) throw Error(v.error.message)
      return v && new URL(v.currentSrc || location.href).pathname.endsWith('/clips/' + id + '.mp4')
        && v.videoWidth && v.videoHeight && v.duration > 0 && !v.paused && v.currentTime > .06
    }""", arg=key)
    page.keyboard.press("Escape")
    page.wait_for_function("""() => {
      const v = document.querySelector('#film video')
      return !v.closest('dialog').open && v.paused && !v.hasAttribute('src')
    }""")


def run(context, base):
    errors, films, timings = set(), set(), []
    target = urlsplit(base)
    allow_video = False

    def guard(route):
        url = urlsplit(route.request.url)
        if (url.scheme, url.netloc) != (target.scheme, target.netloc) or not url.path.startswith(target.path):
            errors.add(f"Unexpected request to {url.hostname}")
            return route.abort()
        if url.path.endswith(".mp4"):
            if not allow_video:
                errors.add(f"Unrequested recording {url.path}")
            films.add(Path(url.path).stem)
        # Don't follow redirects to a different site, even for embedded media.
        response = route.fetch(max_redirects=0, timeout=15000)
        try:
            if response.status >= 300:
                errors.add(f"HTTP {response.status} {url.path}")
                route.abort()
            else:
                route.fulfill(response=response)
        finally:
            response.dispose()

    context.route("**/*", guard)
    context.add_init_script(FAKE_CLIPBOARD)
    page = context.new_page()
    page.set_default_timeout(6000)
    page.on("pageerror", lambda exc: errors.add(f"Uncaught {exc}"))
    page.on("console", lambda msg: errors.add(msg.text) if msg.type == "error" else None)
    page.goto(base, wait_until="load", timeout=20000)
    page.wait_for_function("s => document.querySelector(s)?.childElementCount", arg=".device-stage .display")
    initial = page.evaluate("performance.getEntriesByType('navigation')[0].loadEventEnd")
    print(f"Initial load event {initial:.1f} ms in isolated Chromium, {len(IDS)} components")
    listings = page.locator(".index-grid [data-id]").evaluate_all("links => links.map(a=>a.dataset.id)")
    check(set(listings) == set(IDS) and len(listings) == len(IDS), "catalog and home directory disagree")
    page.locator(".directory input").fill("LiquidVolumeSlider")
    check(page.locator(".index-grid [data-id]").first.get_attribute("data-id") == "volume-slider", "index filter failed")
    page.locator(".directory input").fill("")
    interactions(page)

    page.emulate_media(reduced_motion="reduce")
    # Exercise a fresh entry URL and a restored device preference.
    page.goto(base + "#/components/dock")
    page.reload(wait_until="load")
    page.locator('.device-stage[data-device="duo"]').wait_for()
    page.locator('[data-action="replay"]').click()
    check(page.locator(".device-stage.unfolding").count() == 0, "replay ignored reduced motion")
    for width, height in VIEWPORTS:
        page.set_viewport_size({"width": width, "height": height})
        if width <= 840:
            menu = page.locator("#menu")
            menu.click()
            check(menu.get_attribute("aria-expanded") == "true", "mobile menu failed to open")
            page.keyboard.press("Escape")
            check(menu.get_attribute("aria-expanded") == "false", "Escape did not dismiss mobile menu")
        for key in IDS:
            timings.append(navigate(page, key))
            errors.update(sizes(page, width, key))
        print(f"{width} × {height}: {len(IDS) * len(DEVICES) * 2} preview checks, {len(errors)} issues", flush=True)

    check(not films, f"Premature recording requests: {sorted(films)}")
    check(page.evaluate("""() => document.createElement('video').canPlayType('video/mp4; codecs="avc1.42E01E"')"""),
          "Chromium must support H.264 for the Android recordings")
    if errors:
        print("Layout/console diagnostics:", *sorted(errors)[:12], sep="\n", flush=True)
    allow_video = True
    for key in IDS:
        navigate(page, key)
        try:
            play(page, key)
        except Error as exc:
            errors.add(f"{key} recording: {str(exc).splitlines()[0]}")
            page.keyboard.press("Escape")
    if films != set(IDS):
        errors.add(f"Recording mismatch: {sorted(films ^ set(IDS))}")
    print(f"{len(films)} Android clips requested on demand")
    print(f"Hash navigation through two animation frames, {len(timings)} samples, "
          f"median {statistics.median(timings):.1f} ms, p95 {statistics.quantiles(timings,n=20)[18]:.1f} ms")
    if errors:
        raise AssertionError(f"{len(errors)} issues\n" + "\n".join(sorted(errors)[:20]))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", default="http://127.0.0.1:4397/", help="site root, including a subpath if needed")
    parser.add_argument("--channel", choices=["chrome", "chromium"], default="chrome", help="use a fresh headless profile")
    opts = parser.parse_args()
    target = urlsplit(opts.base)
    if (target.scheme not in ("http", "https") or not target.hostname or target.username is not None or
            target.query or target.fragment or not re.fullmatch(r"[A-Za-z0-9.:-]+", target.hostname)):
        parser.error("--base must be an HTTP(S) site root without credentials, query or fragment")
    check(len(IDS) == len(set(IDS)) == 51, "expected 51 unique examples in catalog.mjs")
    with sync_playwright() as playwright:
        # launch() creates a disposable profile. Never attach to a user's running browser.
        with playwright.chromium.launch(
            headless=True, channel=opts.channel,
            args=["--disable-background-networking", "--disable-component-update",
                  "--no-first-run", "--disable-default-apps",
                  f"--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE {target.hostname}"],
        ) as browser:
            with browser.new_context(
                viewport={"width": VIEWPORTS[0][0], "height": VIEWPORTS[0][1]},
                service_workers="block", color_scheme="light",
            ) as context:
                run(context, opts.base.rstrip("/") + "/")
    print("All website checks passed.")


if __name__ == "__main__":
    try:
        main()
    except (Error, AssertionError) as exc:
        sys.exit(f"Browser check failed: {exc}")
