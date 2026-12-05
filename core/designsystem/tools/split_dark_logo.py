"""Splits the TotoTwende dark logo SVG into layered Android vector drawables.

The opening animation (feature/onboarding IntroScreen) moves the bus, its two tap waves and
the wordmark separately; stacked, the four layers are exactly the dark logo. Run from the
android/ folder after the logo changes (brand guide §8):

    python core/designsystem/tools/split_dark_logo.py         ../web-engine/docs/logo/tototwende-logo-dark.svg core/designsystem/src/main/res/drawable
"""
import re, sys
src, out = sys.argv[1], sys.argv[2]
s = open(src, encoding='utf-8').read()
els = [(m.group(1), dict(re.findall(r'([\w-]+)="([^"]*)"', m.group(2)))) for m in re.finditer(r'<(rect|circle|path)\b([^>]*)/?>', s)]
els = els[1:]  # drop the navy background panel

def rrect(a):
    x, y, w, h = (float(a[k]) for k in ('x', 'y', 'width', 'height')); r = float(a.get('rx', 0))
    f = lambda v: ('%g' % v)
    return (f"M{f(x+r)},{f(y)}h{f(w-2*r)}a{f(r)},{f(r)} 0 0,1 {f(r)},{f(r)}v{f(h-2*r)}a{f(r)},{f(r)} 0 0,1 {f(-r)},{f(r)}"
            f"h{f(-(w-2*r))}a{f(r)},{f(r)} 0 0,1 {f(-r)},{f(-r)}v{f(-(h-2*r))}a{f(r)},{f(r)} 0 0,1 {f(r)},{f(-r)}z")

def circle(a):
    cx, cy, r = (float(a[k]) for k in ('cx', 'cy', 'r'))
    return f"M{cx-r:g},{cy:g}a{r:g},{r:g} 0 1,0 {2*r:g},0a{r:g},{r:g} 0 1,0 {-2*r:g},0z"

def bounds(d):
    xs, ys = [], []
    cx = cy = 0.0
    for cmd, args in re.findall(r'([MLHVQCZAmlhvqcza])([^MLHVQCZAmlhvqcza]*)', d):
        n = [float(v) for v in re.findall(r'-?\d*\.?\d+(?:e-?\d+)?', args)]
        if cmd in 'ML': pts = list(zip(n[0::2], n[1::2]))
        elif cmd == 'Q': pts = list(zip(n[0::2], n[1::2]))
        elif cmd == 'C': pts = list(zip(n[0::2], n[1::2]))
        elif cmd == 'H': pts = [(v, cy) for v in n]
        elif cmd == 'V': pts = [(cx, v) for v in n]
        elif cmd == 'A': pts = [(n[i+5], n[i+6]) for i in range(0, len(n), 7)]
        elif cmd in 'Zz': pts = []
        else: raise SystemExit('relative command in glyph path: ' + cmd)
        for x, y in pts: xs.append(x); ys.append(y)
        if pts: cx, cy = pts[-1]
    return min(xs), min(ys), max(xs), max(ys)

def vd_path(kind, a):
    d = rrect(a) if kind == 'rect' else circle(a) if kind == 'circle' else a['d']
    attrs = [f'android:pathData="{d}"']
    if a.get('fill', '') not in ('', 'none'): attrs.insert(0, f'android:fillColor="{a["fill"]}"')
    if 'stroke' in a:
        attrs += [f'android:strokeColor="{a["stroke"]}"', f'android:strokeWidth="{a["stroke-width"]}"', 'android:strokeLineCap="round"']
    if 'opacity' in a: attrs.append(f'android:fillAlpha="{a["opacity"]}"')
    return '    <path ' + ' '.join(attrs) + ' />'

waves = [e for e in els if e[0] == 'path' and e[1].get('stroke') == '#5FE09A']
text = [e for e in els if e[0] == 'path' and 'stroke' not in e[1]]
bus = [e for e in els if e not in waves and e not in text]
assert len(waves) == 2 and len(text) == 4, (len(waves), len(text))

# Shared viewport: the logo's content box with the clear space trimmed to 8 units.
xmax = max(bounds(e[1]['d'])[2] for e in text)
X0, Y0, X1, Y1 = 4, 12, round(xmax + 8), 176
VW, VH = X1 - X0, Y1 - Y0
# Intrinsic size only (lint: vectors at most 200 dp); screens size the layers themselves.
W_DP = 180
header = '''<?xml version="1.0" encoding="utf-8"?>
<!-- {what}. Generated from docs/logo/tototwende-logo-dark.svg (brand guide v1.0) by
     splitting it into layers that share one viewport, so stacked they are the dark logo.
     Never edit by hand or retype the lettering: core/designsystem/tools/split_dark_logo.py. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{w}dp"
    android:height="{h}dp"
    android:viewportWidth="{vw}"
    android:viewportHeight="{vh}">
    <group android:translateX="{tx}" android:translateY="{ty}">
'''
def write(name, what, items):
    body = '\n'.join('    ' + vd_path(k, a) for k, a in items)
    open(f'{out}/{name}.xml', 'w', encoding='utf-8', newline='\n').write(
        header.format(what=what, w=W_DP, h=round(W_DP * VH / VW, 1), vw=VW, vh=VH, tx=-X0, ty=-Y0) + body + '\n    </group>\n</vector>\n')
write('logo_dark_bus', 'Dark logo layer 1 of 4: the smiling bus without its tap waves', bus)
write('logo_dark_wave_inner', 'Dark logo layer 2 of 4: inner NFC tap wave', [waves[0]])
write('logo_dark_wave_outer', 'Dark logo layer 3 of 4: outer NFC tap wave', [waves[1]])
write('logo_dark_wordmark', 'Dark logo layer 4 of 4: the outlined name and the EELAM endorsement', text)
print('viewport', VW, VH)
