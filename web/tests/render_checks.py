"""Browser launch options and renderer errors missed by frame counts."""

import os
from datetime import datetime, timedelta, timezone

BROWSERS = ("chrome", "chromium", "firefox", "webkit")


def launch(driver, browser):
    # Exercise the actual WebGPU entry point on a runner without a GPU.
    # Keep normal CI browser defaults untouched. This is software Vulkan,
    # so never mix its timings with hardware measurements.
    if browser in ("chrome", "chromium") and os.environ.get("LIQUIDDROID_WEBGPU") == "swiftshader":
        return driver.chromium.launch(channel=browser, args=[
            "--enable-unsafe-webgpu", "--use-angle=swiftshader",
            "--enable-unsafe-swiftshader", "--enable-features=Vulkan", "--use-vulkan=swiftshader",
        ])
    if browser == "chrome":
        return driver.chromium.launch(channel="chrome")
    return getattr(driver, browser).launch()


def watch_renderer(page):
    errors = []

    def check(message):
        if message.type != "error" or len(errors) >= 5:
            return
        if any(name in message.text for name in ("rune: GPU error", "GPUValidationError", "Invalid ShaderModule",
                                                       "WebGPU adapter unavailable", "swapchain probe failed")):
            errors.append(message.text[:480])

    page.on("console", check)
    page.on("pageerror", lambda error: errors.append(str(error)[:240]))
    return errors


def virtual_clock(page, address):
    now = datetime(2026, 12, 29, 12, tzinfo=timezone.utc)
    page.clock.install(time=now)
    page.goto(address)
    page.clock.pause_at(now + timedelta(minutes=5))
    # Map Playwright's large virtual timer IDs into the signed WebIDL range
    # used by requestAnimationFrame in the Wasm bindings.
    page.evaluate("""() => {
        let serial = 0
        for (const [start,end] of [['requestAnimationFrame','cancelAnimationFrame'],['setTimeout','clearTimeout']]) {
            const set = window[start].bind(window), clear = window[end].bind(window)
            const handles = new Map()
            window[start] = (callback,...args) => {
                const id = ++serial
                handles.set(id,set((...params) => { handles.delete(id); callback(...params) },...args))
                return id
            }
            window[end] = id => {
                if (handles.has(id)) { clear(handles.get(id)); handles.delete(id) }
            }
        }
    }""")
