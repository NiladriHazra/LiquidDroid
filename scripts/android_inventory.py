"""Read-only Compose control inventory. Offsets use the same Kotlin tokens as adopt_controls."""
from __future__ import annotations

from bisect import bisect_right
import json
import os
from pathlib import Path
import re
from typing import NamedTuple

if __package__:
    from .adopt_controls import CONTROLS, MANUAL, MATERIAL, TARGET, _imports, _pairs, _tokens
else:
    from adopt_controls import CONTROLS, MANUAL, MATERIAL, TARGET, _imports, _pairs, _tokens


RUNE = "dev.liquiddroid.compose"
OTHER_COMPOSE = {"LazyColumn", "LazyRow", "BasicTextField", "NavHost"}
MATERIAL_NAMES = CONTROLS | MANUAL | frozenset("""
    TextField OutlinedTextField SecureTextField OutlinedSecureTextField Checkbox TriStateCheckbox
    RadioButton AssistChip ElevatedAssistChip FilterChip ElevatedFilterChip InputChip SuggestionChip
    ElevatedSuggestionChip Card ElevatedCard OutlinedCard ListItem Chip Snackbar TooltipBox
    Badge BadgedBox Tab LeadingIconTab TabRow ScrollableTabRow PrimaryTabRow SecondaryTabRow
    PrimaryScrollableTabRow SecondaryScrollableTabRow NavigationDrawerItem ModalNavigationDrawer
    DismissibleNavigationDrawer PermanentNavigationDrawer ModalDrawerSheet DismissibleDrawerSheet
    NavigationSuiteScaffold ExposedDropdownMenuBox ExposedDropdownMenu DockedSearchBar BasicAlertDialog
    ExtendedFloatingActionButton SmallFloatingActionButton LargeFloatingActionButton
    FilledIconToggleButton FilledTonalIconToggleButton OutlinedIconToggleButton
    LinearProgressIndicator CircularProgressIndicator PullToRefreshBox SwipeToDismissBox
    SplitButtonLayout HorizontalFloatingToolbar VerticalFloatingToolbar
""".split())
RUNE_NAMES = frozenset("Liquid" + part for part in """
    Alert Button Switch Slider AdaptiveSlider VolumeSlider Stepper IconButton Menu MenuItem Select
    Segment Segments Calendar DatePicker DateTimePicker TimePicker TimerPicker CountdownPicker
    MonthYearPicker ColorPicker ColorWell WheelPicker Pane Toolbar Sheet Scaffold ListPage
    TextField NavigationBar NavigationBarItem SearchBar
""".split())
# Recognize conventional project-specific controls, but never treat them as import migrations.
CUSTOM = re.compile(r"[A-Z]\w*(?:Button|Switch|Toggle|Slider|Picker|TextField|Check[Bb]ox|MenuItem|Menu|"
                    r"Segment[s]?|SearchBar|AlertDialog|NavigationBar|TabBar|Stepper|RadioButton|Chip)$")
DECLARATIONS = {"fun", "class", "object", "interface", "typealias", "val", "var"}
STATE_NAMES = ("checked", "selected", "value", "selectedIndex", "selectedKey", "selectedItem",
               "date", "dateTime", "month", "time", "duration", "color", "progress", "expanded",
               "visible", "query", "state", "text")
STATE_FIRST = {"DatePicker", "DateRangePicker", "TimePicker", "TimeInput", "DropdownMenu",
               "SearchBar", "DockedSearchBar", "Tab", "LeadingIconTab", "SegmentedButton",
               "NavigationBarItem", "NavigationRailItem", "LinearProgressIndicator",
               "CircularProgressIndicator", "LiquidSelect", "LiquidMenu", "LiquidSheet",
               "LiquidCalendar", "LiquidColorWell", "LiquidAlert", "LiquidStepper"}
CAPTIONS = ("title", "label", "text", "contentDescription", "caption", "headlineContent",
            "placeholder", "supportingText", "content")
ID_COMMENT = re.compile(r"//[ \t]*(?:liquiddroid|runedroid)-id:[ \t]*([\w][\w.:/-]*)[ \t]*$")
IDENTIFIER = re.compile(r"[^\W\d]\w*$")


class Call(NamedTuple):
    first: int
    name: int
    end: int  # exclusive
    component: str
    library: str


def _chain(words, start):
    end = start
    while end + 2 < len(words) and words[end + 1] == ".":
        end += 2
    return "".join(words[start:end - 1]), words[end]


def _resolve(package, name):
    if package == MATERIAL and name in MATERIAL_NAMES:
        return "material3"
    if (package == TARGET and name in CONTROLS) or (package == RUNE and name in RUNE_NAMES):
        return "liquiddroid"
    return None


def _functions(words, pairs, annotations):
    """Find named composable bodies, including expression bodies and extension receivers."""
    functions, declarations = [], set()
    for i, word in enumerate(words):
        if word != "fun":
            continue
        j = i + 1
        while j < len(words) and words[j] not in ("(", "{", "=", ";", "fun"):
            j += 1
        if j >= len(words) or words[j] != "(" or j == i + 1:
            continue
        name = words[j - 1]
        declarations.add(j - 1)
        k = i - 1
        while k >= 0 and words[k] not in {"{", "}", ";", "fun", "=", "class"}:
            if words[k] in annotations and k and words[k - 1] in ("@", "."):
                break
            k -= 1
        else:
            continue
        start = pairs[j] + 1
        while start < len(words) and words[start] not in {"{", "=", "}", ";", "fun", "@"}:
            start += 1
        if start >= len(words):
            continue
        if words[start] == "{":
            stop = pairs[start]
        elif words[start] == "=":
            stop = start + 1
            while stop < len(words) and words[stop] not in DECLARATIONS | {";", "}", "@"}:
                stop = pairs.get(stop, stop) + 1
        else:
            continue
        functions.append((start, stop, name.strip(chr(96))))
    return functions, declarations


def _calls(words, pairs, imports, stars, declarations):
    locals_ = {words[i] for i in declarations}
    locals_.update(words[i + 1] for i in range(len(words) - 1) if words[i] in DECLARATIONS)
    for i, name in enumerate(words[:-1]):
        if words[i + 1] not in ("(", "{") or i in declarations or not name.isidentifier():
            continue
        first = i
        while first >= 2 and words[first - 1] == "." and words[first - 2].isidentifier():
            first -= 2
        if first and words[first - 1] in DECLARATIONS | {"@", "::", "import", ".", "as", "package"}:
            continue
        if i != first:
            library = _resolve("".join(words[first:i - 1]), name)
            if not library:  # Do not mistake receiver methods for top-level controls.
                continue
        elif name in imports and name not in locals_:
            package, name = imports[name]
            library = _resolve(package, name)
        else:
            candidates = {_resolve(p, name) for p in stars} - {None}
            library = next(iter(candidates)) if len(candidates) == 1 and name not in locals_ else None
        if (not library and name not in MATERIAL_NAMES and name not in RUNE_NAMES and
                name not in OTHER_COMPOSE and not CUSTOM.fullmatch(name)):
            continue
        end = pairs[i + 1] + 1
        if words[i + 1] == "(":
            trailing = end + 2 if words[end + 1:end + 3] == ["@", "{"] else end
            if words[trailing:trailing + 1] == ["{"]:
                end = pairs[trailing] + 1
        yield Call(first, i, end, name, library or "custom")


def _arguments(words, pairs, opening):
    """Yield argument boundaries, excluding named-argument prefixes."""
    if words[opening] != "(":
        return
    i = opening + 1
    while i < pairs[opening]:
        key = None
        if words[i + 1] == "=":
            key, i = words[i], i + 2
        start = i
        while i < pairs[opening] and words[i] != ",":
            i = pairs.get(i, i) + 1
        if start < i:
            yield key, (start, i)
        i += 1


def _identifier(words, span):
    if not span:
        return None
    chain = words[slice(*span)]
    if not chain or len(chain) % 2 != 1 or any(x != "." for x in chain[1::2]):
        return None
    if not all(IDENTIFIER.fullmatch(x) for x in chain[::2]) or chain[-1] in {"true", "false", "null", "this", "it"}:
        return None
    return chain[-3] if len(chain) > 2 and chain[-1] == "value" else chain[-1]


def _literal(source, tokens, span):
    if not span or span[1] != span[0] + 1 or tokens[span[0]].text != "<literal>":
        return None
    token = tokens[span[0]]
    raw = source[token.start:token.end]
    if not raw.startswith('"'):
        return None
    if raw.startswith('"""'):
        value = raw[3:-3]
        if re.search(r"\$(?:\{|[^\W\d])", value):
            return None
    else:
        raw = raw.replace(r"\\", r"\u005c").replace(r"\$", r"\u0024").replace(r"\'", "'")
        if re.search(r"\$(?:\{|[^\W\d])", raw):
            return None
        try:
            value = json.loads(raw)
        except ValueError:
            return None
    value = " ".join(value.split())
    if not value or len(value) > 180 or value.startswith(("/", "file:/")):
        return None
    return value


def _details(source, tokens, words, pairs, imports, calls, call):
    component = call.component
    opening = call.name + 1
    args = list(_arguments(words, pairs, opening))
    named = {key: span for key, span in args if key}
    def positional(index):
        return args[index][1] if index < len(args) and args[index][0] is None else None

    first = positional(0)
    binding = next((_identifier(words, named[key]) for key in STATE_NAMES if key in named), None)
    if component in {"LiquidSegments", "LiquidSegment", "LiquidColorPicker"}:
        binding = binding or _identifier(words, positional(1))
    elif first and (component in STATE_FIRST or component.endswith(
            ("Switch", "Slider", "Picker", "Toggle", "Checkbox", "TextField", "IconToggleButton"))):
        binding = binding or _identifier(words, first)
    style = _identifier(words, named.get("style") or named.get("sliderStyle") or named.get("buttonStyle"))
    if not style and "prominent" in named and words[slice(*named["prominent"])] == ["true"]:
        style = "Prominent"

    def literal(span):
        return _literal(source, tokens, span)

    if not style and component == "LiquidButton":
        style = _identifier(words, positional(3 if literal(first) else 2))
    label = next((value for key in CAPTIONS if (value := literal(named.get(key)))), None)
    if not label and first and not component.endswith(("TextField", "SearchBar")):
        label = literal(first)
    if not label and component in {"LiquidIconButton", "LiquidAlert", "LiquidColorPicker", "LiquidColorWell"}:
        index = {"LiquidIconButton": 1, "LiquidAlert": 2, "LiquidColorWell": 2, "LiquidColorPicker": 4}
        label = literal(positional(index[component]))
    tag = literal(named.get("testTag"))
    # Inspect only presentation arguments, never callbacks that happen to contain strings.
    regions = [span for key, span in args if key is None or key in CAPTIONS + ("modifier", "icon", "leadingIcon")]
    if words[call.end - 1] == "}":
        if component not in {"NavHost", "LazyColumn", "LazyRow", "Scaffold", "LiquidScaffold", "LiquidListPage"}:
            regions.append((opening if words[opening] == "{" else pairs[opening] + 1, call.end))
    for start, end in regions:
        if words[start] == "{" and (start, end) == first and component.endswith("Button"):
            continue
        i = start
        while i < end:
            if i in calls:
                i = calls[i].end
                continue
            word = imports.get(words[i], (None, words[i]))[1]
            if word in {"contentDescription", "testTag"} and words[i + 1:i + 2] == ["="]:
                value = literal((i + 2, i + 3)) if i + 2 < end and words[i + 3] in ("}", ";", ",") else None
                if word == "testTag":
                    tag = tag or value
                else:
                    label = label or value
            elif word in {"Text", "Icon", "SfIcon", "LiquidIcon", "testTag"} and words[i + 1:i + 2] == ["("]:
                inner = list(_arguments(words, pairs, i + 1))
                index = 0 if word in ("Text", "testTag") else 1
                key = "text" if word == "Text" else "contentDescription"
                span = next((s for k, s in inner if k == key), None)
                if not span and index < len(inner) and inner[index][0] is None:
                    span = inner[index][1]
                if word == "testTag":
                    tag = tag or literal(span)
                else:
                    label = label or literal(span)
            i += 1
    return label, tag, binding, style


def _markers(source, tokens, calls, line):
    """Assign each marker to the closest call once, including markers on multiline calls."""
    by_start, by_end = {}, {}
    for call in calls:
        by_start.setdefault(line(tokens[call.first].start), call)
        by_end[line(tokens[call.end - 1].end)] = call
    markers = {}
    for i, token in enumerate(tokens):
        after = tokens[i + 1].start if i + 1 < len(tokens) else len(source)
        gap = source[token.end:after]
        if "liquiddroid-id:" not in gap and "runedroid-id:" not in gap:
            continue
        lines = gap.splitlines()
        for offset, text in enumerate(lines):
            match = ID_COMMENT.fullmatch(text.strip())
            if not match or "/*" in "\n".join(lines[:offset]):
                continue
            number = line(token.end - 1) + offset
            if offset:
                owner = by_start.get(number + 1)
            else:
                owner = by_end.get(number)
                if not owner or owner.end != i + 1:
                    owner = next((c for c in reversed(calls) if c.first <= i < c.end), None)
            if owner:
                markers[owner.first] = match[1]
    return markers


def scan_source(source: str, relative: str) -> list[dict]:
    """Return lexical call sites in source order. Do not guess through broken Kotlin syntax."""
    try:
        tokens = list(_tokens(source))
        words = [token.text for token in tokens]
        pairs = _pairs(words)
    except (ValueError, RecursionError):
        return []
    names, stars = _imports(words)
    imports = {alias: _chain(words, refs[0][1]) for alias, refs in names.items() if len(refs) == 1}
    annotations = {"Composable"} | {key for key, (_, name) in imports.items() if name == "Composable"}
    functions, declarations = _functions(words, pairs, annotations)
    calls = list(_calls(words, pairs, imports, stars, declarations))
    indexed = {call.first: call for call in calls}
    breaks = [m.start() for m in re.finditer("\n", source)]

    def line(position):
        return bisect_right(breaks, position) + 1

    markers = _markers(source, tokens, calls, line)
    path = Path(relative.replace("\\", "/"))
    unsafe = path.is_absolute() or ".." in path.parts or re.match(r"^[a-zA-Z]:/", path.as_posix())
    filename = path.name if unsafe else path.as_posix()
    rows, scopes = [], []
    function = 0
    for call in calls:
        while function < len(functions) and functions[function][0] <= call.first:
            scopes.append(functions[function])
            function += 1
        while scopes and call.first >= scopes[-1][1]:
            scopes.pop()
        label, tag, binding, style = _details(source, tokens, words, pairs, imports, indexed, call)
        start = tokens[call.first].start
        rows.append(dict(file=filename, line=line(start), screen=scopes[-1][2] if scopes else None,
                         component=call.component, label=label, id=tag or markers.get(call.first),
                         binding=binding, start=start, library=call.library, style=style))
    return rows


def scan_android(project: Path, modules: list[Path]) -> list[dict]:
    """Scan only regular files under selected production Kotlin and Java source roots."""
    project = project.resolve()
    paths = set()
    for module in modules:
        for source_set in ("java", "kotlin"):
            root = module / "src" / "main" / source_set
            if project not in root.parents or ".." in root.parts:
                continue
            cursor = project
            for part in root.relative_to(project).parts:
                cursor = cursor / part
                if part.startswith(".") or part == "build" or cursor.is_symlink():
                    break
            else:
                for directory, folders, files in os.walk(root):
                    parent = Path(directory)
                    folders[:] = [d for d in folders if not d.startswith(".") and d != "build"
                                  and not (parent / d).is_symlink()]
                    for name in files:
                        path = parent / name
                        if name.endswith(".kt") and not name.startswith(".") and not path.is_symlink() and path.is_file():
                            paths.add(path)
    rows = []
    for path in sorted(paths):
        try:
            source = path.read_bytes().decode("utf-8")
        except (OSError, UnicodeError):
            continue
        rows.extend(scan_source(source, path.relative_to(project).as_posix()))
    return rows
