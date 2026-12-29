"""Exercise the built site. Start serve.py first. Screenshots stay local."""
from argparse import ArgumentParser
from pathlib import Path
from playwright.sync_api import sync_playwright


def exercise(page, url, pictures):
    page.set_default_timeout(30000)
    errors = []
    page.on("pageerror", lambda error: errors.append(str(error)[:200]))
    page.on("response", lambda r: errors.append(f"{r.status} {r.url}") if r.status >= 400 else None)
    page.goto(url.split("#")[0], wait_until="domcontentloaded")
    # The initial HTML surface loads without Rune. Select a canvas control.
    page.wait_for_selector("#playground [data-glass-lens]")
    page.evaluate("location.hash='/dock'")
    page.wait_for_selector("#scene.ready", timeout=70000)
    stage = page.locator("#stage")
    page.locator("#scene").evaluate("c=>window.testCanvas=c")
    gallery = page.evaluate("async()=> (await import('./catalog.js')).catalog.map(({id,name})=>({id,name}))")
    assert len(gallery) == 51
    if pictures:
        pictures.mkdir(parents=True, exist_ok=True)
    for example in gallery:
        key = example["id"]
        page.evaluate("id=>location.hash='/'+id", key)
        page.wait_for_function("""name=>document.querySelector('h1').textContent===name &&
          document.querySelector('#scene').getAttribute('aria-label')==='Live '+name &&
          !!document.querySelector('.value').textContent.trim()""", arg=example["name"])
        page.evaluate("()=>new Promise(done=>requestAnimationFrame(()=>requestAnimationFrame(()=>done(true))))")
        value = page.locator(".value").text_content().strip()
        assert value and "undefined" not in value and "NaN" not in value, (key, value)
        metrics = page.evaluate("""()=>({
          same:window.testCanvas===document.querySelector('#scene'),
          live:document.querySelectorAll('#scene.ready').length,
          overflow:document.documentElement.scrollWidth-window.innerWidth,
          selected:document.querySelector('nav a[aria-current=page]').hash,
          readable:document.querySelector('#stage').innerText.trim().slice(0,38)
        })""")
        assert metrics["same"] and metrics["live"] == 1 and metrics["overflow"] < 2, (key, metrics)
        assert metrics["selected"] == "#/" + key, (key, metrics)
        assert not errors, (key, errors)
        if pictures:
            stage.screenshot(path=pictures / f"{key}.png", animations="disabled")
        print(key, value[:50], metrics["readable"].replace("\n", " "), flush=True)

    page.locator("#code-tab").click()
    page.locator("[data-lang=rust]").click()
    page.wait_for_function("()=>document.querySelector('#context').textContent.includes('lists.rs')")
    assert '"unavailable"' in page.locator("pre code").text_content()
    page.locator("[data-lang=compose]").click()
    assert page.locator("pre code").text_content().strip()
    page.locator("[data-lang=web]").click()
    assert "component: 'unavailable'" in page.locator("pre code").text_content()
    page.locator("#preview-tab").click()
    page.locator("#next").click()
    page.wait_for_url("**/#/app")
    page.locator("#prev").click()
    page.wait_for_url("**/#/unavailable")
    page.locator("#theme").click()
    assert page.locator("[data-appearance=light]").get_attribute("aria-pressed") == "true"
    page.locator("#expand").click()
    assert stage.get_attribute("aria-modal") == "true"
    page.keyboard.press("Escape")
    assert not stage.get_attribute("aria-modal")
    page.emulate_media(reduced_motion="reduce")
    page.wait_for_selector("#motion:checked:disabled", state="attached")
    assert page.locator("#run").is_disabled()
    page.emulate_media(reduced_motion="no-preference")
    page.wait_for_selector("#motion:enabled:not(:checked)", state="attached")
    page.keyboard.press("/")
    page.locator("#search").fill("calendar")
    page.locator("nav a[href='#/calendar']").click()
    page.wait_for_url("**/#/calendar")
    page.locator("#scene.ready").wait_for()
    assert not errors, errors
    print("51 previews, code, theme, resize, reduced motion, search passed", page.locator("#engine").text_content())


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:4521/")
    parser.add_argument("--browser", choices=("chrome", "chromium", "webkit"), default="chromium")
    parser.add_argument("--width", type=int, default=1360)
    parser.add_argument("--pictures", type=Path)
    options = parser.parse_args()
    with sync_playwright() as p:
        if options.browser == "webkit":
            browser = p.webkit.launch()
        elif options.browser == "chrome":
            browser = p.chromium.launch(channel="chrome")
        else:
            browser = p.chromium.launch()
        try:
            exercise(browser.new_page(viewport={"width": options.width, "height": 920}), options.url, options.pictures)
        finally:
            browser.close()
