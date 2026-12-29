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
WIDTH, HEIGHT, PAD = 412, 892, 24  # a phone, in dp

THEMES = {
    'light': dict(bg='#FBF4EA', card='#F2E8DA', high='#E6D9C7', text='#211B14', dim='#6B5F51', accent='#8A5A1F', on='#FFFFFF',
                  act=['#1F6391', '#2A6E3F', '#7A5900', '#A83B2C'], back='#DCD6CD', edge='#00000022'),
    'dark': dict(bg='#1A1714', card='#28231E', high='#3A332C', text='#EDE3D6', dim='#B8AB9B', accent='#F0BD80', on='#432B0B',
                 act=['#8FC2E8', '#93D3A2', '#E8C77E', '#F2A79B'], back='#0E0C0A', edge='#FFFFFF22'),
    'wire': dict(bg='#FFFFFF', card='#FFFFFF', high='#F0F0F0', text='#222222', dim='#777777', accent='#444444', on='#FFFFFF',
                 act=['#444444'] * 4, back='#F4F4F4', edge='#444444'),
}
colours, WIRE, uid = THEMES['light'], False, 0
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
def text(left, baseline, content, size=15, bold=False, fill=None, anchor='start'):
    align = f' text-anchor="{anchor}"' if anchor != 'start' else ''
    return (f'<text x="{left:g}" y="{baseline:g}" font-family="{FONT}" font-size="{size}" font-weight="{600 if bold else 400}" '
            f'fill="{fill or colours["text"]}"{align} xml:space="preserve">{esc(content)}</text>')


def rect(left, top, width, height, radius=0, fill='none', stroke=None, stroke_width=1, opacity=None):
    outline = f' stroke="{stroke}" stroke-width="{stroke_width}"' if stroke else ''
    see_through = f' opacity="{opacity}"' if opacity is not None else ''
    return f'<rect x="{left:g}" y="{top:g}" width="{width:g}" height="{height:g}" rx="{radius}" fill="{fill}"{outline}{see_through}/>'


def icon(name, left, top, size=24, color=None):
    source = open(os.path.join(RES, f'ic_{name}.xml'), encoding='utf-8').read()
    paths = ''.join(f'<path d="{path}"/>' for path in re.findall(r'pathData="([^"]+)"', source))
    return f'<g transform="translate({left:g},{top:g}) scale({size / 24:g})" fill="{color or colours["text"]}">{paths}</g>'


def group(ident, *parts):
    return f'<g id="{ident}">' + ''.join(parts) + '</g>\n'


def surface(left, top, width, height, radius, fill=None):
    return rect(left, top, width, height, radius, fill or colours['card'], colours['dim'] if WIRE else None)


def tint(left, top, width, height, radius, color, opacity=.16):
    return rect(left, top, width, height, radius, '#FFFFFF', color) if WIRE else rect(left, top, width, height, radius, color, opacity=opacity)


def text_width(content, size):
    return len(content) * size * .56


def photo(left, top, width, height, radius, kind, opacity=1):
    global uid
    uid += 1
    clip = f'<defs><clipPath id="c{uid}"><rect x="{left}" y="{top}" width="{width}" height="{height}" rx="{radius}"/></clipPath>'
    if WIRE:
        return (clip + f'</defs><g clip-path="url(#c{uid})" opacity="{opacity}">' + rect(left, top, width, height, 0, colours['high'])
                + f'<path d="M{left} {top}L{left + width} {top + height}M{left + width} {top}L{left} {top + height}" stroke="#BBBBBB"/></g>' + rect(left, top, width, height, radius, stroke=colours['dim']))
    sky_top, sky_bottom, sun, far, near, scene = PAL[kind]
    across = lambda share: f'{left + share * width:.1f}'
    down = lambda share: f'{top + share * height:.1f}'
    parts = [clip, f'<linearGradient id="s{uid}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{sky_top}"/><stop offset="1" stop-color="{sky_bottom}"/>'
             f'</linearGradient></defs><g clip-path="url(#c{uid})" opacity="{opacity}">', rect(left, top, width, height, 0, f'url(#s{uid})'),
             f'<circle cx="{across(.68)}" cy="{down(.32)}" r="{.1 * min(width, height):.1f}" fill="{sun}"/>']
    if scene == 'hills':
        parts.append(f'<path d="M{across(0)} {down(.62)}Q{across(.25)} {down(.42)} {across(.5)} {down(.6)}T{across(1)} {down(.55)}V{top + height}H{left}Z" fill="{far}"/>')
        parts.append(f'<path d="M{across(0)} {down(.8)}Q{across(.3)} {down(.6)} {across(.6)} {down(.8)}T{across(1)} {down(.74)}V{top + height}H{left}Z" fill="{near}"/>')
    elif scene == 'sea':
        parts.append(rect(left, top + .56 * height, width, .44 * height, 0, far))
        parts.append(f'<path d="M{across(0)} {down(.84)}Q{across(.5)} {down(.7)} {across(1)} {down(.8)}V{top + height}H{left}Z" fill="{near}"/>')
    else:
        parts.append(f'<path d="M{across(0)} {down(.78)}L{across(.25)} {down(.34)}L{across(.45)} {down(.6)}L{across(.66)} {down(.28)}L{across(1)} {down(.72)}V{top + height}H{left}Z" fill="{far}"/>')
        parts.append(f'<path d="M{across(0)} {down(.86)}Q{across(.4)} {down(.7)} {across(1)} {down(.84)}V{top + height}H{left}Z" fill="{near}"/>')
    return ''.join(parts) + '</g>'


# ---------- parts of the app ----------
def pill(centre, top, label, icon_name, fill=None, ink=None, height=56):
    width = text_width(label, 16) + 72
    left = centre - width / 2
    body = rect(left, top, width, height, height / 2, fill or colours['accent'])
    return group('button', body, icon(icon_name, left + 18, top + height / 2 - 11, 22, ink or colours['on']), text(left + 48, top + height / 2 + 6, label, 16, True, ink or colours['on']))


def chip(left, top, on):
    label, ink = ('Subfolders', colours['accent']) if on else ('This folder only', colours['dim'])
    width = text_width(label, 13) + 34
    box = tint(left, top, width, 23, 11.5, colours['accent'], .18) if on else rect(left, top, width, 23, 11.5, stroke=colours['dim'], opacity=.8)
    return box + icon('tree' if on else 'folder', left + 8, top + 3.5, 16, ink) + text(left + 30, top + 16, label, 13, fill=ink)


def folder_card(top, name, count, deep, line, kind):
    done = count == 'Done'
    left = 142 if done else 120
    status = (icon('check', 120, top + 44, 18, colours['dim']) if done else '') + text(left, top + 58, count, 15, fill=colours['dim' if done else 'accent'])
    return group('card-' + name.lower(), surface(16, top, 380, 100, 24), photo(28, top + 12, 76, 76, 16, kind, .5 if done else 1), text(120, top + 34, name, 19, True),
                 status, chip(left + text_width(count, 15) + 10, top + 42, deep), text(120, top + 82, line, 14, fill=colours['dim']),
                 icon('more', 358, top + 38))


def title_bar():
    return group('title', text(20, 82, 'SideSort', 28, True), icon('trash', 368, 60))


def back_bar(title, sub, right=''):
    return group('top-bar', icon('left', 16, 52), text(56, 62, title, 18, True), text(56, 82, sub, 13.5, fill=colours['dim']), right)


def show_all(icon_name):
    return rect(272, 56, 17, 17, 3, stroke=colours['dim'], stroke_width=2) + text(297, 70, 'Show all', 14.5) + icon(icon_name, 372, 52)


def tools(stars):
    star_row = ''.join(icon('star' if index < stars else 'star_off', 113 + index * 40, 742, 26, colours['accent'] if index < stars else colours['dim']) for index in range(5))
    buttons = ''
    for index, (action, label) in enumerate([(LEFT, 'Best'), (KEEP, 'Keep'), (TRASH, 'Trash'), (RIGHT, 'Family')]):
        left = 12 + index * 98
        buttons += tint(left, 784, 90, 68, 20, colours['act'][action]) + icon(ACT_ICON[action], left + 32, 794, 26, colours['act'][action]) + text(left + 45, 840, label, 14, anchor='middle')
    return group('rating', icon('undo', 20, 743), star_row, icon('label', 368, 743)) + group('actions', buttons)


def home_cards():
    return (title_bar() + folder_card(108, 'Camera', '248 new', True, '←  Best     Family  →', 'dusk')
            + folder_card(220, 'Trips', '2 changed', True, '←  Album     Later  →', 'peaks')
            + folder_card(332, 'Downloads', 'Done', False, '←  Best     not set  →', 'sea') + pill(206, 780, 'Add folder', 'add'))


# ---------- screens ----------
def empty():
    return (title_bar() + group('message', icon('image', 162, 330, 88, colours['accent']), text(206, 454, 'Nothing to sort yet', 22, True, anchor='middle'),
            text(206, 482, 'Add a folder of photos to begin.', 16, fill=colours['dim'], anchor='middle')) + pill(206, 508, 'Add folder', 'add'))


def menu():
    sheet_top, parts = 336, []
    rows = [('left', 'Swipe left goes to', 'Pictures/Best', 1), ('right', 'Swipe right goes to', 'Pictures/Family', 1), ('tree', 'Subfolders', 'Included', 1),
            ('label', 'Prefix for this folder', 'Not set', 0), ('star', 'Double-tap in this folder', 'Favourite (5 stars)', 1), None,
            ('copy', 'Find duplicates', 'Exact copies only', 2), ('close', 'Remove from this list', 'The photos stay where they are', 2)]
    top = sheet_top + 84
    for row in rows:
        if row is None:
            parts.append(rect(40, top + 8, 332, 1, 0, colours['dim'], opacity=.4))
            top += 18
            continue
        icon_name, title, value, state = row
        ink = {0: colours['dim'], 1: colours['accent'], 2: colours['text']}[state]
        parts.append(group('row', icon(icon_name, 40, top + 16, 24, ink), text(80, top + 25, title, 17), text(80, top + 45, value, 14, fill=colours['dim'] if state == 2 else ink)))
        if icon_name == 'tree':
            parts.append(group('switch', rect(338, top + 20, 34, 14, 7, colours['accent'], opacity=.5), f'<circle cx="363" cy="{top + 27}" r="10" fill="{colours["accent"]}"/>'))
        top += 56
    return (home_cards() + rect(0, 0, WIDTH, HEIGHT, 0, '#000000', opacity=.15 if WIRE else .5)
            + group('sheet', surface(8, sheet_top, 396, HEIGHT - sheet_top - 34, 28), text(28, sheet_top + 40, 'Camera', 22, True), text(28, sheet_top + 64, 'DCIM/Camera', 15, fill=colours['dim']), *parts))


def sort():
    return (back_bar('IMG_2041.jpg + xmp', '248 left in Camera', show_all('grid')) + group('photo', photo(0, 250, WIDTH, 275, 0, 'dusk')) + tools(4))


def swipe():
    colour = colours['act'][LEFT] if WIRE else '#1F6391'
    veil = '' if WIRE else (f'<defs><linearGradient id="veil" x1="0" x2="1"><stop offset="0" stop-color="{colour}" stop-opacity=".8"/><stop offset=".5" stop-color="#101010" stop-opacity=".5"/>'
                            f'<stop offset="1" stop-color="#000000" stop-opacity=".15"/></linearGradient></defs>' + rect(0, 98, WIDTH, 636, 20, 'url(#veil)'))
    ink = colours['text'] if WIRE else '#FFFFFF'
    return (back_bar('IMG_2041.jpg + xmp', '248 left in Camera', show_all('grid'))
            + group('photo', f'<g transform="translate(-120,0) rotate(-3 206 390)">{photo(0, 250, WIDTH, 275, 0, "dusk")}</g>') + veil
            + group('hint', icon('left', 168, 350, 76, ink), text(206, 458, 'Best', 24, True, ink, 'middle')) + tools(4))


def marks(left, top, stars, prefixed, changed):
    """What double-tap did: a bright star for favourite, star and number for a lower rating, a label for the prefix.
    A pencil marks a kept photo that another program changed."""
    parts = []
    if stars:
        width, fill, ink = (24, colours['accent'], colours['on']) if stars == 5 else (38, colours['text'], colours['bg'])
        parts.append(rect(left, top, width, 24, 12, fill) + icon('star', left + (4 if stars == 5 else 5), top + 4, 16, ink) + ('' if stars == 5 else text(left + 24, top + 17, str(stars), 13, True, ink)))
        left += width + 4
    if prefixed:
        parts.append(rect(left, top, 24, 24, 12, colours['text']) + icon('label', left + 4, top + 4, 16, colours['bg']))
        left += 28
    if changed:
        parts.append(rect(left, top, 24, 24, 12, colours['text']) + icon('changed', left + 4, top + 4, 16, colours['bg']))
    return ''.join(parts)


def tiles(top, items, foot):
    parts = []
    for index, (kind, label, on, *mark) in enumerate(items):
        left, tile_top = 12 + (index % 3) * 131, top + (index // 3) * 142
        if on:
            parts.append(rect(left, tile_top, 126, 112, 16, colours['accent']))
        border = 4 if on else 0
        parts.append(photo(left + border, tile_top + border, 126 - 2 * border, 112 - 2 * border, 14, kind))
        if on:
            parts.append(f'<circle cx="{left + 108}" cy="{tile_top + 18}" r="12" fill="{colours["accent"]}"/>' + icon('check', left + 100, tile_top + 10, 16, colours['on']))
        if mark:
            parts.append(marks(left + 6 + border, tile_top + 82 - border, *mark))
        parts.append(text(left + 4, tile_top + 129, label, 12))
    return group('grid', *parts) + foot


def grid():
    kinds = ['dusk', 'dusk', 'sea', 'sea', 'peaks', 'field', 'mist', 'night', 'night', 'field', 'peaks', 'dusk']
    stars, prefixed, changed = {0: 4, 4: 5, 5: 5, 8: 3}, (2, 5), (3, 8)
    items = [(kind, ('FAV_' if index in prefixed else '') + f'IMG_{2052 - index}.jpg', index in (0, 1, 4), stars.get(index, 0), index in prefixed, index in changed) for index, kind in enumerate(kinds)]
    order = group('sort', surface(12, 98, text_width('Newest first', 16) + 64, 40, 20), icon('sort', 28, 107, 22), text(58, 124, 'Newest first', 16, True))
    left  = WIDTH - 76 - text_width('Select all', 16)
    every = group('select-all', surface(left, 98, text_width('Select all', 16) + 64, 40, 20), icon('check', left + 16, 107, 22), text(left + 46, 124, 'Select all', 16, True))
    return back_bar('3 selected', 'Swipe one, or use the buttons', show_all('image')) + order + every + tiles(148, items, tools(0))


def duplicates():
    def copy_set(top, kind, copies):
        parts = [surface(12, top, 388, 226, 24)]
        for index, (name, folder, extra) in enumerate(copies):
            left, keep = 20 + index * 156, index == 0
            colour = colours['act'][KEEP if keep else TRASH]
            if keep:
                parts.append(tint(left, top + 8, 152, 210, 18, colour))
            parts += [photo(left + 6, top + 14, 140, 112, 14, kind, 1 if keep else .5), icon('check' if keep else 'trash', left + 8, top + 133, 18, colour),
                      text(left + 32, top + 147, ('Keep' if keep else 'Trash') + extra, 14, True, colour), text(left + 6, top + 168, name, 14),
                      text(left + 6, top + 186, folder, 13, fill=colours['dim']), text(left + 6, top + 204, '14 Nov 2026', 13, fill=colours['dim'])]
        return group('set', *parts)
    return (back_bar('Duplicates in Camera', '2 sets. Tap a photo to keep or trash it', icon('undo', 372, 52))
            + copy_set(104, 'dusk', [('IMG_2041.jpg', 'Best', '   ★4'), ('IMG_2041 (1).jpg', 'Camera', '')])
            + copy_set(342, 'peaks', [('IMG_2045.jpg', 'Camera', '   xmp'), ('Copy of 2045.jpg', 'Trip', '')]) + pill(206, 780, 'Move 2 copies to trash  ·  9.4 MB', 'trash'))


def trash():
    items = [('mist', '30 days left', False), ('night', '30 days left', True), ('sea', '28 days left', False), ('field', '12 days left', False)]
    red = colours['act'][TRASH]
    foot = tint(38, 786, 160, 48, 24, red) + pill(118, 786, 'Empty trash', 'trash', 'none', red, 48) + pill(292, 786, 'Restore', 'undo', height=48)
    return back_bar('1 selected', 'Deleted for good after 30 days. Tap photos to select.') + tiles(104, items, foot)


SCREENS = [('1-empty', 'Empty start', empty), ('2-home', 'Cards', home_cards), ('3-card-menu', 'Card menu', menu), ('4-sort', 'Sort one by one', sort),
           ('5-swipe', 'Swipe left', swipe), ('6-grid', 'Sort several', grid), ('7-duplicates', 'Find duplicates', duplicates), ('8-trash', 'Trash', trash)]


# ---------- pages ----------
def phone(left, top, body, scale=1.0):
    global uid
    uid += 1
    return (f'<g transform="translate({left},{top}) scale({scale})"><defs><clipPath id="w{uid}"><rect width="{WIDTH}" height="{HEIGHT}" rx="36"/></clipPath></defs>'
            f'<g clip-path="url(#w{uid})">' + rect(0, 0, WIDTH, HEIGHT, 0, colours['bg']) + body + text(24, 26, '9:41', 13, True)
            + rect(146, HEIGHT - 14, 120, 4, 2, colours['text'], opacity=.6) + '</g>' + rect(0, 0, WIDTH, HEIGHT, 36, stroke=colours['edge'], stroke_width=1.5) + '</g>\n')


def page(path, title, width, height, body):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8') as file:
        file.write(f'<?xml version="1.0" encoding="UTF-8"?>\n<!-- Made by make_screens.py. Do not edit by hand. -->\n<svg xmlns="http://www.w3.org/2000/svg" '
                   f'width="{width}" height="{height}" viewBox="0 0 {width} {height}">\n<title>{esc(title)}</title>\n{rect(0, 0, width, height, 0, colours["back"])}\n{body}</svg>\n')


def flow(path):
    """Every wireframe on one page, with what leads where."""
    scale, gap_across, gap_down, first_row = .55, 170, 110, 100
    phone_width, phone_height = WIDTH * scale, HEIGHT * scale
    cells = {'1-empty': (0, 0), '2-home': (1, 0), '4-sort': (2, 0), '5-swipe': (3, 0), '7-duplicates': (0, 1), '3-card-menu': (1, 1), '6-grid': (2, 1), '8-trash': (3, 1)}
    places = {name: (50 + column * (phone_width + gap_across), first_row + row * (phone_height + gap_down)) for name, (column, row) in cells.items()}
    width, height = 100 + 4 * phone_width + 3 * gap_across, first_row + 2 * phone_height + gap_down + 50
    parts = ['<defs><marker id="arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto"><path d="M0 0L10 5L0 10Z" fill="#222222"/></marker></defs>',
             text(50, 44, 'SideSort: how the screens connect', 24, True)]
    for name, label, draw in SCREENS:
        left, top = places[name]
        parts += [phone(left, top, draw(), scale), text(left + phone_width / 2, top - 10, f'{name[0]}. {label}', 14, True, anchor='middle')]
    for start, end, words in [('1-empty', '2-home', ['Add folder']), ('2-home', '4-sort', ['Tap a card']), ('4-sort', '5-swipe', ['Drag the photo']),
                              ('3-card-menu', '7-duplicates', ['Find duplicates'])]:
        (start_left, start_top), (end_left, _) = places[start], places[end]
        line_start, line_end, top = (start_left + phone_width + 12, end_left - 12, start_top + phone_height / 2) if end_left > start_left else (start_left - 12, end_left + phone_width + 12, start_top + phone_height / 2)
        parts.append(f'<path d="M{line_start:g} {top:g}H{line_end:g}" stroke="#222222" stroke-width="2" marker-end="url(#arrow)"/>')
        parts += [text((line_start + line_end) / 2, top - 12 - 18 * index, line, 14, anchor='middle') for index, line in enumerate(reversed(words))]
    for start, end, words in [('2-home', '3-card-menu', 'Tap ⋮'), ('4-sort', '6-grid', 'Grid button'), ('5-swipe', '8-trash', 'Swipe down')]:
        left, top = places[start][0] + phone_width / 2, places[start][1] + phone_height
        parts += [f'<path d="M{left:g} {top + 12:g}V{top + gap_down - 32:g}" stroke="#222222" stroke-width="2" marker-end="url(#arrow)"/>', text(left + 12, top + 46, words, 14)]
    page(path, 'How the screens connect', round(width), round(height), ''.join(parts))


def app_icon(path):
    """The icon without a background. Recoloured so it shows on both light and dark pages."""
    source = open(os.path.join(RES, 'icon_fg.xml'), encoding='utf-8').read()
    shapes = [(('D9822B' if colour == '2A1C0C' else 'FFF8EE' if colour == 'F0BD80' else colour), shape)
              for colour, shape in re.findall(r'fillColor="#FF(\w{6})" android:pathData="([^"]+)"', source)]
    drawn = ''.join(f'<path d="{shape}" fill="#{colour}"' + (' stroke="#2A1C0C" stroke-width="1.2"' if index in (0, 2) else '') + '/>' for index, (colour, shape) in enumerate(shapes))
    with open(path, 'w', encoding='utf-8') as file:
        file.write('<svg xmlns="http://www.w3.org/2000/svg" width="128" height="128" viewBox="26 26 56 56"><title>SideSort icon</title>'
                   f'<g transform="rotate(-6 54 54)">{drawn}</g></svg>\n')


def png():
    import cairo
    import gi
    gi.require_version('Rsvg', '2.0')
    from gi.repository import Rsvg
    for folder, _, files in os.walk(HERE):
        if os.path.relpath(folder, HERE).startswith('png'):
            continue
        for name in sorted(files):
            if not name.endswith('.svg'):
                continue
            target = os.path.join(HERE, 'png', os.path.relpath(folder, HERE), name[:-4] + '.png')
            os.makedirs(os.path.dirname(target), exist_ok=True)
            svg = Rsvg.Handle.new_from_file(os.path.join(folder, name))
            _, width, height = svg.get_intrinsic_size_in_pixels()
            image = cairo.ImageSurface(cairo.FORMAT_RGB24, int(width), int(height))
            box = Rsvg.Rectangle()
            box.x, box.y, box.width, box.height = 0, 0, width, height
            svg.render_document(cairo.Context(image), box)
            image.write_to_png(target)


def main():
    global colours, WIRE, uid
    for theme, folder in (('light', '.'), ('dark', 'dark'), ('wire', 'wireframes')):
        colours, WIRE = THEMES[theme], theme == 'wire'
        for name, label, draw in SCREENS:
            uid = 0
            page(os.path.join(HERE, folder, name + '.svg'), label, WIDTH + 2 * PAD, HEIGHT + 2 * PAD, phone(PAD, PAD, draw()))
        uid = 0
        if WIRE:
            flow(os.path.join(HERE, folder, '0-flow.svg'))
        else:
            three = ''.join(phone(PAD + index * (WIDTH + PAD), PAD, draw()) for index, draw in enumerate((home_cards, swipe, duplicates)))
            page(os.path.join(HERE, folder, '0-overview.svg'), 'SideSort', 3 * WIDTH + 4 * PAD, HEIGHT + 2 * PAD, three)
    app_icon(os.path.join(HERE, '..', 'icon.svg'))
    if '--png' in sys.argv:
        png()


if __name__ == '__main__':
    main()
