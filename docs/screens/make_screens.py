#!/usr/bin/env python3
"""Draws SideSort's mockups (light and dark) and wireframes as SVG.

  python3 docs/screens/make_screens.py          every SVG
  python3 docs/screens/make_screens.py --png    also PNGs (needs python3-gi, gir1.2-rsvg-2.0, python3-gi-cairo)

Colours match Ui.java and icons are read from res/drawable, so the drawings follow the app.
The layout helpers and photo scenes follow the style of Winnow's make_screens.py. Never edit the SVGs by hand.
"""
import os
import re
import sys
from html import escape as esc

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, '..', '..', 'res', 'drawable')
FONT = "Roboto, Inter, 'Noto Sans', sans-serif"
W, H, PAD = 412, 892, 24  # a phone, in dp

THEMES = {
    'light': dict(bg='#FBF4EA', card='#F2E8DA', high='#E6D9C7', text='#211B14', dim='#6B5F51', accent='#8A5A1F', on='#FFFFFF',
                  act=['#1F6391', '#2A6E3F', '#7A5900', '#A83B2C'], back='#DCD6CD', edge='#00000022'),
    'dark': dict(bg='#1A1714', card='#28231E', high='#3A332C', text='#EDE3D6', dim='#B8AB9B', accent='#F0BD80', on='#432B0B',
                 act=['#8FC2E8', '#93D3A2', '#E8C77E', '#F2A79B'], back='#0E0C0A', edge='#FFFFFF22'),
    'wire': dict(bg='#FFFFFF', card='#FFFFFF', high='#F0F0F0', text='#222222', dim='#777777', accent='#444444', on='#FFFFFF',
                 act=['#444444'] * 4, back='#F4F4F4', edge='#444444'),
}
C, WIRE, uid = THEMES['light'], False, 0
LEFT, RIGHT, KEEP, TRASH = range(4)
ACT_ICON = ['left', 'right', 'check', 'trash']

PAL = {  # sky top, sky bottom, sun, far, near, scene
    'dusk': ('#6B3F8F', '#E8916B', '#FFD166', '#8C4A7C', '#3A2148', 'hills'),
    'sea': ('#7CC4EA', '#FCE3B4', '#FFF3C4', '#2E86AB', '#E9C893', 'sea'),
    'peaks': ('#8EC5F0', '#DDEEFB', '#FFF6D5', '#8AA0B8', '#4F6B57', 'peaks'),
    'field': ('#F6C667', '#FCE9B8', '#FFFFFF', '#9BB55A', '#55752F', 'hills'),
    'night': ('#101A3A', '#3C4A7A', '#F5F0D8', '#26335E', '#0B1026', 'peaks'),
    'mist': ('#B9C7CF', '#E9EEF0', '#FFFFFF', '#93A9A6', '#58706C', 'hills'),
}


# ---------- primitives ----------
def T(x, y, s, size=15, bold=False, fill=None, anchor='start'):
    a = f' text-anchor="{anchor}"' if anchor != 'start' else ''
    return (f'<text x="{x:g}" y="{y:g}" font-family="{FONT}" font-size="{size}" font-weight="{600 if bold else 400}" '
            f'fill="{fill or C["text"]}"{a} xml:space="preserve">{esc(s)}</text>')


def R(x, y, w, h, r=0, fill='none', stroke=None, sw=1, op=None):
    s = f' stroke="{stroke}" stroke-width="{sw}"' if stroke else ''
    o = f' opacity="{op}"' if op is not None else ''
    return f'<rect x="{x:g}" y="{y:g}" width="{w:g}" height="{h:g}" rx="{r}" fill="{fill}"{s}{o}/>'


def icon(name, x, y, size=24, color=None):
    s = open(os.path.join(RES, f'ic_{name}.xml'), encoding='utf-8').read()
    paths = ''.join(f'<path d="{d}"/>' for d in re.findall(r'pathData="([^"]+)"', s))
    return f'<g transform="translate({x:g},{y:g}) scale({size / 24:g})" fill="{color or C["text"]}">{paths}</g>'


def G(ident, *parts):
    return f'<g id="{ident}">' + ''.join(parts) + '</g>\n'


def surface(x, y, w, h, r, fill=None):
    return R(x, y, w, h, r, fill or C['card'], C['dim'] if WIRE else None)


def tint(x, y, w, h, r, color, a=.16):
    return R(x, y, w, h, r, '#FFFFFF', color) if WIRE else R(x, y, w, h, r, color, op=a)


def tw(s, size):
    return len(s) * size * .56


def photo(x, y, w, h, r, kind, op=1):
    global uid
    uid += 1
    clip = f'<defs><clipPath id="c{uid}"><rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}"/></clipPath>'
    if WIRE:
        return (clip + f'</defs><g clip-path="url(#c{uid})" opacity="{op}">' + R(x, y, w, h, 0, C['high'])
                + f'<path d="M{x} {y}L{x + w} {y + h}M{x + w} {y}L{x} {y + h}" stroke="#BBBBBB"/></g>' + R(x, y, w, h, r, stroke=C['dim']))
    s1, s2, sun, far, near, scene = PAL[kind]
    px = lambda a: f'{x + a * w:.1f}'
    py = lambda b: f'{y + b * h:.1f}'
    o = [clip, f'<linearGradient id="s{uid}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{s1}"/><stop offset="1" stop-color="{s2}"/>'
         f'</linearGradient></defs><g clip-path="url(#c{uid})" opacity="{op}">', R(x, y, w, h, 0, f'url(#s{uid})'),
         f'<circle cx="{px(.68)}" cy="{py(.32)}" r="{.1 * min(w, h):.1f}" fill="{sun}"/>']
    if scene == 'hills':
        o.append(f'<path d="M{px(0)} {py(.62)}Q{px(.25)} {py(.42)} {px(.5)} {py(.6)}T{px(1)} {py(.55)}V{y + h}H{x}Z" fill="{far}"/>')
        o.append(f'<path d="M{px(0)} {py(.8)}Q{px(.3)} {py(.6)} {px(.6)} {py(.8)}T{px(1)} {py(.74)}V{y + h}H{x}Z" fill="{near}"/>')
    elif scene == 'sea':
        o.append(R(x, y + .56 * h, w, .44 * h, 0, far))
        o.append(f'<path d="M{px(0)} {py(.84)}Q{px(.5)} {py(.7)} {px(1)} {py(.8)}V{y + h}H{x}Z" fill="{near}"/>')
    else:
        o.append(f'<path d="M{px(0)} {py(.78)}L{px(.25)} {py(.34)}L{px(.45)} {py(.6)}L{px(.66)} {py(.28)}L{px(1)} {py(.72)}V{y + h}H{x}Z" fill="{far}"/>')
        o.append(f'<path d="M{px(0)} {py(.86)}Q{px(.4)} {py(.7)} {px(1)} {py(.84)}V{y + h}H{x}Z" fill="{near}"/>')
    return ''.join(o) + '</g>'


# ---------- parts of the app ----------
def pill(cx, y, label, ic, fill=None, ink=None, h=56):
    w = tw(label, 16) + 72
    x = cx - w / 2
    body = R(x, y, w, h, h / 2, fill or C['accent'])
    return G('button', body, icon(ic, x + 18, y + h / 2 - 11, 22, ink or C['on']), T(x + 48, y + h / 2 + 6, label, 16, True, ink or C['on']))


def chip(x, y, on):
    s, ink = ('Subfolders', C['accent']) if on else ('No subfolders', C['dim'])
    w = tw(s, 13) + 34
    box = tint(x, y, w, 23, 11.5, C['accent'], .18) if on else R(x, y, w, 23, 11.5, stroke=C['dim'], op=.8)
    return box + icon('tree' if on else 'folder', x + 8, y + 3.5, 16, ink) + T(x + 30, y + 16, s, 13, fill=ink)


def folder_card(y, name, count, deep, line, kind):
    return G('card-' + name.lower(), surface(16, y, 380, 100, 24), photo(28, y + 12, 76, 76, 16, kind), T(120, y + 34, name, 19, True),
             T(120, y + 58, count, 15, fill=C['accent']), chip(120 + tw(count, 15) + 10, y + 42, deep), T(120, y + 82, line, 14, fill=C['dim']),
             icon('more', 358, y + 38))


def title_bar():
    return G('title', T(20, 82, 'SideSort', 28, True), icon('trash', 368, 60))


def back_bar(title, sub, right=''):
    return G('top-bar', icon('left', 16, 52), T(56, 62, title, 18, True), T(56, 82, sub, 13.5, fill=C['dim']), right)


def show_all(ic):
    return R(272, 56, 17, 17, 3, stroke=C['dim'], sw=2) + T(297, 70, 'Show all', 14.5) + icon(ic, 372, 52)


def tools(stars):
    s = ''.join(icon('star' if i < stars else 'star_off', 113 + i * 40, 742, 26, C['accent'] if i < stars else C['dim']) for i in range(5))
    b = ''
    for i, (a, label) in enumerate([(LEFT, 'Best'), (KEEP, 'Keep'), (TRASH, 'Trash'), (RIGHT, 'Family')]):
        x = 12 + i * 98
        b += tint(x, 784, 90, 68, 20, C['act'][a]) + icon(ACT_ICON[a], x + 32, 794, 26, C['act'][a]) + T(x + 45, 840, label, 14, anchor='middle')
    return G('rating', icon('undo', 20, 743), s, icon('label', 368, 743)) + G('actions', b)


def home_cards():
    return (title_bar() + folder_card(108, 'Camera', '248 new', True, '←  Best     Family  →', 'dusk')
            + folder_card(220, 'Trips', '36 new', True, '←  Album     Later  →', 'peaks')
            + folder_card(332, 'Downloads', 'All done', False, '←  Best     not set  →', 'sea') + pill(206, 780, 'Add folder', 'add'))


# ---------- screens ----------
def empty():
    return (title_bar() + G('message', icon('image', 162, 330, 88, C['accent']), T(206, 454, 'Nothing to sort yet', 22, True, anchor='middle'),
            T(206, 482, 'Add a folder of photos to begin.', 16, fill=C['dim'], anchor='middle')) + pill(206, 508, 'Add folder', 'add'))


def menu():
    y0, o = 336, []
    rows = [('left', 'Swipe left goes to', 'Pictures/Best', 1), ('right', 'Swipe right goes to', 'Pictures/Family', 1), ('tree', 'Subfolders', 'Included', 1),
            ('label', 'Prefix for this folder', 'Not set', 0), ('star', 'Double-tap in this folder', 'Favourite (5 stars)', 1), None,
            ('copy', 'Find duplicates', 'Exact copies only', 2), ('close', 'Remove from this list', 'The photos stay where they are', 2)]
    y = y0 + 84
    for r in rows:
        if r is None:
            o.append(R(40, y + 8, 332, 1, 0, C['dim'], op=.4))
            y += 18
            continue
        ic, a, b, state = r
        ink = {0: C['dim'], 1: C['accent'], 2: C['text']}[state]
        o.append(G('row', icon(ic, 40, y + 16, 24, ink), T(80, y + 25, a, 17), T(80, y + 45, b, 14, fill=C['dim'] if state == 2 else ink)))
        if ic == 'tree':
            o.append(G('switch', R(338, y + 20, 34, 14, 7, C['accent'], op=.5), f'<circle cx="363" cy="{y + 27}" r="10" fill="{C["accent"]}"/>'))
        y += 56
    return (home_cards() + R(0, 0, W, H, 0, '#000000', op=.15 if WIRE else .5)
            + G('sheet', surface(8, y0, 396, H - y0 - 34, 28), T(28, y0 + 40, 'Camera', 22, True), T(28, y0 + 64, 'DCIM/Camera', 15, fill=C['dim']), *o))


def sort():
    return (back_bar('IMG_2041.jpg + xmp', '248 left in Camera', show_all('grid')) + G('photo', photo(0, 250, W, 275, 0, 'dusk')) + tools(4))


def swipe():
    a = C['act'][LEFT] if WIRE else '#1F6391'
    veil = '' if WIRE else (f'<defs><linearGradient id="veil" x1="0" x2="1"><stop offset="0" stop-color="{a}" stop-opacity=".8"/><stop offset=".5" stop-color="#101010" stop-opacity=".5"/>'
                            f'<stop offset="1" stop-color="#000000" stop-opacity=".15"/></linearGradient></defs>' + R(0, 98, W, 636, 20, 'url(#veil)'))
    ink = C['text'] if WIRE else '#FFFFFF'
    return (back_bar('IMG_2041.jpg + xmp', '248 left in Camera', show_all('grid'))
            + G('photo', f'<g transform="translate(-120,0) rotate(-3 206 390)">{photo(0, 250, W, 275, 0, "dusk")}</g>') + veil
            + G('hint', icon('left', 168, 350, 76, ink), T(206, 458, 'Best', 24, True, ink, 'middle')) + tools(4))


def marks(x, y, stars, prefixed):
    """What double-tap did: a bright star for favourite, star and number for a lower rating, a label for the prefix."""
    o = []
    if stars:
        w, fill, ink = (24, C['accent'], C['on']) if stars == 5 else (38, C['text'], C['bg'])
        o.append(R(x, y, w, 24, 12, fill) + icon('star', x + (4 if stars == 5 else 5), y + 4, 16, ink) + ('' if stars == 5 else T(x + 24, y + 17, str(stars), 13, True, ink)))
        x += w + 4
    if prefixed:
        o.append(R(x, y, 24, 24, 12, C['text']) + icon('label', x + 4, y + 4, 16, C['bg']))
    return ''.join(o)


def tiles(y, items, foot):
    o = []
    for i, (kind, label, on, *m) in enumerate(items):
        x, ty = 12 + (i % 3) * 131, y + (i // 3) * 142
        if on:
            o.append(R(x, ty, 126, 112, 16, C['accent']))
        p = 4 if on else 0
        o.append(photo(x + p, ty + p, 126 - 2 * p, 112 - 2 * p, 14, kind))
        if on:
            o.append(f'<circle cx="{x + 108}" cy="{ty + 18}" r="12" fill="{C["accent"]}"/>' + icon('check', x + 100, ty + 10, 16, C['on']))
        if m:
            o.append(marks(x + 6 + p, ty + 82 - p, *m))
        o.append(T(x + 4, ty + 129, label, 12))
    return G('grid', *o) + foot


def grid():
    k = ['dusk', 'dusk', 'sea', 'sea', 'peaks', 'field', 'mist', 'night', 'night', 'field', 'peaks', 'dusk']
    stars, prefixed = {0: 4, 4: 5, 5: 5, 8: 3}, (2, 5)
    items = [(v, ('FAV_' if i in prefixed else '') + f'IMG_{2052 - i}.jpg', i in (0, 1, 4), stars.get(i, 0), i in prefixed) for i, v in enumerate(k)]
    order = G('sort', surface(12, 98, tw('Newest first', 16) + 64, 40, 20), icon('sort', 28, 107, 22), T(58, 124, 'Newest first', 16, True))
    return back_bar('3 selected', 'Swipe one, or use the buttons', show_all('image')) + order + tiles(148, items, tools(0))


def duplicates():
    def group(y, kind, copies):
        o = [surface(12, y, 388, 226, 24)]
        for i, (name, folder, extra) in enumerate(copies):
            x, keep = 20 + i * 156, i == 0
            col = C['act'][KEEP if keep else TRASH]
            if keep:
                o.append(tint(x, y + 8, 152, 210, 18, col))
            o += [photo(x + 6, y + 14, 140, 112, 14, kind, 1 if keep else .5), icon('check' if keep else 'trash', x + 8, y + 133, 18, col),
                  T(x + 32, y + 147, ('Keep' if keep else 'Trash') + extra, 14, True, col), T(x + 6, y + 168, name, 14),
                  T(x + 6, y + 186, folder, 13, fill=C['dim']), T(x + 6, y + 204, '14 Nov 2026', 13, fill=C['dim'])]
        return G('set', *o)
    return (back_bar('Duplicates in Camera', '2 sets. Tap a photo to keep or trash it', icon('undo', 372, 52))
            + group(104, 'dusk', [('IMG_2041.jpg', 'Best', '   ★4'), ('IMG_2041 (1).jpg', 'Camera', '')])
            + group(342, 'peaks', [('IMG_2045.jpg', 'Camera', '   xmp'), ('Copy of 2045.jpg', 'Trip', '')]) + pill(206, 780, 'Move 2 copies to trash  ·  9.4 MB', 'trash'))


def trash():
    items = [('mist', '30 days left', False), ('night', '30 days left', True), ('sea', '28 days left', False), ('field', '12 days left', False)]
    red = C['act'][TRASH]
    foot = tint(38, 786, 160, 48, 24, red) + pill(118, 786, 'Empty trash', 'trash', 'none', red, 48) + pill(292, 786, 'Restore', 'undo', h=48)
    return back_bar('1 selected', 'Deleted for good after 30 days. Tap photos to select.') + tiles(104, items, foot)


SCREENS = [('1-empty', 'Empty start', empty), ('2-home', 'Cards', home_cards), ('3-card-menu', 'Card menu', menu), ('4-sort', 'Sort one by one', sort),
           ('5-swipe', 'Swipe left', swipe), ('6-grid', 'Sort several', grid), ('7-duplicates', 'Find duplicates', duplicates), ('8-trash', 'Trash', trash)]


# ---------- pages ----------
def phone(x, y, body, scale=1.0):
    global uid
    uid += 1
    return (f'<g transform="translate({x},{y}) scale({scale})"><defs><clipPath id="w{uid}"><rect width="{W}" height="{H}" rx="36"/></clipPath></defs>'
            f'<g clip-path="url(#w{uid})">' + R(0, 0, W, H, 0, C['bg']) + body + T(24, 26, '9:41', 13, True)
            + R(146, H - 14, 120, 4, 2, C['text'], op=.6) + '</g>' + R(0, 0, W, H, 36, stroke=C['edge'], sw=1.5) + '</g>\n')


def page(path, title, w, h, body):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8') as f:
        f.write(f'<?xml version="1.0" encoding="UTF-8"?>\n<!-- Made by make_screens.py. Do not edit by hand. -->\n<svg xmlns="http://www.w3.org/2000/svg" '
                f'width="{w}" height="{h}" viewBox="0 0 {w} {h}">\n<title>{esc(title)}</title>\n{R(0, 0, w, h, 0, C["back"])}\n{body}</svg>\n')


def flow(path):
    """Every wireframe on one page, with what leads where."""
    s, gx, gy, top = .55, 170, 110, 100
    pw, ph = W * s, H * s
    at = {'1-empty': (0, 0), '2-home': (1, 0), '4-sort': (2, 0), '5-swipe': (3, 0), '7-duplicates': (0, 1), '3-card-menu': (1, 1), '6-grid': (2, 1), '8-trash': (3, 1)}
    pos = {k: (50 + c * (pw + gx), top + r * (ph + gy)) for k, (c, r) in at.items()}
    w, h = 100 + 4 * pw + 3 * gx, top + 2 * ph + gy + 50
    o = ['<defs><marker id="arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto"><path d="M0 0L10 5L0 10Z" fill="#222222"/></marker></defs>',
         T(50, 44, 'SideSort: how the screens connect', 24, True)]
    for name, label, draw in SCREENS:
        x, y = pos[name]
        o += [phone(x, y, draw(), s), T(x + pw / 2, y - 10, f'{name[0]}. {label}', 14, True, anchor='middle')]
    for a, b, words in [('1-empty', '2-home', ['Add folder']), ('2-home', '4-sort', ['Tap a card']), ('4-sort', '5-swipe', ['Drag the photo']),
                        ('3-card-menu', '7-duplicates', ['Find duplicates'])]:
        (ax, ay), (bx, _) = pos[a], pos[b]
        x1, x2, y = (ax + pw + 12, bx - 12, ay + ph / 2) if bx > ax else (ax - 12, bx + pw + 12, ay + ph / 2)
        o.append(f'<path d="M{x1:g} {y:g}H{x2:g}" stroke="#222222" stroke-width="2" marker-end="url(#arrow)"/>')
        o += [T((x1 + x2) / 2, y - 12 - 18 * i, t, 14, anchor='middle') for i, t in enumerate(reversed(words))]
    for a, b, words in [('2-home', '3-card-menu', 'Tap ⋮'), ('4-sort', '6-grid', 'Grid button'), ('5-swipe', '8-trash', 'Swipe down')]:
        x, y = pos[a][0] + pw / 2, pos[a][1] + ph
        o += [f'<path d="M{x:g} {y + 12:g}V{y + gy - 32:g}" stroke="#222222" stroke-width="2" marker-end="url(#arrow)"/>', T(x + 12, y + 46, words, 14)]
    page(path, 'How the screens connect', round(w), round(h), ''.join(o))


def app_icon(path):
    """The icon without a background. Recoloured so it shows on both light and dark pages."""
    s = open(os.path.join(RES, 'icon_fg.xml'), encoding='utf-8').read()
    shapes = [(('D9822B' if c == '2A1C0C' else 'FFF8EE' if c == 'F0BD80' else c), d)
              for c, d in re.findall(r'fillColor="#FF(\w{6})" android:pathData="([^"]+)"', s)]
    p = ''.join(f'<path d="{d}" fill="#{c}"' + (' stroke="#2A1C0C" stroke-width="1.2"' if i in (0, 2) else '') + '/>' for i, (c, d) in enumerate(shapes))
    with open(path, 'w', encoding='utf-8') as f:
        f.write('<svg xmlns="http://www.w3.org/2000/svg" width="128" height="128" viewBox="26 26 56 56"><title>SideSort icon</title>'
                f'<g transform="rotate(-6 54 54)">{p}</g></svg>\n')


def png():
    import cairo
    import gi
    gi.require_version('Rsvg', '2.0')
    from gi.repository import Rsvg
    for d, _, files in os.walk(HERE):
        if os.path.relpath(d, HERE).startswith('png'):
            continue
        for f in sorted(files):
            if not f.endswith('.svg'):
                continue
            out = os.path.join(HERE, 'png', os.path.relpath(d, HERE), f[:-4] + '.png')
            os.makedirs(os.path.dirname(out), exist_ok=True)
            svg = Rsvg.Handle.new_from_file(os.path.join(d, f))
            _, w, h = svg.get_intrinsic_size_in_pixels()
            img = cairo.ImageSurface(cairo.FORMAT_RGB24, int(w), int(h))
            box = Rsvg.Rectangle()
            box.x, box.y, box.width, box.height = 0, 0, w, h
            svg.render_document(cairo.Context(img), box)
            img.write_to_png(out)


def main():
    global C, WIRE, uid
    for theme, folder in (('light', '.'), ('dark', 'dark'), ('wire', 'wireframes')):
        C, WIRE = THEMES[theme], theme == 'wire'
        for name, label, draw in SCREENS:
            uid = 0
            page(os.path.join(HERE, folder, name + '.svg'), label, W + 2 * PAD, H + 2 * PAD, phone(PAD, PAD, draw()))
        uid = 0
        if WIRE:
            flow(os.path.join(HERE, folder, '0-flow.svg'))
        else:
            three = ''.join(phone(PAD + i * (W + PAD), PAD, d()) for i, d in enumerate((home_cards, swipe, duplicates)))
            page(os.path.join(HERE, folder, '0-overview.svg'), 'SideSort', 3 * W + 4 * PAD, H + 2 * PAD, three)
    app_icon(os.path.join(HERE, '..', 'icon.svg'))
    if '--png' in sys.argv:
        png()


if __name__ == '__main__':
    main()
