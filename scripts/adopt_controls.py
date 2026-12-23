"""Conservative Kotlin call-site migration for adopt.py. No compiler or SDK required."""
from __future__ import annotations

import re
from bisect import bisect_right
from typing import NamedTuple


MATERIAL = "androidx.compose.material3"
TARGET = "dev.liquiddroid.compose.material3"
BUTTONS = frozenset({
    "Button", "FilledTonalButton", "ElevatedButton", "OutlinedButton", "TextButton",
    "IconButton", "FilledIconButton", "OutlinedIconButton", "FilledTonalIconButton",
})
CONTROLS = BUTTONS | {"Slider", "Switch"}
MANUAL = frozenset({
    "DatePicker", "DateRangePicker", "DatePickerDialog", "TimePicker", "TimeInput",
    "BottomAppBar", "NavigationBar", "NavigationBarItem", "NavigationRail", "NavigationRailItem",
    "TopAppBar", "CenterAlignedTopAppBar", "MediumTopAppBar", "LargeTopAppBar",
    "ModalBottomSheet", "BottomSheetScaffold", "Scaffold", "AlertDialog", "DropdownMenu",
    "DropdownMenuItem", "RangeSlider", "SegmentedButton", "SingleChoiceSegmentedButtonRow",
    "MultiChoiceSegmentedButtonRow", "IconToggleButton", "FloatingActionButton", "SearchBar",
})
# Star imports from unrelated components can also supply Button or Switch.
SAFE_STARS = {
    MATERIAL, "androidx.compose.runtime", "androidx.compose.ui", "androidx.compose.ui.unit",
    "androidx.compose.foundation",
    "androidx.compose.ui.graphics", "androidx.compose.foundation.layout",
}
FIELDS = {
    "Switch": ("checked", "onCheckedChange", "modifier", "enabled"),
    "Slider": ("value", "onValueChange", "modifier", "enabled", "valueRange", "steps",
               "onValueChangeFinished"),
}
COMMENT = re.compile(r"/\*|\*/")
LEXEME = re.compile(
    r'\s+|//[^\r\n]*|/\*|"""|["\']|`[^`\r\n]+`|[^\W\d]\w*|::|->|==|!=|\d+|.', re.DOTALL)


class Token(NamedTuple):
    text: str
    start: int
    end: int


def _literal(source, start, quote):
    """Skip strings as a unit, including quotes in nested Kotlin interpolations."""
    i = start + len(quote)
    while i < len(source):
        if source.startswith(quote, i):
            return i + len(quote)
        if quote != '"""' and source[i] == "\\":
            i += 2
        elif quote != "'" and source.startswith("${", i):
            depth = 1
            for token in _tokens(source, i + 2):
                depth += (token.text == "{") - (token.text == "}")
                if not depth:
                    i = token.end
                    break
            else:
                raise ValueError("unclosed interpolation")
        else:
            i += 1
    raise ValueError("unclosed literal")


def _tokens(source, start=0):
    i = start
    while i < len(source):
        match = LEXEME.match(source, i)
        text, left, i = match.group(), i, match.end()
        if text.isspace() or text.startswith("//"):
            continue
        if text == "/*":
            depth = 1
            while depth:
                marker = COMMENT.search(source, i)
                if not marker:
                    raise ValueError("unclosed comment")
                depth += 1 if marker.group() == "/*" else -1
                i = marker.end()
            continue
        if text in ('"', "'", '"""'):
            i = _literal(source, left, text)
            text = "<literal>"
        yield Token(text, left, i)


def _pairs(words):
    stack, pairs = [], {}
    opening = {")": "(", "]": "[", "}": "{"}
    for i, word in enumerate(words):
        if word in opening.values():
            stack.append(i)
        elif word in opening:
            if not stack or words[stack[-1]] != opening[word]:
                raise ValueError("unbalanced delimiters")
            pairs[stack.pop()] = i
    if stack:
        raise ValueError("unbalanced delimiters")
    return pairs


def _imports(words):
    names, stars = {}, set()
    for i, word in enumerate(words):
        if word != "import":
            continue
        start = j = i + 1
        while j + 2 < len(words) and words[j + 1] == ".":
            j += 2
        if j >= len(words):
            continue
        package = "".join(words[start:j - 1])
        if words[j] == "*":
            stars.add(package)
            continue
        local = words[j + 2] if words[j + 1:j + 2] == ["as"] and j + 2 < len(words) else words[j]
        control = words[j] if package == MATERIAL and words[j] in CONTROLS | MANUAL else None
        names.setdefault(local, []).append((control, start))
    return names, stars


def _arguments(words, pairs, begin):
    """Skip nested argument lists, indices and lambda bodies while scanning commas."""
    start = i = begin + 1
    end = pairs[begin]
    while i < end:
        if words[i] == ",":
            yield words[start:i]
            start = i + 1
        i = pairs.get(i, i) + 1
    if start < end:
        yield words[start:end]


def _unsupported(control, args, trailing):
    button = control in BUTTONS
    fields = FIELDS.get(control, ("onClick", "modifier", "enabled", "content"))
    limit = 7 if control == "Slider" else 3
    values = {}
    for slot, arg in enumerate(args):
        if not arg:
            return "empty argument"
        if arg[1:2] == ["="]:
            key, value = arg[0], arg[2:]
            if key not in fields:
                return f"unsupported {key}"
        else:
            if slot >= limit:
                return "custom positional argument"
            key, value = fields[slot], arg
            if fields[:slot] != tuple(values):
                return "ambiguous argument order"
        if not value or key in values:
            return f"missing or repeated {key}"
        values[key] = value
    if trailing:
        if not button or "content" in values:
            return "unsupported trailing lambda"
        values["content"] = ["{"]
    required = {"onClick", "content"} if button else set(fields[:2])
    if not required.issubset(values):
        return "unsupported overload"
    if control == "Slider" and not any(
        arg[1:2] == ["="] and arg[0] not in ("modifier", "enabled") for arg in args
    ):
        # A state-based slider can also have two positional arguments. Only
        # migrate if the second clearly looks like a callback, not a Modifier.
        change = values["onValueChange"]
        if change[0] == "{" or change[0] == "::":
            return None
        if (re.search("state$", values["value"][-1], re.I)
                or any(w in ("SliderState", "rememberSliderState") for w in values["value"])
                or re.search("modifier$", change[0], re.I)):
            return "possible state overload"
        if ("::" not in change and not re.match(r"^(on|set)[A-Z]", change[-1])
                and not re.search(r"change|update|callback|^cb$|^setter$", change[-1], re.I)
                and not re.search("modifier$", values.get("modifier", [""])[0], re.I)):
            return "ambiguous slider callback"
    return None


def migrate(source: str, only: set[str] | None = None, *,
            targets: dict[int, str] | None = None,
            outcomes: dict[int, str] | None = None) -> tuple[str, list[str]]:
    """Return rewritten Kotlin and diagnostics. 'only' contains canonical component names."""
    selected = CONTROLS | MANUAL if only is None else CONTROLS.intersection(only)
    if not selected:
        return source, []
    try:
        tokens = list(_tokens(source))
        words = [t.text for t in tokens]
        pairs = _pairs(words)
    except (ValueError, RecursionError) as error:
        return source, [f"L1: skipped file ({error})"]
    names, stars = _imports(words)
    shadowed = set()
    declarations = {"fun", "class", "val", "var", "interface", "object", "typealias"}
    for i, word in enumerate(words):
        # An escaped call still uses the same import. Keep mixed spellings
        # on the original implementation, including unsupported overloads.
        if word.startswith("`"):
            shadowed.add(word.strip("`"))
        if ((i and words[i - 1] in declarations) or words[i + 1:i + 2] in ([":"], ["->"])
                or (i and words[i - 1] in {"{", ",", "("} and words[i + 1:i + 2] == [","])
                or (i and words[i - 1] == ">" and words[i + 1:i + 2] == ["("])
                or (i >= 3 and words[i - 3] == "fun" and words[i - 1] == ".")):
            shadowed.add(word)
    sites, labels = [], {}
    newlines = [m.start() for m in re.finditer("\n", source)]
    for i, name in enumerate(words):
        if words[i + 1:i + 2] not in (["("], ["{"]):
            continue
        qualified = words[max(0, i - 6):i] == ["androidx", ".", "compose", ".", "material3", "."]
        start = i - 6 if qualified else i
        if targets is not None and tokens[start].start not in targets:
            continue
        prev = words[start - 1] if start else ""
        if prev in declarations or prev in {"@", "::", "import", "."}:
            continue
        reason = None
        if qualified:
            control = name
            if "androidx" in shadowed or "androidx" in names:
                reason = "shadowed package"
        elif name in names:
            imports = names[name]
            control = next((c for c, _ in imports if c in selected), None)
            if len(imports) != 1:
                reason = "ambiguous imports"
        elif MATERIAL in stars:
            control = name
            if stars - SAFE_STARS:
                reason = "ambiguous wildcard"
        else:
            continue
        if control not in selected or (words[i + 1] == "{" and control not in MANUAL):
            continue
        if not qualified and name in shadowed:
            reason = "shadowed name"
        if "dev" in shadowed or "dev" in names:
            reason = "shadowed target package"
        if control in MANUAL:
            reason = reason or "manual integration"
        opening = i + 1
        after = pairs[opening] + 1
        if words[after + 1:after + 3] == ["@", "{"]:
            after += 2
        trailing = words[after:after + 1] == ["{"]
        reason = reason or _unsupported(control, list(_arguments(words, pairs, opening)), trailing)
        target = control if targets is None else targets[tokens[start].start]
        if target != control and (control not in BUTTONS or target not in BUTTONS or
                                  ("IconButton" in target) != ("IconButton" in control)):
            reason = "incompatible replacement"
        if not reason and name != target:
            end = pairs[after] + 1 if trailing else after
            if (any(words[j:j + 2] == ["@", name] for j in range(opening, end))
                    or "return@" + name in source[tokens[opening].start:tokens[end - 1].end]):
                labels.setdefault(name, set()).add(start)
        sites.append((start, name, target, qualified, reason))

    # Keep idiomatic calls (including return@Alias) by changing just the import
    # when all uses are supported. Qualify individual calls in mixed files.
    edits, diagnostics, kept = {}, [], set()
    accepted = {i for i, _, _, _, reason in sites if not reason}
    for name in {name for _, name, target, qualified, reason in sites
                 if not qualified and not reason and name in names and names[name][0][0] == target}:
        _, root = names[name][0]
        uses = {j for j, word in enumerate(words) if word == name
                and j != root + 6 and (j == 0 or words[j - 1] not in {"@", "as"})}
        hidden = any(t.text == "<literal>" and "$" in source[t.start:t.end]
                     and name in source[t.start:t.end] for t in tokens)
        same_target = all(target == names[name][0][0] for _, alias, target, _, _ in sites if alias == name)
        if same_target and not hidden and uses <= accepted:
            kept.add(name)
            edits[root] = "dev.liquiddroid"

    for start, name, control, qualified, reason in sites:
        if name not in kept and start in labels.get(name, ()):
            reason = reason or "implicit alias label"
        line = bisect_right(newlines, tokens[start].start) + 1
        if outcomes is not None:
            outcomes[tokens[start].start] = reason or "adapted"
        if reason:
            diagnostics.append(f"L{line}: skipped {name} ({reason})")
            continue
        if qualified or name not in kept:
            edits[start] = "dev.liquiddroid" if qualified else f"{TARGET}.{control}"
            if qualified and name != control:
                edits[start + 6] = control
        diagnostics.append(f"L{line}: adapted {name}")
    parts, cursor = [], 0
    for index in sorted(edits):
        parts.extend((source[cursor:tokens[index].start], edits[index]))
        cursor = tokens[index].end
    parts.append(source[cursor:])
    return "".join(parts), diagnostics


def share_theme(source: str) -> tuple[str, list[str]]:
    """Use one shared surface at conventional activity roots, without moving the app theme."""
    if "setContent" not in source or "LiquidDroidApp" in source or "LiquidGlassTheme" in source:
        return source, []
    try:
        tokens = list(_tokens(source))
        words = [t.text for t in tokens]
        pairs = _pairs(words)
    except (ValueError, RecursionError):
        return source, []
    names, _ = _imports(words)
    imports = names.get("setContent", [])
    if len(imports) != 1:
        return source, []
    root = imports[0][1]
    if words[root:root + 7] != ["androidx", ".", "activity", ".", "compose", ".", "setContent"]:
        return source, []
    if any(word in {"dev", "setContent"} and i and words[i - 1] in {"fun", "class", "val", "var", "as"}
           for i, word in enumerate(words)):
        return source, []
    edits, messages = [], []
    wrapper = "dev.liquiddroid.compose.LiquidDroidApp"
    for i in range(1, len(words) - 2):
        if words[i:i + 2] != ["setContent", "{"] or words[i - 1] in {".", "fun"}:
            continue
        theme = i + 2
        body = theme + 1
        if words[body:body + 1] == ["("]:
            body = pairs[body] + 1
        line = source.count("\n", 0, tokens[i].start) + 1
        if (not re.fullmatch(r"[A-Z]\w*Theme", words[theme]) or words[body:body + 1] != ["{"]
                or pairs[body] + 1 != pairs[i + 1] or pairs[body] == body + 1):
            messages.append(f"L{line}: skipped app host (custom setContent body)")
            continue
        left, right = tokens[body].end, tokens[pairs[body]].start
        original = source[left:right]
        if ('"""' in original or "return" in words[body:pairs[body]]
                or "->" in words[body + 1:body + 3] or "LiquidGlassHost" in original):
            messages.append(f"L{line}: skipped app host (custom theme content)")
            continue
        if "\n" in original:
            newline = "\r\n" if "\r\n" in original else "\n"
            lines = original.split(newline)
            if lines[0].strip() or lines[-1].strip():
                messages.append(f"L{line}: skipped app host (mixed line layout)")
                continue
            outer = lines[-1]
            indent = "\t" if "\t" in outer else "    "
            inner = outer + indent
            content = [indent + s if s.strip() else s for s in lines[1:-1]]
            updated = newline.join(["", inner + wrapper + " {", *content, inner + "}", outer])
        else:
            updated = " " + wrapper + " { " + original.strip() + " } "
        edits.append((left, right, updated))
        messages.append(f"L{line}: shared app host inside {words[theme]}")
    for left, right, updated in reversed(edits):
        source = source[:left] + updated + source[right:]
    return source, messages
