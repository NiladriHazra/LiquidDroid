"""Compile and exercise unedited snippets in a separate Vite production app.

Use the isolated dependencies described in tests/react.py plus vite@7 and Python Pillow.
    npm install --prefix build/react-check --no-audit --no-fund vite@7
    python3 tests/snippets.py --browser chrome
    python3 tests/snippets.py --browser webkit
"""
import argparse
import io
import json
import subprocess
import tempfile
import threading
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from playwright.sync_api import sync_playwright
from PIL import Image

WEB = Path(__file__).resolve().parents[1]


class Quiet(SimpleHTTPRequestHandler):
    def log_message(self, *_):
        pass


def build_client(work):
    tools = work.parent / "node_modules/.bin"
    archive = WEB / "build/site/liquiddroid-web.tgz"
    if archive.exists():
        (work / "package.json").write_text('{"name":"snippet-check","private":true,"type":"module"}')
        subprocess.run(["npm", "install", "--offline", "--ignore-scripts", "--no-fund",
                        "--no-audit", "--no-package-lock", str(archive)], cwd=work, check=True)
    else:
        package = work / "node_modules/liquiddroid-web"
        package.parent.mkdir()
        package.symlink_to(WEB / "build/site/liquiddroid", target_is_directory=True)
    emitted = subprocess.check_output(["node", "--input-type=module", "-e", """
      import { examples } from './tests/snippets-fixture.mjs'
      console.log(JSON.stringify(examples.map(({item, jsx}) => [item.id, jsx])))
    """], cwd=WEB)
    cases = dict(json.loads(emitted))
    assert len(cases) == 52
    for name, jsx in cases.items():
        (work / f"{name}.tsx").write_text(jsx)
    # Use the actual text in both parsers. TypeScript alone can accept type
    # annotations or other syntax that a JavaScript project would reject.
    subprocess.run([tools / "tsc", "--noEmit", "--strict", "--moduleResolution", "bundler",
                    "--module", "esnext", "--target", "es2022", "--jsx", "react-jsx",
                    "--preserveSymlinks", "--skipLibCheck", "--types", "vite/client",
                    *(f"{name}.tsx" for name in cases)], cwd=work, check=True)
    for name in cases:
        (work / f"{name}.tsx").rename(work / f"{name}.jsx")
    (work / "index.html").write_text("""<!doctype html><meta charset="utf-8"><link rel="icon" href="data:,">
      <main style="width:380px;margin:auto"></main><script type="module" src="./entry.jsx"></script>""")
    (work / "entry.jsx").write_text("""
      import { createRoot } from 'react-dom/client'
      const root = createRoot(document.querySelector('main'))
      const modules = import.meta.glob(['./*.jsx','!./entry.jsx'], {eager: true, import: 'default'})
      window.show = id => {
        const Example = modules['./' + id + '.jsx']
        root.render(<Example/>)
      }
      window.finish = () => root.unmount()
      window.show('glass-surface')
    """)
    (work / "vite.config.mjs").write_text("""
      export default {
        base: '/preview/',
        resolve: { preserveSymlinks: true },
        esbuild: { jsx: 'automatic' },
        build: { outDir: 'served/preview', reportCompressedSize: false }
      }
    """)
    subprocess.run([tools / "vite", "build", "--logLevel", "error"], cwd=work, check=True)
    return list(cases)


def exercise(page, address, names):
    logs, failures, requests = [], [], []
    page.on("pageerror", lambda error: failures.append(str(error)[:280]))
    page.on("console", lambda message: (failures if message.type == 'error' else logs).append(message.text[:280]))
    page.on("request", lambda request: requests.append(request.url))
    page.on("response", lambda response: failures.append(response.url) if response.status >= 400 else None)
    page.set_default_timeout(30000)
    page.goto(address)
    wait, js = page.wait_for_function, page.evaluate

    def surface(label):
        wait("""label => document.querySelector('[aria-live=polite]')?.textContent === label &&
               !!document.querySelector('[data-liquid-surface=refracted]')""", arg=label)

    surface("Lagoon")
    page.get_by_role("button", name="Next wallpaper").click()
    surface("Pearl")
    page.get_by_role("button", name="Previous wallpaper").press("Space")
    surface("Lagoon")
    assert not any(url.endswith(".wasm") for url in requests)

    def show(name):
        js("id => show(id)", name)
        wait("""() => {
            const el = document.querySelector('[data-rune-a11y]')
            return !!el && el !== window.previous && !!(el.innerText.trim() || el.querySelector('[aria-label]'))
        }""", timeout=60000)
        js("window.previous = document.querySelector('[data-rune-a11y]'); void 0")
        assert page.locator("[data-rune-a11y]").count() == 1, name
        assert not failures, (name, failures)

    def control(role, name):
        return page.locator("[data-rune-a11y]").get_by_role(role, name=name).first

    def click(role, name, x=.5, y=.5):
        rect = control(role, name).bounding_box()
        assert rect and rect['width'] and rect['height'], (role, name)
        page.mouse.click(rect["x"] + rect["width"] * x, rect["y"] + rect["height"] * y)

    def selected_tab():
        # The light theme uses a blue active glyph and dark neutral inactive
        # glyphs. Test the visible canvas independently of the Rune mirror.
        main = page.locator("main")
        origin = main.bounding_box()
        image = Image.open(io.BytesIO(main.screenshot())).convert("RGB")
        scores = []
        for name in ("Explore", "Listen", "Saved", "Library"):
            rect = control("tab", name).bounding_box()
            x = rect['x'] - origin['x'] + rect['width']/2
            y = rect['y'] - origin['y']
            glyph = image.crop((x-14, y+3, x+14, y+32))
            scores.append(sum(1 for r,g,b in glyph.getdata() if r < 30 and 45 < g < 110 and b > 125))
        assert max(scores) > 0, scores
        return scores.index(max(scores))

    def selection(count, active):
        # Exactly one accessible tab must track the same selected item. Others
        # must be explicitly false rather than silently losing the attribute.
        wait("""([count, active]) => {
          const tabs = Array.from(previous.querySelectorAll('[role=tab]'))
          return tabs.length === count &&
            tabs.every((el, i) => el.getAttribute('aria-selected') === String(i === active))
        }""", arg=[count, active], timeout=6000)

    show("switch")
    assert control("switch", "Spatial audio").get_attribute("aria-checked") == "true"
    click("switch", "Spatial audio")
    wait("() => previous.querySelector('[role=switch]').getAttribute('aria-checked') === 'false'")
    click("switch", "Spatial audio")
    wait("() => previous.querySelector('[role=switch]').getAttribute('aria-checked') === 'true'")

    show("dock")
    selection(4, 0)
    initial = selected_tab()
    click("tab", "Listen")
    selection(4, 1)
    js("() => new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(()=>resolve())))")
    assert initial == 0 and selected_tab() == 1

    tabs = {
        "segments": (3, "Week"),
        "page-control": (4, "Page 2 of 4"),
        "tab-host": (4, "Listen"),
        "scaffold": (4, "Listen"),
    }
    for name, (count, label) in tabs.items():
        show(name)
        selection(count, 0)
        click("tab", label)
        selection(count, 1)

    show("color")
    saturation = control("slider", "Saturation")
    before = saturation.get_attribute("aria-valuenow")
    click("slider", "Saturation", .38, .6)
    wait("""value => {
        const current = previous.querySelector('[aria-label^="Saturation"]')?.getAttribute('aria-valuenow')
        return current && current !== value
    }""",
         arg=before)
    assert 25 < int(saturation.get_attribute("aria-valuenow")) < 55

    show("button")
    click("button", "Save changes")
    page.locator("[data-rune-a11y]").get_by_role("button", name="Saved", exact=False).wait_for(state="attached")
    assert "busy" in logs and "complete" in logs, logs[-6:]
    seen = {"glass-surface", "switch", "color", "dock", "button", *tabs}
    for name in names:
        if name not in seen:
            show(name)
    js("finish()")
    wait("() => !document.querySelector('[data-rune-a11y],canvas,[data-liquid-surface]')")
    assert len([url for url in requests if url.endswith(".wasm")]) == 1
    assert not failures, failures
    print("Passed 52 unedited React snippets, strict TSX, production bundle, live controls, "
          "wallpaper navigation, switch, dock, accessible tab selection, color picker, "
          "button callback and one Wasm request.")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--browser", choices=("chrome", "webkit"), default="chrome")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(dir=WEB / "build/react-check") as folder:
        work = Path(folder)
        names = build_client(work)
        handler = partial(Quiet, directory=str(work / "served"))
        with ThreadingHTTPServer(("127.0.0.1", 0), handler) as server, sync_playwright() as pw:
            threading.Thread(target=server.serve_forever, daemon=True).start()
            browser = pw.webkit.launch() if args.browser == "webkit" else pw.chromium.launch(channel="chrome")
            page = browser.new_page()
            try:
                exercise(page, f"http://127.0.0.1:{server.server_port}/preview/", names)
            except Exception:
                print(page.evaluate("""() => [document.querySelector('main canvas')?.getAttribute('aria-label'),
                      document.querySelector('main')?.innerText.slice(0,120),
                      document.querySelector('[data-rune-a11y] [aria-selected=true]')?.outerHTML.slice(0,280)]"""))
                raise
            finally:
                browser.close()
                server.shutdown()


if __name__ == "__main__":
    main()
