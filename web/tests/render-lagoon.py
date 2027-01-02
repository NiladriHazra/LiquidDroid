"""Render the tour's cached Lagoon from the package SVG. Run from web/."""
import base64
import subprocess
from pathlib import Path

from playwright.sync_api import sync_playwright


def render():
    art = Path('static/lagoon.svg').read_bytes()
    with sync_playwright() as pw, pw.chromium.launch() as browser:
        print('Chromium', browser.version)
        data = browser.new_page().evaluate("""async svg => {
            const image = new Image()
            image.src = 'data:image/svg+xml;base64,' + svg
            await image.decode()
            const canvas = document.createElement('canvas')
            canvas.width = image.naturalWidth
            canvas.height = image.naturalHeight
            canvas.getContext('2d').drawImage(image, 0, 0)
            return canvas.toDataURL().split(',')[1]
        }""", base64.b64encode(art).decode())
    Path('build').mkdir(exist_ok=True)
    png = Path('build/lagoon.png')
    png.write_bytes(base64.b64decode(data))
    subprocess.run(['cwebp', '-m', '6', '-q', '96', str(png), '-o', 'site/lagoon.webp'],
                   check=True)


if __name__ == '__main__':
    render()
