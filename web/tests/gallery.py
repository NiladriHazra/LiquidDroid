"""Exercise the light gallery before any of the Rune WebAssembly is needed."""
from argparse import ArgumentParser
from urllib.parse import urlsplit

from playwright.sync_api import sync_playwright
from render_checks import BROWSERS, launch


def check(page, url):
    errors, media = [], []
    page.on("response", lambda r: errors.append((r.status, r.url)) if r.status >= 400 else None)
    page.on("request", lambda r: media.append(urlsplit(r.url).path))
    page.on("pageerror", lambda e: errors.append(str(e)[:200]))
    page.set_default_timeout(15000)
    page.goto(url.split("#")[0], wait_until="domcontentloaded")
    page.wait_for_selector(".home-stage .lens-set [data-liquid-surface=refracted]")
    assert not [p for p in media if p.endswith((".wasm", ".mp4"))]
    assert not page.locator(".window-wall, #scenes").count()
    playable = page.evaluate("""()=>!!document.createElement('video').canPlayType('video/mp4; codecs="avc1.42E01E"')""")
    page.locator('.home-actions a[href="#/components"]').click()
    page.wait_for_selector(".shelf")
    ids = page.locator(".web-card").evaluate_all("items=>items.map(item=>item.dataset.id)")
    catalog = page.evaluate("async()=> (await import('./collection.js')).collection.map(x=>x.id)")
    assert len(ids) == len(set(ids)) == 64 and set(ids) == set(catalog)
    groups = page.locator("[data-category]").all()
    shown = []
    for group in groups[1:]:
        group.click()
        shown.extend(page.locator(".web-card").evaluate_all("items=>items.map(item=>item.dataset.id)"))
    assert sorted(shown) == sorted(catalog)
    groups[0].click()
    field = page.locator(".web-filter input")
    for term, key in [("Glass Surface", "glass-surface"), ("LiquidDock", "dock"), ("delete photo", "alert")]:
        field.fill(term)
        assert page.locator(".web-grid .web-card").evaluate_all("cards=>cards.map(c=>c.dataset.id)") == [key]

    field.fill("no such component")
    page.locator(".empty-shelf button").click()
    assert page.locator(".web-card").count() == 64
    if playable:
        page.locator(".sample-toggle").click()
        page.locator(".web-grid video.playing").first.wait_for()
        field.fill("Color picker")
        page.locator(".web-card[data-id=color] video.playing").wait_for()
        assert page.locator("video").count() == 1
        # Back-to-back preference changes can be coalesced in WebKit. Make
        # sure the browser dispatches the first one before testing the next.
        page.evaluate("""() => {
          const query = matchMedia('(prefers-reduced-motion: reduce)')
          window.motionChanged = false
          query.addEventListener('change', e => { motionChanged = !e.matches }, {once:true})
        }""")
        page.emulate_media(reduced_motion="no-preference")
        page.wait_for_function("()=>motionChanged")
        page.emulate_media(reduced_motion="reduce")
        page.wait_for_function("()=>!document.querySelector('video')")
    for width in (320, 375, 609, 780, 1024, 1360):
        page.set_viewport_size({"width": width, "height": 820})
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth"), width
    page.locator(".page-links a[href='#/tour']").click()
    page.wait_for_selector(".chapters")
    assert page.locator(".chapters .web-card").count() == 32
    links = page.locator('.chapters a[href^="./demo.html#/"]').evaluate_all("els=>els.map(a=>a.hash)")
    assert len(set(links)) == 32
    assert page.locator('.chapters img[src^="./tour-posters/"]').count() == 32
    page.locator(".page-links a[href='#/components']").click()
    page.locator(".shelf .web-filter input").fill('Glass tab bar')
    page.locator(".shelf [data-id=glass-tabs]").click()
    page.wait_for_selector(".lens-set [data-liquid-surface=refracted]")
    assert not page.locator("video, #scenes").count()
    assert page.locator("#settings").is_hidden()

    page.locator("#tune").click()
    tint = page.locator("#tint")
    state = """el=>[el.value,document.querySelector('#tint-hex').textContent,
      document.querySelector('#auto-tint').hidden,el.closest('.dial').classList.contains('automatic')]"""
    auto = ["#1a1a1b", "Auto", True, True]
    assert tint.evaluate(state) == auto
    for width in (320, 390, 844, 1280, 1440, 1920):
        page.set_viewport_size({"width":width, "height":820})
        metrics = page.evaluate("""() => {
          const prefs=document.querySelector('#prefs')
          const optical=document.querySelector('#optical')
          return [prefs.offsetHeight, optical.scrollWidth-optical.clientWidth,
            document.documentElement.scrollWidth-innerWidth]
        }""")
        assert metrics[0] <= 175 and max(metrics[1:]) <= 1, (width, metrics)
        dials = page.locator('[data-knob]:visible')
        positions = "nodes=>nodes.map(el=>[el.dataset.knob,el.offsetLeft,el.offsetTop])"
        automatic = dials.evaluate_all(positions)
        assert len(automatic) > 10
        tint.fill("#e1a607")
        assert tint.evaluate(state) == ["#e1a607", "#e1a607", False, False]
        assert dials.evaluate_all(positions) == automatic
        page.locator("#auto-tint").click()
        assert tint.evaluate(state) == auto
        assert tint.evaluate("el=>document.activeElement===el")
        assert dials.evaluate_all(positions) == automatic
    page.set_viewport_size({"width":1360, "height":820})
    tint.fill("#e1a607")
    page.locator("#defaults").click()
    assert tint.evaluate(state) == auto
    page.locator("#tune").click()

    def example(key):
        page.evaluate("key=>location.hash='/glass-'+key", key)
        page.wait_for_function("key=>document.body.dataset.page==='glass-'+key", arg=key)
        page.wait_for_selector("#playground [data-liquid-surface=refracted]")

    example("surface")
    text = page.get_by_role("textbox", name="Glass text")
    text.fill("LiquidDroid")
    assert text.input_value() == "LiquidDroid"
    for key, label in [("follow", "Follow"), ("like", "Like"), ("bookmark", "Bookmark"),
                       ("shuffle","Shuffle"), ("play","Play")]:
        example(key)
        panel = page.locator("#playground .glass-action")
        assert panel.get_by_role("button").count() == 1
        panel.get_by_role("button", name=label).press("Space")
        assert panel.locator('[aria-pressed=true]').count() == 1
    for key in ("next", "previous"):
        example(key)
        background = page.locator("#playground")
        seen = set()
        for _ in range(4):
            old = background.evaluate("host=>host.style.backgroundImage")
            background.locator(".glass-action button").click()
            page.wait_for_function("old=>document.querySelector('#playground').style.backgroundImage!==old", arg=old)
            current = background.evaluate("host=>host.style.backgroundImage")
            assert "grouped.svg" not in current
            seen.add(current)
        assert len(seen) == 4, (key, seen)
    example("wallpaper")
    wallpaper = page.locator("#glass-bar [aria-live]")
    previous = wallpaper.inner_text()
    page.locator("#glass-bar button").last.click()
    page.wait_for_function("old=>document.querySelector('#glass-bar [aria-live]').innerText!==old",arg=previous)
    assert page.locator("#glass-bar canvas").count()==1
    assert page.locator(".value").inner_text() == wallpaper.inner_text()
    example("tabs")
    assert not page.locator("#playground .glass-action").count()
    page.emulate_media(reduced_motion="no-preference")
    page.evaluate("""async () => {
      // Let the preference change and initial layout settle before the drag.
      for (let i=0;i<5;i++) await new Promise(requestAnimationFrame)
      const rail = document.querySelector('.lens-set [data-liquid-surface] canvas').getContext('2d')
      window.railWrites = []
      window.overlap = () => document.querySelector('.lens-tabs').getBoundingClientRect().right -
        document.querySelector('.lens-search').getBoundingClientRect().left
      window.restGap = -overlap()
      const put = rail.putImageData
      rail.putImageData = function(...args) { window.railWrites.push(args[5] ?? args[0].width); return put.apply(this,args) }
    }""")
    first, last = [page.locator(f"[data-target='{i}']").bounding_box() for i in (0, 3)]
    y = first["y"] + first["height"]/2
    page.mouse.move(first["x"] + first["width"]/2, y)
    page.mouse.down()
    page.mouse.move(last["x"] + last["width"]/2, y, steps=9)
    page.wait_for_function("""() => {
        const thumb = document.querySelector('[data-glass-lens]').getBoundingClientRect()
        return thumb.left + thumb.width/2 > document.querySelector('[data-target="2"]').getBoundingClientRect().right
    }""")
    grouped = page.evaluate('CSS.supports("selector(:has(*))")')
    if grouped:
        page.wait_for_function("() => overlap() > 14")
    page.mouse.up()
    assert page.locator("[data-target='3']").get_attribute("aria-pressed") == "true"
    # Wait for the complete resting gap. At 4px the return from a 12px
    # layout is still moving, even though the two pieces have separated.
    assert page.evaluate("restGap") >= 6
    page.wait_for_function("() => Math.abs(overlap() + restGap) < .1")
    # Only the small joining region around Search needs updates during a
    # terminal gesture. Never repaint the full plate or keep drawing at rest.
    result = page.evaluate("""async () => {
      const frame = () => new Promise(requestAnimationFrame)
      for (let i=0;i<8;i++) await frame()
      const settled = railWrites.length
      for (let i=0;i<6;i++) await frame()
      const width=document.querySelector('.lens-set [data-liquid-surface] canvas').width
      return {settled, count:railWrites.length, full:railWrites.some(w=>w>=width*.5)}
    }""")
    assert result['settled'] == result['count'] and not result['full'], result
    assert result['count'] or not grouped, result
    # The search field belongs to the shared playground. Leaving the bar
    # should release its results and callbacks, even with a query still open.
    for next_control in ("switch", "surface"):
        page.locator(".lens-search button").click()
        search = page.locator("#quick-search input")
        search.fill("lis")
        assert page.locator("#quick-search button").count() == 1
        example(next_control)
        assert page.locator("#quick-search").is_hidden()
        assert page.locator("#quick-search button").count() == 0
        assert search.evaluate("field=>field.oninput===null && field.value===''")
        example("tabs")
    assert not [p for p in media if p.endswith(".wasm")]
    # Open every code link without starting the preview or a Wasm
    # download. The chosen component must have its own working example.
    for key in catalog:
        page.evaluate("id => location.hash = '#/' + id + '/code'", key)
        example_code = page.locator(f'body.source-mode[data-page="{key}"] #code pre code')
        example_code.wait_for()
        source = example_code.inner_text()
        binding = 'surface' if key.startswith('glass-') else 'react'
        assert 'export default function Example' in source and f'liquiddroid-web/{binding}' in source, key
        assert page.locator('#example-file').is_enabled(), key
        assert page.locator('#code-tab').get_attribute('aria-selected') == 'true', key
    assert not [p for p in media if p.endswith(".wasm")]
    # A standalone visit above keeps demo.html links. Inside the landing
    # page, follow a real card out to the parent router and retain the embed.
    address = url.split("#")[0].rstrip("/") + "/host.html"
    page.route(address, lambda route: route.fulfill(content_type="text/html",
        body='<iframe src="./?embed=1#/tour" width="380" height="700"></iframe>'))
    page.goto(address)
    cards = page.frame_locator("iframe").locator(".chapters .web-card")
    cards.first.wait_for()
    links = cards.evaluate_all("nodes=>nodes.map(a=>[a.dataset.id,a.hash,a.target])")
    assert len(links) == 32
    assert all(path == f"#/web/tour/{key}/live" and target == "_parent" for key, path, target in links)
    cards.first.click()
    page.wait_for_url(address + links[0][1])
    assert cards.count() == 32
    child = page.frame_locator("iframe")
    page.evaluate("""() => {
        window.views=[]
        window.addEventListener('message',e=>{
          if(e.source===frames[0] && e.data?.type==='liquiddroid-tab') views.push(e.data.view)
        })
        frames[0].postMessage({type:'liquiddroid-show',id:'dock',view:'code'},location.origin)
    }""")
    child.locator('body.source-mode[data-page=dock] #code pre code').wait_for()
    assert not [p for p in media if p.endswith(".wasm")]
    child.locator('#preview-tab').click()
    child.locator('#scene.ready').wait_for(timeout=60000)
    child.locator('#code-tab').click()
    page.wait_for_function("views.length===2")
    assert page.evaluate("views") == ['preview','code']
    assert page.evaluate("frames[0].location.hash") == '#/dock/code'
    assert not errors, errors
    print("Gallery structure, filters, preview loading and reduced motion passed. Video playback", playable)


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:4521/")
    parser.add_argument("--browser", choices=BROWSERS, default="chrome")
    args = parser.parse_args()
    with sync_playwright() as pw:
        browser = launch(pw, args.browser)
        try:
            check(browser.new_page(viewport={"width": 390, "height": 820}, reduced_motion="reduce"), args.url)
        finally:
            browser.close()
