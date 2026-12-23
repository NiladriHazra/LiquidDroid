"""Conservative pairing of local SwiftUI and Android controls. No network or model access."""
from __future__ import annotations

from collections import Counter, defaultdict
import json
from pathlib import Path
import re
import unicodedata

from adopt_controls import BUTTONS, CONTROLS, migrate

# These are semantic families. A shared family alone never authorizes a rewrite.
FAMILIES = {
    "action": [*BUTTONS, "Link", "ShareLink", "FloatingActionButton"],
    "toggle": ["Toggle", "Switch", "Checkbox", "IconToggleButton"],
    "slider": ["Slider", "VolumeSlider", "AdaptiveSlider"],
    "choice": ["Picker", "Segments", "SegmentedButton", "SingleChoiceSegmentedButtonRow",
               "WheelPicker", "Select", "RadioButton"],
    "number": ["Stepper"], "color": ["ColorPicker", "ColorWell"],
    "date": ["DatePicker", "DateTimePicker", "TimePicker", "DatePickerDialog", "TimeInput",
             "Calendar", "MultiDatePicker", "DateRangePicker"],
    "text": ["TextField", "TextEditor", "SecureField", "OutlinedTextField", "BasicTextField"],
    "menu": ["Menu", "DropdownMenu", "ContextMenu"],
    "alert": ["Alert", "AlertDialog", "ConfirmationDialog", "BasicAlertDialog"],
    "sheet": ["Sheet", "ModalBottomSheet", "BottomSheetScaffold", "FullScreenCover"],
    "tabs": ["TabView", "NavigationBar", "TabRow", "PrimaryTabRow", "SecondaryTabRow"],
    "navigation": ["NavigationStack", "NavigationView", "Scaffold", "NavHost", "NavigationSplitView"],
    "search": ["Searchable", "SearchBar", "DockedSearchBar"],
    "toolbar": ["Toolbar", "TopAppBar", "CenterAlignedTopAppBar", "BottomAppBar"],
    "list": ["List", "Form", "ListPage", "LazyColumn"],
    "progress": ["ProgressView", "CircularProgressIndicator", "LinearProgressIndicator"],
}
ROLE = {component: role for role, names in FAMILIES.items() for component in names}
GUIDE = {
    "choice": "LiquidSegments, LiquidWheelPicker or LiquidSelect", "number": "LiquidStepper",
    "color": "LiquidColorPicker or LiquidColorWell", "date": "LiquidCalendar or LiquidDateTimePicker",
    "menu": "LiquidMenu", "alert": "LiquidAlert", "sheet": "LiquidSheet", "toolbar": "LiquidToolbar",
    "list": "LiquidListPage", "navigation": "LiquidScaffold with existing navigation",
    "tabs": "LiquidScaffold with existing destinations", "text": "Keep the existing text editor and IME",
    "slider": "LiquidSlider", "toggle": "LiquidSwitch", "action": "LiquidButton or LiquidIconButton",
}


def key(value):
    # Symbols and punctuation can reverse an action (e.g. A+ versus A-).
    return " ".join(unicodedata.normalize("NFC", value or "").casefold().split())


def screen(name):
    return re.sub(r"(?:view|screen|route|page|activity|fragment|scene)$", "", key(name))


def family(record):
    name = record["component"].removeprefix("Liquid")
    return ROLE.get(name, name)


def load_mapping(path: Path | None) -> dict:
    if path is None:
        return {}
    def unique(pairs):
        if len(dict(pairs)) != len(pairs):
            raise ValueError("Repeated key in screen or ID mapping")
        return dict(pairs)
    data = json.loads(path.read_bytes(), object_pairs_hook=unique)
    if not isinstance(data, dict) or set(data) - {"screens", "ids"}:
        raise ValueError("A mapping accepts only screens and ids objects")
    for section, items in data.items():
        if (not isinstance(items, dict) or
                any(not isinstance(k, str) or not isinstance(v, str) or not k.strip() or not v.strip()
                    for k, v in items.items())):
            raise ValueError(f"Expected nonempty string pairs in {section}")
    return data


def adapter(ios, android):
    name = android["component"]
    if ios.get("role") or ios.get("unresolved_id"):
        return None
    if ios["component"] == "Slider" and name == "Slider":
        return "Slider"
    if ios["component"] == "Toggle" and name == "Switch" and ios.get("style") in (None, "automatic", "switch"):
        return "Switch"
    if ios["component"] != "Button" or name not in BUTTONS:
        return None
    style = ios.get("style")
    if not style or style == "automatic":
        return name
    icon = "IconButton" in name
    if style in ("glassProminent", "borderedProminent"):
        return "FilledIconButton" if icon else "Button"
    if style == "glass":
        return "IconButton" if icon else "FilledTonalButton"
    if style == "bordered":
        return "OutlinedIconButton" if icon else "OutlinedButton"
    return None


def plan(ios: list[dict], android: list[dict], mapping: dict, only=None):
    """Require a unique ID or a unique same-screen semantic match, then check in reverse."""
    screens, ids = mapping.get("screens", {}), mapping.get("ids", {})
    android_ids = defaultdict(list)
    by_screen = defaultdict(list)
    for index, item in enumerate(android):
        if item.get("id"):
            android_ids[item["id"]].append(index)
        by_screen[screen(item.get("screen")), family(item)].append(index)
    repeated = Counter(ids.get(row["id"], row["id"]) for row in ios if row.get("id"))
    rows, claims = [], defaultdict(list)
    for source in ios:
        identity = source.get("id")
        role = family(source)
        row = dict(ios=source, status="review", suggestion=GUIDE.get(role, "Keep the existing Android behavior"))
        rows.append(row)
        if source.get("unresolved_id"):
            row["reason"] = "dynamic iOS ID"
            continue
        if identity:
            matches = android_ids[ids.get(identity, identity)]
            reason = "stable ID"
            if repeated[ids.get(identity, identity)] != 1:
                row["reason"] = "duplicate iOS ID"
                continue
        else:
            name = source.get("screen")
            bucket = by_screen[screen(screens.get(name, name)), role] if name and screen(name) else []
            label, binding = key(source.get("label")), source.get("binding")
            by_label = {i for i in bucket if label and key(android[i].get("label")) == label}
            by_binding = {i for i in bucket if binding and android[i].get("binding") == binding}
            if by_label and by_binding and not by_label.intersection(by_binding):
                row["reason"] = "label and binding disagree"
                continue
            matches = sorted(by_label.intersection(by_binding) if by_label and by_binding else by_label or by_binding)
            reason = "screen and " + ("label and binding" if by_label and by_binding else
                                      "label" if by_label else "binding")
        if len(matches) != 1:
            row.update(reason="ambiguous Android match" if matches else "no verified Android match",
                       candidates=[{k: android[i][k] for k in ("file", "line", "component")} for i in matches])
            continue
        index = matches[0]
        target = android[index]
        row.update(android=target, match=reason)
        claims[index].append(row)

    for index, contenders in claims.items():
        if len(contenders) != 1:
            for row in contenders:
                row["reason"] = "multiple iOS controls match this Android control"
            continue
        row = contenders[0]
        target = android[index]
        destination = adapter(row["ios"], target)
        if family(target) != family(row["ios"]):
            row["reason"] = "different control roles"
        elif not row["ios"].get("id") and (
                (target.get("id") and target["id"] in repeated) or
                (row["ios"].get("binding") and target.get("binding") and
                 row["ios"]["binding"] != target["binding"]) or
                (row["ios"].get("label") and target.get("label") and
                 key(row["ios"]["label"]) != key(target["label"]))):
            row["reason"] = "conflicting identifiers, labels or bindings"
        elif row["ios"].get("role"):
            row["reason"] = "review explicit button role"
        elif target.get("library") == "liquiddroid":
            if (destination and destination != target["component"]) or (
                    not destination and row["ios"].get("style") and family(target) in {"action", "toggle"}):
                row["reason"] = "existing LiquidDroid style differs"
            else:
                row.update(status="existing", reason="already uses LiquidDroid")
        elif only and target["component"] not in only:
            row.update(status="excluded", reason="outside --only selection")
        elif target.get("library") != "material3" or destination not in CONTROLS:
            row["reason"] = "manual component or style"
        else:
            row.update(status="candidate", adapter=destination, reason="pending Kotlin call check")
    return {"format": 1, "controls": rows,
            "android_only": [item for i, item in enumerate(android) if i not in claims]}


def reconcile(ios_root, project, inputs, mapping_path=None, only=None):
    """Create the complete report and the proposed source edits from the same byte snapshots."""
    from swift_reference import scan_swift
    from android_inventory import scan_source

    if ios_root.is_symlink():
        raise ValueError("Select a Swift directory or file directly")
    ios = scan_swift(ios_root.resolve(strict=True))
    if not ios:
        raise ValueError("No supported SwiftUI declarations found. Check the iOS source path.")
    by_file = {path.relative_to(project).as_posix(): text for path, text in inputs.items()}
    android = [item for name, text in by_file.items() for item in scan_source(text, name)]
    report = plan(ios, android, load_mapping(mapping_path), only)
    groups = defaultdict(list)
    results = {}
    for row in report["controls"]:
        if row["status"] == "candidate":
            groups[row["android"]["file"]].append(row)
    for file, rows in groups.items():
        targets = {row["android"]["start"]: row["adapter"] for row in rows}
        if len(targets) != len(rows):
            raise ValueError(f"Duplicate target offsets in {file}")
        outcomes = {}
        text, messages = migrate(by_file[file], only=only, targets=targets, outcomes=outcomes)
        for row in rows:
            result = outcomes.get(row["android"]["start"], "unverified Kotlin signature")
            row.update(status="ready" if result == "adapted" else "review", reason=result)
        if text != by_file[file]:
            results[project / file] = (text, messages)
    report["summary"] = dict(Counter(row["status"] for row in report["controls"]))
    report["summary"]["android_only"] = len(report["android_only"])
    return report, results


def show(report, path):
    for row in report["controls"]:
        if row["status"] == "excluded":
            continue
        swift = row["ios"]
        match = row.get("android")
        location = f"{swift['file']}:{swift['line']} {swift['component']}"
        if match:
            location += f" -> {match['file']}:{match['line']} {match['component']}"
        detail = row["adapter"] if row["status"] == "ready" else row["reason"]
        print(f"[{row['status']}] {location} ({detail})")
    print("SwiftUI comparison", json.dumps(report["summary"], sort_keys=True))
    if path:
        if path.suffix.lower() != ".json":
            raise ValueError("Use a new .json file for the report")
        with path.open("x", encoding="utf-8") as handle:
            json.dump(report, handle, ensure_ascii=False, indent=2)
            handle.write("\n")
        print("Saved local migration plan", path)
