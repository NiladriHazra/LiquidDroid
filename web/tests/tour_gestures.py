"""Replay real controls on the 420 × 910 Web app tour screens."""
import math

# Poster ticks are expressed at 30 Hz. Prefer a view of an open menu and a
# running timer. The recording itself always starts at its first frame.
POSTER = {"layers": 30, "menus": 30, "reactions": 30, "timer": 46,
          "photos": 27, "morph": 24, "find": 32, "materials-day": 0,
          "materials-night": 29, "index": 42, "indicators": 38, "controls": 14}


def gestures(page, key):
    commands = []

    def click(x, y, at=6, hold=5):
        commands.extend([(at - 1, lambda: page.mouse.move(x, y)),
                         (at, page.mouse.down), (at + hold, page.mouse.up)])

    def drag(x, y, end_x, end_y, at=6, length=25):
        commands.extend([(at - 1, lambda: page.mouse.move(x, y)), (at, page.mouse.down)])
        for i in range(1, 2 * length + 1):
            k = .5 - .5 * math.cos(math.pi * i / (2 * length))
            commands.append((at + i / 2, lambda t=k: page.mouse.move(
                x + (end_x - x) * t, y + (end_y - y) * t)))
        commands.append((at + length + 1, page.mouse.up))

    def type_in(query, start):
        for i, letter in enumerate(query):
            commands.append((start + 4*i, lambda char=letter: page.keyboard.type(char)))

    def scroll(delta):
        commands.append((2, lambda: page.mouse.move(226, 361)))
        for i in range(51):
            commands.append((i+6, lambda: page.mouse.wheel(0, delta)))

    if key in ("materials", "controls"):
        click(86, 502, 5)
        click(202, 395, 24)
        click(343, 459, 43)
        # Size changes move the footer. Aim at the final rendered button.
        def favorite():
            rect = page.locator('[data-click=favorite]').bounding_box()
            page.mouse.move(rect['x'] + rect['width']/2, rect['y'] + rect['height']/2)
        commands.extend([(58, favorite), (59, page.mouse.down), (64, page.mouse.up)])
    elif key == "surfaces":
        click(180, 708, 6)
        click(74, 708, 30)
        click(294, 708, 54)
    elif key == "materials-day":
        scroll(3)
        click(380, 754, 62)
    elif key == "materials-night":
        click(220, 536)
        click(318, 343, 31)
        click(215, 536, 49)
    elif key == "light-shift":
        drag(210, 453, 280, 219)
        drag(280, 219, 145, 694, 35, 35)
    elif key == "colors":
        click(91, 319)
        click(252, 552, 18)
        click(210, 319, 31)
        drag(139, 501, 267, 449, 45, 21)
    elif key == "spectrum":
        drag(123, 450, 277, 532, 5, 27)
        drag(290, 729, 174, 729, 39, 17)
        click(355, 821, 64)
    elif key == "date-time":
        click(244, 475)
        drag(210, 668, 210, 582, 17, 23)
        click(206, 218, 47)
        click(81, 218, 62)
    elif key == "timer":
        click(351, 588, 3, 2)
        click(351, 588, 51, 2)
        click(63, 588, 65, 3)
    elif key == "tabs":
        drag(46, 850, 288, 850, 6, 32)
    elif key == "catalog-list":
        click(87, 93)
        click(87, 93, 58)
    elif key == "index":
        scroll(7)
        click(87, 93, 62)
    elif key == "find":
        click(100, 222)
        type_in("glass", 15)
        commands.append((48, lambda: page.keyboard.press("ControlOrMeta+a")))
        type_in("time", 50)
    elif key == "appearance":
        click(357, 293)
        click(358, 347, 22)
        click(354, 293, 40)
        click(355, 347, 56)
    elif key == "morph":
        click(226, 678)
        drag(340, 607, 55, 607, 31, 23)
        click(286, 363, 64)
    elif key == "lens":
        drag(204, 420, 265, 636, 3, 22)
        click(123, 848, 30)
        drag(248, 544, 160, 262, 44, 25)
    elif key == "magnifier":
        drag(163, 367, 296, 296, 3, 22)
        drag(296, 296, 108, 426, 31, 34)
    elif key == "buttons":
        click(74, 276)
        click(121, 328, 23)
        click(167, 464, 40)
        click(197, 539, 61)
    elif key == "hours":
        drag(210, 402, 210, 316, 5, 21)
        click(314, 224, 36)
        click(133, 224, 57)
    elif key == "months":
        drag(149, 321, 149, 414, 7, 21)
        drag(289, 349, 289, 265, 37, 26)
    elif key == "duration":
        drag(248, 405, 249, 290, 4, 17)
        click(304, 578, 28, 3)
        click(304, 578, 67, 3)
    elif key == "sessions":
        drag(214, 390, 214, 301, 6, 23)
        drag(342, 391, 342, 330, 39, 24)
    elif key == "calendar":
        click(210, 219, 3, 3)
        click(158, 383, 10, 4)
        click(262, 424, 20, 4)
        click(334, 219, 31, 4)
        click(158, 383, 41, 5)
        click(314, 464, 60, 6)
    elif key in ("menus", "layers"):
        click(208, 506 if key == 'layers' else 550)
        click(287 if key == 'layers' else 142, 558 if key == 'layers' else 451, 45, 10)
    elif key == "reactions":
        click(210, 537)
        click(211, 537, 47)
    elif key == "mix-console":
        click(355, 340)
        click(205, 497, 20)
        drag(303, 595, 123, 595, 34, 22)
        click(352, 390, 64)
    elif key == "mixer":
        click(360, 314)
        click(350, 435, 21)
        drag(254, 539, 95, 539, 34, 23)
        click(316, 759, 64)
    elif key == "photos":
        drag(321, 327, 178, 327, 6, 15)
        click(357, 327, 36)
        click(210, 449, 57)
    elif key == "sound":
        drag(355, 218, 69, 218)
        click(167, 344, 37)
        click(218, 543, 53)
    elif key == "indicators":
        click(210, 554)
        click(345, 637, 39)
        click(75, 637, 55)
    else:
        raise ValueError(key)
    return sorted(commands, key=lambda pair: pair[0])
