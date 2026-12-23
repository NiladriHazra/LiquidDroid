"""Read SwiftUI references without compiling, importing, or executing application code."""
from __future__ import annotations

import os
import re
import textwrap
from pathlib import Path
from typing import NamedTuple, Optional


# Text and Label can supply titles. Ordinary layout containers aren't controls.
_COMPONENTS = frozenset("""
    Button EditButton PasteButton RenameButton Link ShareLink NavigationLink
    Toggle Slider Stepper Picker DatePicker MultiDatePicker ColorPicker
    TextField SecureField TextEditor Menu ControlGroup ProgressView Gauge
    DisclosureGroup List Form Section Table OutlineGroup LabeledContent
    NavigationStack NavigationSplitView NavigationView TabView Tab
    ToolbarItem ToolbarItemGroup ToolbarTitleMenu ContentUnavailableView
    GlassEffectContainer
""".split())
_MODIFIERS = {
    "sheet": "Sheet", "alert": "Alert", "popover": "Popover",
    "confirmationDialog": "ConfirmationDialog", "fullScreenCover": "FullScreenCover",
    "contextMenu": "ContextMenu", "searchable": "Searchable", "toolbar": "Toolbar",
}
_STYLE_NAMES = {
    "Button": "buttonStyle", "Toggle": "toggleStyle", "DatePicker": "datePickerStyle",
    "Picker": "pickerStyle", "TextField": "textFieldStyle", "SecureField": "textFieldStyle",
    "Menu": "menuStyle", "List": "listStyle", "TabView": "tabViewStyle", "Form": "formStyle",
    "ProgressView": "progressViewStyle", "ControlGroup": "controlGroupStyle", "Gauge": "gaugeStyle",
    "NavigationView": "navigationViewStyle", "NavigationSplitView": "navigationSplitViewStyle",
    "DisclosureGroup": "disclosureGroupStyle", "TextEditor": "textEditorStyle",
}
_BINDINGS = {
    "isOn", "selection", "text", "value", "isPresented", "item", "isExpanded",
    "path", "columnVisibility", "progress", "presenting",
}
_TITLE_CLOSURES = {
    "Toggle", "Button", "NavigationLink", "Link", "ShareLink", "ColorPicker",
    "DatePicker", "Slider", "Stepper", "ProgressView", "Gauge", "MultiDatePicker",
}
_SKIP = {"pods", "build", "deriveddata"}
_MARK = re.compile(r"\s*(?:liquiddroid|runedroid)-id:\s*([A-Za-z0-9][\w.:-]*)\s*$")
_LEXEME = re.compile(r'\s+|//[^\n]*|/\*|\#*(?:"""|")|\x60[^\x60\n]+\x60|\$?[^\W\d]\w*|\d+|.', re.S)
_COMMENT = re.compile(r"/\*|\*/")
_SCALAR = re.compile(r"\{([0-9a-fA-F]{1,8})\}")
_ESCAPE = {"n": "\n", "r": "\r", "t": "\t", "0": "\0", "\\": "\\", '"': '"', "'": "'"}


class _Token(NamedTuple):
    text: str
    line: int
    end: int
    literal: Optional[str] = None


def _comment_end(source, start):
    depth = 1
    for match in _COMMENT.finditer(source, start):
        depth += 1 if match[0] == "/*" else -1
        if depth == 0:
            return match.end()
    return len(source)


def _interpolation_end(source, offset):
    """Skip expressions including strings and comments that contain parentheses."""
    depth = 1
    while offset < len(source):
        match = _LEXEME.match(source, offset)
        token, offset = match[0], match.end()
        if token == "/*":
            offset = _comment_end(source, offset)
        elif token.endswith('"') and not token.startswith("//"):
            offset, _ = _string(source, offset, token)
        elif token == "(":
            depth += 1
        elif token == ")":
            depth -= 1
            if not depth:
                break
    return offset


def _string(source, offset, opener):
    """Only static literals are valid label and identifier candidates."""
    hashes = opener.rstrip('"')
    multiline = opener.endswith('"""')
    close = ('"""' if multiline else '"') + hashes
    escape = "\\" + hashes
    parts = []
    static = True
    while offset < len(source):
        if source.startswith(close, offset):
            value = "".join(parts)
            if multiline:
                value = textwrap.dedent(value.removeprefix("\n")).rstrip("\n ")
            return offset + len(close), value if static else None
        char = source[offset]
        if char == "\n" and not multiline:
            return offset, None
        if not source.startswith(escape, offset):
            parts.append(char)
            offset += 1
            continue
        offset += len(escape)
        code = source[offset:offset + 1]
        offset += 1
        if code == "(":
            offset = _interpolation_end(source, offset)
            static = False
        elif code in _ESCAPE:
            parts.append(_ESCAPE[code])
        elif code == "u":
            scalar = _SCALAR.match(source, offset)
            number = int(scalar[1], 16) if scalar else -1
            if 0 <= number <= 0x10FFFF and not 0xD800 <= number <= 0xDFFF:
                parts.append(chr(number))
                offset = scalar.end()
            else:
                static = False
        elif code != "\n" or not multiline:
            static = False
    return len(source), None


def _tokens(source):
    tokens, marks = [], {}
    offset, line = 0, 1
    while offset < len(source):
        match = _LEXEME.match(source, offset)
        token, offset, value = match[0], match.end(), None
        if token == "/*":
            offset = _comment_end(source, offset)
        elif token.startswith("//"):
            marker = _MARK.fullmatch(token[2:])
            if marker:
                marks[line] = (marker[1], bool(tokens and tokens[-1].end == line))
        elif token.endswith('"'):
            offset, value = _string(source, offset, token)
            token = '""'
        end = line + source.count("\n", match.start(), offset)
        if not token.isspace() and token != "/*" and not token.startswith("//"):
            tokens.append(_Token(token.strip("\x60"), line, end, value))
        line = end
    return tokens, marks


def _structure(tokens, fallback):
    """Index balanced groups and associate each token with its innermost type."""
    closes = {")": "(", "]": "[", "}": "{"}
    stack, types, ends, screens = [], [fallback], {}, []
    pending = None
    for i, token in enumerate(tokens):
        text = token.text
        screens.append(types[-1])
        if text in {"struct", "class", "enum", "actor", "extension"} and i + 1 < len(tokens):
            name = tokens[i + 1].text
            if name.isidentifier() and name not in {"func", "var", "let", "subscript"}:
                pending = name
                if text == "extension":
                    j = i + 2
                    while j + 1 < len(tokens) and tokens[j].text == ".":
                        pending = tokens[j + 1].text
                        j += 2
        if text in ("(", "[", "{"):
            stack.append(i)
            if text == "{":
                types.append(pending or types[-1])
                pending = None
        elif text in closes and stack and tokens[stack[-1]].text == closes[text]:
            ends[stack.pop()] = i
            if text == "}":
                types.pop()
    return ends, screens


def _arguments(tokens, ends, opening):
    """Yield (argument name, start, end) with half-open token spans."""
    i, stop = opening + 1, ends[opening]
    while i < stop:
        name = None
        if i + 1 < stop and tokens[i + 1].text == ":":
            name = tokens[i].text
            i += 2
        start = i
        while i < stop and tokens[i].text != ",":
            i = ends.get(i, i) + 1
        if i > start:
            yield name, start, i
        i += 1


def _call(tokens, ends, start):
    """Consume arguments and Swift's first and subsequent trailing closures."""
    i, args = start, []
    if i in ends and tokens[i].text == "(":
        args.extend(_arguments(tokens, ends, i))
        i = ends[i] + 1
    if i in ends and tokens[i].text == "{":
        args.append((None, i, ends[i] + 1))
        i = ends[i] + 1
        while i + 2 in ends and tokens[i + 1].text == ":" and tokens[i + 2].text == "{":
            args.append((tokens[i].text, i + 2, ends[i + 2] + 1))
            i = ends[i + 2] + 1
    return i, args


def _title(tokens, ends, start, end):
    if start + 1 == end:
        return tokens[start].literal
    if tokens[start].text == "{":
        # Find one unambiguous caption, even inside e.g. HStack { Image(...); Text(...) }.
        # Never descend into another control's body or export action arguments.
        title = None
        for i in range(start + 1, end - 1):
            if tokens[i].text in _COMPONENTS and i + 1 in ends:
                return None
            if tokens[i].text in {"Text", "Label"} and i + 1 in ends and tokens[i + 1].text == "(":
                if title is not None:
                    return None
                title = _title(tokens, ends, i, ends[i + 1] + 1)
                if not title:
                    return None
        return title
    if start + 2 < end and tokens[start].text == "SwiftUI" and tokens[start + 1].text == ".":
        start += 2
    if start + 2 >= end or tokens[start].text not in {"Text", "Label"}:
        return None
    if tokens[start + 1].text == "(" and start + 1 in ends:
        for key, a, b in _arguments(tokens, ends, start + 1):
            if key in (None, "verbatim") and a + 1 == b:
                return tokens[a].literal
            break
    return None


def _metadata(component, tokens, ends, args):
    label = binding = None
    for key, a, b in args:
        if key in _BINDINGS or key is None:
            state = tokens[a].text
            if binding is None and a + 1 == b and state.startswith("$") and state[1:].isidentifier():
                binding = state[1:]
        if key in ("label", "title", "prompt") or (key is None and tokens[a].text != "{"):
            label = label or _title(tokens, ends, a, b)
    if not label and component in _TITLE_CLOSURES and not any(key == "label" for key, _, _ in args):
        # An unlabeled Button closure can be an action, never infer its title from that.
        if component != "Button" or any(key == "action" for key, _, _ in args):
            for key, a, b in args:
                if key is None and tokens[a].text == "{":
                    label = _title(tokens, ends, a, b)
                    break
    return label or None, binding


def _style(tokens, a, b, modifier):
    if a + 1 < b and tokens[a].text == "." and tokens[a + 1].text.isidentifier():
        return tokens[a + 1].text
    suffix = modifier[0].upper() + modifier[1:]
    name = tokens[a].text
    if name.endswith(suffix) and name != suffix and a + 1 < b and tokens[a + 1].text == "(":
        style = name[:-len(suffix)]
        return style[0].lower() + style[1:]
    return None


def _reference(tokens, ends, index, component, file, screen):
    i = index + 1
    if i + 1 < len(tokens) and tokens[i].text == "." and tokens[i + 1].text == "init":
        i += 2
    stop, args = _call(tokens, ends, i)
    if stop == i:
        return None
    label, binding = _metadata(component, tokens, ends, args)
    identifier = style = None
    unresolved_id = False
    while stop + 2 < len(tokens) and tokens[stop].text == ".":
        name = tokens[stop + 1].text
        if name in _MODIFIERS:
            break
        next_stop, attrs = _call(tokens, ends, stop + 2)
        if next_stop == stop + 2:
            break
        stop = next_stop
        if not attrs:
            continue
        key, a, b = attrs[0]
        if name == "accessibilityIdentifier" or (name == "accessibility" and key == "identifier"):
            unresolved_id = unresolved_id or bool(identifier) or a + 1 != b or not tokens[a].literal
            identifier = tokens[a].literal if a + 1 == b else None
        elif name in {"accessibilityLabel", "navigationTitle"} and not label:
            label = _title(tokens, ends, a, b)
        elif name == _STYLE_NAMES.get(component):
            style = (_style(tokens, a, b, name) or "unknown") if style is None else "unknown"
    row = dict(file=file, line=tokens[index].line, screen=screen, component=component,
               label=label or None, id=identifier or None, binding=binding, style=style)
    if unresolved_id:
        row["unresolved_id"] = True
    if component == "Button":
        for key, a, b in args:
            if key == "role":
                row["role"] = tokens[a + 1].text if b == a + 2 and tokens[a].text == "." else "explicit"
    return row, stop - 1


def _scan_file(source, file):
    tokens, marks = _tokens(source)
    ends, screens = _structure(tokens, Path(file).stem)
    rows, first, last = [], {}, {}
    for i, token in enumerate(tokens):
        prior = tokens[i - 1].text if i else None
        if token.text in _COMPONENTS:
            if prior in {"struct", "class", "actor", "func", "enum", "extension", "protocol", "case"}:
                continue
            if prior == "." and (i < 2 or tokens[i - 2].text != "SwiftUI"):
                continue
            component = token.text
        elif prior == "." and token.text in _MODIFIERS:
            component = _MODIFIERS[token.text]
        else:
            continue
        result = _reference(tokens, ends, i, component, file, screens[i])
        if result:
            row, end = result
            rows.append(row)
            first.setdefault(token.line, row)
            for line, position in ((token.line, i), (tokens[end].end, end)):
                if line not in last or position > last[line][0]:
                    last[line] = (position, row)
    for line, (key, inline) in marks.items():
        row = last.get(line, (None, None))[1] if inline else first.get(line + 1)
        if row and not row["id"]:
            row["id"] = key
    return rows


def _paths(root):
    if root.is_symlink() or root.name.startswith(".") or root.name.lower() in _SKIP:
        return
    if root.is_file():
        if root.suffix.lower() == ".swift":
            yield root, root.name
        return
    for directory, folders, files in os.walk(root, followlinks=False):
        base = Path(directory)
        folders[:] = sorted(d for d in folders if not d.startswith(".")
                            and d.lower() not in _SKIP
                            and not (base / d).is_symlink())
        for name in sorted(files):
            if name.startswith(".") or not name.lower().endswith(".swift"):
                continue
            path = base / name
            if not path.is_symlink() and path.is_file():
                yield path, path.relative_to(root).as_posix()


def scan_swift(root: Path) -> list[dict]:
    """Return SwiftUI controls in relative file and line order, with no source attached.

    For free-standing previews or functions the file stem stands in for a type.
    Dynamic labels, bindings more complex than $name, and computed styles remain None.
    """
    rows = []
    for path, relative in sorted(_paths(Path(root)), key=lambda pair: pair[1]):
        source = path.read_text(encoding="utf-8-sig", errors="replace")
        rows.extend(_scan_file(source, relative))
    return rows
