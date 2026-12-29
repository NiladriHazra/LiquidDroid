"""Compile and exercise unedited snippets in a separate Vite production app.

Use the isolated dependencies described in tests/react.py plus vite@7.
    npm install --prefix build/react-check --no-audit --no-fund vite@7
    python3 tests/snippets.py --browser chrome
    python3 tests/snippets.py --browser webkit
"""
import argparse
import json
import subprocess
import tempfile
import threading
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from playwright.sync_api import sync_playwright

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
    # TypeScript's automatic JSX runtime matches the React 18+ import style.
    # No prepended imports, example edits, helper wrappers or generated stubs.
    subprocess.run([tools / "tsc", "--noEmit", "--strict", "--moduleResolution", "bundler",
                    "--module", "esnext", "--target", "es2022", "--jsx", "react-jsx",
                    "--preserveSymlinks", "--skipLibCheck", "--types", "vite/client",
                    *(f"{name}.tsx" for name in cases)], cwd=work, check=True)
    (work / "index.html").write_text("""<!doctype html><meta charset="utf-8"><link rel="icon" href="data:,">
      <main style="width:380px;margin:auto"></main><script type="module" src="./entry.jsx"></script>""")
    (work / "entry.jsx").write_text("""
      import { createRoot } from 'react-dom/client'
      const root = createRoot(document.querySelector('main'))
      const modules = import.meta.glob('./*.tsx', {eager: true, import: 'default'})
      window.show = id => {
        const Example = modules['./' + id + '.tsx']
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
        return page.locator("[data-rune-a11y]").get_by_role(role, name=name, exact=True).first

    def click(role, name, x=.5, y=.5):
        rect = control(role, name).bounding_box()
        assert rect and rect['width'] and rect['height'], (role, name)
        page.mouse.click(rect["x"] + rect["width"] * x, rect["y"] + rect["height"] * y)

    show("switch")
    assert control("switch", "Switch").get_attribute("aria-checked") == "true"
    click("switch", "Switch")
    wait("() => previous.querySelector('[role=switch]').getAttribute('aria-checked') === 'false'")
    click("switch", "Switch")
    wait("() => previous.querySelector('[role=switch]').getAttribute('aria-checked') === 'true'")

    show("dock")
    print(js("Array.from(previous.querySelectorAll('[role=tab]'),el => [el.textContent,el.getAttributeNames().filter(n=>n.startsWith('aria')).map(n=>n+' '+el.getAttribute(n))])"))
    click("tab", "Listen")
    js("() => new Promise(resolve=>setTimeout(resolve,450))")
    print(js("Array.from(previous.querySelectorAll('[role=tab]'),el => [el.textContent,el.getAttributeNames().filter(n=>n.startsWith('aria')).map(n=>n+' '+el.getAttribute(n))])"))

    show("color")
    saturation = control("slider", "Saturation")
    before = saturation.get_attribute("aria-valuenow")
    print(before, saturation.evaluate("el => el.outerHTML.slice(0,250)"))
    click("slider", "Saturation", .38, .6)
    wait("""value => previous.querySelector('[aria-label="Saturation"]')?.getAttribute('aria-valuenow') !== value""",
         arg=before)
    assert saturation.get_attribute("aria-valuenow") != before

    show("button")
    click("button", "Button")
    page.locator("[data-rune-a11y]").get_by_role("button", name="Saved", exact=False).wait_for(state="attached")
    assert "busy" in logs and "complete" in logs, logs[-6:]
    seen = {"glass-surface", "switch", "color", "dock", "button"}
    for name in names:
        if name not in seen:
            show(name)
    js("finish()")
    wait("() => !document.querySelector('[data-rune-a11y],canvas,[data-liquid-surface]')")
    assert len([url for url in requests if url.endswith(".wasm")]) == 1
    assert not failures, failures
    print("Passed 52 unedited React snippets, strict TSX, production bundle, live controls, "
          "wallpaper navigation, switch, dock, color picker, button callback and one Wasm request.")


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
