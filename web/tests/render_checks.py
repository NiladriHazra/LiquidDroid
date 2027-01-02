"""Browser launch options and renderer errors missed by frame counts."""

import os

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
