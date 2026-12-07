"""Export en + sw strings to an Excel sheet for a Kiswahili reviewer.

usage: python export_strings.py <android-root> <out.xlsx>
"""
import math
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
from openpyxl.worksheet.datavalidation import DataValidation

ROOT = Path(sys.argv[1])
OUT = Path(sys.argv[2])

MODULES = [
    ("onboarding", "Everyone (first screens)", 1),
    ("parent", "Parents (phone)", 1),
    ("bus", None, None),
]

SCREENS = {
    "intro": "Intro animation", "how": "How TotoTwende works", "chooser": "Choose parent or bus tablet",
    "signin": "Parent sign-in (phone + SMS code)", "privacy": "Privacy summary", "consent": "Trip alerts consent",
    "home": "Home (children)", "history": "Trip history", "state": "Child status words", "withdraw": "Stop trip alerts",
    "account": "Account", "error": "Error messages", "nav": "Navigation (screen reader)",
    "setup": "Tablet setup", "enrol": "Tablet setup: enrolment", "enrolled": "Tablet setup: enrolment",
    "problem": "Tablet check problems", "check": "Tablet check", "tablet": "Tablet check",
    "pill": "Status bar (top of screen)", "start": "Start a trip", "trip": "Trip screen", "tap": "Card tap feedback",
    "taps": "Card tap feedback", "manifest": "Who is on the bus", "rider": "Who is on the bus", "end": "End of trip seat check",
    "finish": "End of trip seat check", "event": "Delay / breakdown / emergency", "reason": "Delay / breakdown / emergency",
    "diag": "Diagnostics", "revoked": "Tablet removed by the school", "coordinator": "Coordinator PIN",
    "pin": "PIN pad", "sync": "Upload queue", "offline": "Offline note", "pending": "Upload queue",
    "battery": "Battery", "location": "Location permission", "allow": "Location permission",
    "notification": "Notification", "menu": "Menu", "undo": "Undo", "simulate": "Developer: simulate tap",
    "server": "Server address (setup)", "direction": "Morning / afternoon",
}

FIELD_TOOL_PREFIXES = {
    "gps", "nfc", "route", "results", "recording", "rec", "record", "recorded", "records", "preset", "cep50",
    "cep95", "chart", "metric", "verdict", "upload", "export", "tool", "accuracy", "simplified", "settings",
    "kv", "value", "col", "attempt", "pass", "saved", "save", "discard", "honest", "conditions", "percent",
    "km", "duration", "stop", "mark", "repeat", "recent", "last", "label", "result", "seconds", "running",
    "row", "so", "new", "next", "no", "missed", "ms", "open", "status", "bus", "home",
}

FIELD_SCREENS = {
    "gps": "GPS accuracy test", "accuracy": "GPS accuracy test", "cep50": "GPS accuracy test",
    "cep95": "GPS accuracy test", "chart": "GPS accuracy test", "verdict": "GPS accuracy test",
    "preset": "GPS accuracy test", "conditions": "GPS accuracy test", "honest": "GPS accuracy test",
    "nfc": "NFC read test", "attempt": "NFC read test", "pass": "NFC read test",
    "route": "Route recording", "recording": "Route recording", "rec": "Route recording",
    "record": "Route recording", "recorded": "Route recording", "records": "Route recording",
    "stop": "Route recording", "mark": "Route recording", "simplified": "Route recording", "km": "Route recording",
    "results": "Saved results and upload", "saved": "Saved results and upload", "save": "Saved results and upload",
    "discard": "Saved results and upload", "export": "Saved results and upload",
    "upload": "Saved results and upload", "settings": "Upload settings", "server": "Upload settings",
}

PLACEHOLDER = re.compile(r"%(\d+\$)?[sd]|%(\d+\$)?\.\d+f")


def clean(text: str) -> str:
    return (text or "").replace("\\'", "'").replace('\\"', '"').replace("\\n", "\n").strip()


def read(path: Path) -> dict:
    out = {}
    if not path.exists():
        return out
    for el in ET.parse(path).getroot():
        name = el.get("name")
        if el.get("translatable") == "false":
            continue
        if el.tag == "string":
            out[name] = ("", clean("".join(el.itertext())))
        elif el.tag == "plurals":
            for item in el.findall("item"):
                out[f"{name} ({item.get('quantity')})"] = ("plural", clean("".join(item.itertext())))
    return out


def audience(module: str, prefix: str):
    if module == "onboarding":
        return "Everyone (first screens)", 1
    if module == "parent":
        return "Parents (phone)", 1
    if prefix in FIELD_TOOL_PREFIXES:
        return "Bus tablet: field tools (EELAM coordinators)", 3
    return "Bus tablet: handler on the bus", 2


def notes(en: str, kind: str) -> str:
    parts = []
    found = PLACEHOLDER.findall(en)
    if PLACEHOLDER.search(en):
        parts.append("Keep the %… markers exactly as they are: the app puts a name, number or time there.")
    if kind == "plural":
        parts.append("Plural form: the app picks this line by number (one / other).")
    return " ".join(parts)


rows = []
for module, _, _ in MODULES:
    base = ROOT / "feature" / module / "src" / "main" / "res"
    en = read(base / "values" / "strings.xml")
    sw = read(base / "values-sw" / "strings.xml")
    for key, (kind, text) in en.items():
        prefix = key.split("_", 1)[0]
        who, prio = audience(module, prefix)
        screen = SCREENS.get(prefix) if prio < 3 else FIELD_SCREENS.get(prefix, "Field tools")
        screen = screen or "Bus tablet (general)"
        limit = max(len(text) + 6, math.ceil(len(text) * 1.35))
        rows.append([prio, who, screen, key, text, sw.get(key, ("", ""))[1], "", "", limit, notes(text, kind)])

rows.sort(key=lambda r: (r[0], r[1], r[2], r[3]))

wb = Workbook()
guide = wb.active
guide.title = "How to use"
lines = [
    ("TotoTwende app: Kiswahili review", True),
    ("", False),
    ("Thank you for checking the Kiswahili in the TotoTwende app. TotoTwende tells parents when their child gets on and off the school bus, and helps the bus handler count children.", False),
    ("", False),
    ("What to do, on the Strings sheet:", True),
    ("1. Read the English and the current Kiswahili draft on each row.", False),
    ("2. If the draft is good, choose OK in the Status column.", False),
    ("3. If not, write your Kiswahili in the Your Kiswahili column and choose Changed.", False),
    ("4. Keep it about as short as the English. The Max characters column is a guide: buttons and titles must fit on a phone screen.", False),
    ("5. Keep markers like %1$s or %1$d exactly as they are. The app puts a child's name, a number or a time there.", False),
    ("6. Use everyday Kiswahili that parents in the pilot area use, not formal or official wording.", False),
    ("", False),
    ("Priority:", True),
    ("1 = Parents and first screens: please do these first.", False),
    ("2 = Bus handler on the bus tablet.", False),
    ("3 = Field tools used only by EELAM coordinators: lowest priority.", False),
    ("", False),
    ("Words to keep the same everywhere: card (kadi), bus (basi), trip (safari), stop (kituo), handler, school (shule).", False),
    ("Please do not use the word 'absent' or a translation of it anywhere.", False),
    ("If a sentence is unclear, write your question in the Comments column.", False),
]
for i, (text, bold) in enumerate(lines, start=1):
    c = guide.cell(row=i, column=1, value=text)
    c.font = Font(bold=bold, size=14 if i == 1 else 11)
    c.alignment = Alignment(wrap_text=True, vertical="top")
guide.column_dimensions["A"].width = 110

ws = wb.create_sheet("Strings")
headers = ["Priority", "Who reads it", "Screen", "Key (do not change)", "English", "Kiswahili draft",
           "Your Kiswahili", "Status", "Max characters", "Notes", "Comments"]
ws.append(headers)
for r in rows:
    ws.append(r + [""])
head_fill = PatternFill("solid", fgColor="1E2A4A")
for c in ws[1]:
    c.font = Font(bold=True, color="FFFFFF")
    c.fill = head_fill
    c.alignment = Alignment(wrap_text=True, vertical="center")
widths = [9, 26, 26, 30, 50, 50, 50, 11, 11, 36, 30]
for i, w in enumerate(widths, start=1):
    ws.column_dimensions[ws.cell(row=1, column=i).column_letter].width = w
edit_fill = PatternFill("solid", fgColor="FFF7D6")
for row in ws.iter_rows(min_row=2):
    for c in row:
        c.alignment = Alignment(wrap_text=True, vertical="top")
    row[6].fill = edit_fill
    row[7].fill = edit_fill
    row[10].fill = edit_fill
dv = DataValidation(type="list", formula1='"OK,Changed,Question"', allow_blank=True)
ws.add_data_validation(dv)
dv.add(f"H2:H{ws.max_row}")
ws.freeze_panes = "E2"
ws.auto_filter.ref = ws.dimensions

wb.save(OUT)
by_prio = {}
for r in rows:
    by_prio[r[0]] = by_prio.get(r[0], 0) + 1
missing = sum(1 for r in rows if not r[5])
print(f"{len(rows)} rows, by priority {by_prio}, missing Kiswahili {missing}")
