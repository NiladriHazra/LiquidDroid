"""Send actual pointer and keyboard input, using Rune's semantics for geometry."""
from argparse import ArgumentParser
from playwright.sync_api import sync_playwright, expect
from re import compile, I
from calendar import month_name


def controls(page, url):
    errors = []
    page.on("pageerror", lambda e: errors.append(str(e)[:240]))
    page.set_default_timeout(12000)
    page.goto(url.split("#")[0], wait_until="domcontentloaded")
    # The initial HTML surface loads without Rune. Select a canvas control.
    page.wait_for_selector("#playground [data-glass-lens]")
    page.evaluate("location.hash='/dock'")
    stage = page.locator("#stage")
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

    try:
        tap("tab", "Listen")
        check("Listen")
        tap("tab", "Saved")
        check("Saved")
        select("switch")
        tap("switch", "Spatial audio")
        check("Off")
        tap("switch", "Spatial audio")
        check("On")
        select("stepper")
        tap("button", "Increase")
        check("4 copies")
        select("slider")
        start = point("slider", "Intensity", .62)
        end = point("slider", "Intensity", .22)
        page.mouse.move(*start)
        page.mouse.down()
        page.mouse.move(*end, steps=9)
        page.mouse.up()
        page.wait_for_function("()=>parseInt(document.querySelector('.value').textContent)<40")
        print("OK slider", value.text_content(), flush=True)
        select("color")
        before = value.text_content()
        tap("slider", "Saturation", .45, .65)
        page.wait_for_function("v=>document.querySelector('.value').textContent!==v", arg=before)
        print("OK color", value.text_content(), flush=True)
        tap("slider", "Opacity", .5)
        page.wait_for_function("()=>/^#[a-f0-9]{8}$/i.test(document.querySelector('.value').textContent)")
        alpha = value.text_content()[-2:]
        tap("tab", "^Grid$")
        tap("button", "^#FFFFFF$")
        check("#ffffff" + alpha)
        tap("tab", "^Sliders$")
        tap("slider", "^Red", .3)
        page.wait_for_function("()=>!document.querySelector('.value').textContent.startsWith('#ff')")
        assert value.text_content().endswith(alpha)
        tap("tab", "^Spectrum$")
        point("slider", "Hue")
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
        select("badge")
        tap("button", "Read messages")
        check("On")
        select("button")
        tap("button", "Save changes")
        check("Complete")
        select("search")
        tap("textbox", "Search recordings")
        page.keyboard.type("lake", delay=75)
        check("lake")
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


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--browser", choices=["webkit", "chrome", "chromium"], default="chromium")
    parser.add_argument("--url", default="http://127.0.0.1:4521/")
    args = parser.parse_args()
    with sync_playwright() as pw:
        if args.browser == "webkit":
            browser = pw.webkit.launch()
        elif args.browser == "chrome":
            browser = pw.chromium.launch(channel="chrome")
        else:
            browser = pw.chromium.launch()
        try:
            controls(browser.new_page(viewport={"width": 1330, "height": 955}), args.url)
        finally:
            browser.close()
