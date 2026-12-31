"""Browser launch options and renderer errors missed by frame counts."""

BROWSERS = ("chrome", "chromium", "firefox", "webkit")


def launch(driver, browser):
    if browser == "chrome":
        return driver.chromium.launch(channel="chrome")
    return getattr(driver, browser).launch()


def watch_renderer(page):
    errors = []

    def check(message):
        if message.type != "error" or len(errors) >= 5:
            return
        if any(name in message.text for name in ("rune: GPU error", "GPUValidationError", "Invalid ShaderModule")):
            errors.append(message.text[:480])

    page.on("console", check)
    page.on("pageerror", lambda error: errors.append(str(error)[:240]))
    return errors
