"""Generates the Syncopoli++ icon: python3 tools/make_icon.py plain app/src/main/res (or "preview" for a PNG sheet)."""
import sys
from PIL import Image, ImageDraw

C1, C2 = (0xF0, 0x62, 0x92), (0xC2, 0x18, 0x5B)   # gradient: pink 300 -> pink 700
W = 6.5  # stroke width in the 108 viewport

# Arrows (108x108 adaptive viewport; keep within the 66dp safe circle, 21..87)
TOP = dict(shaft=((70, 44), (37, 44)), head=((46, 35), (37, 44), (46, 53)))     # points left
BOT = dict(shaft=((38, 64), (71, 64)), head=((62, 55), (71, 64), (62, 73)))     # points right
PLUS = [((79, 26), 4.5), ((90, 26), 4.5)]  # centre, half-length (variant B only)

def arrows_path(a):
    (x1, y1), (x2, y2) = a["shaft"]; (hx1, hy1), (hx2, hy2), (hx3, hy3) = a["head"]
    return f"M{x1},{y1}L{x2},{y2}M{hx1},{hy1}L{hx2},{hy2}L{hx3},{hy3}"

def plus_path(p):
    (cx, cy), h = p
    return f"M{cx-h},{cy}L{cx+h},{cy}M{cx},{cy-h}L{cx},{cy+h}"

def stroke(path, color="#FFFFFFFF", width=W, alpha=None):
    a = f'\n        android:strokeAlpha="{alpha}"' if alpha else ""
    return f'''    <path
        android:pathData="{path}"
        android:strokeColor="{color}"
        android:strokeWidth="{width}"{a}
        android:strokeLineCap="round"
        android:strokeLineJoin="round" />
'''

def fg_paths(plus, color="#FFFFFFFF"):
    s = stroke(arrows_path(TOP), color) + stroke(arrows_path(BOT), color)
    if plus:
        s += "".join(stroke(plus_path(p), color, width=3.5) for p in PLUS)
    return s

def hexc(c): return "#FF%02X%02X%02X" % c

def gradient_rect(rx):
    shape = f"M{rx},0H{108-rx}A{rx},{rx} 0,0 1,108,{rx}V{108-rx}A{rx},{rx} 0,0 1,{108-rx},108H{rx}A{rx},{rx} 0,0 1,0,{108-rx}V{rx}A{rx},{rx} 0,0 1,{rx},0Z" if rx else "M0,0H108V108H0Z"
    return f'''    <path android:pathData="{shape}">
        <aapt:attr name="android:fillColor">
            <gradient
                android:type="linear"
                android:startX="0" android:startY="0"
                android:endX="108" android:endY="108"
                android:startColor="{hexc(C1)}"
                android:endColor="{hexc(C2)}" />
        </aapt:attr>
    </path>
'''

HEAD = '''<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="{s}dp" android:height="{s}dp"
    android:viewportWidth="108" android:viewportHeight="108">
'''

def write_android(res, plus):
    import os
    os.makedirs(f"{res}/drawable", exist_ok=True); os.makedirs(f"{res}/mipmap-anydpi", exist_ok=True)
    open(f"{res}/drawable/ic_launcher_background.xml", "w").write(HEAD.format(s=108) + gradient_rect(0) + "</vector>\n")
    open(f"{res}/drawable/ic_launcher_foreground.xml", "w").write(HEAD.format(s=108) + fg_paths(plus) + "</vector>\n")
    open(f"{res}/drawable/ic_launcher_monochrome.xml", "w").write(HEAD.format(s=108) + fg_paths(plus, "#FF000000") + "</vector>\n")
    # In-app logo: rounded square, cropped to the visible 72dp of the adaptive canvas (18..90).
    logo = HEAD.format(s=48).replace('android:viewportWidth="108" android:viewportHeight="108"',
                                      'android:viewportWidth="72" android:viewportHeight="72"')
    logo += '    <group android:translateX="-18" android:translateY="-18">\n'
    logo += f'''    <path android:pathData="M38,18H70A20,20 0,0 1,90,38V70A20,20 0,0 1,70,90H38A20,20 0,0 1,18,70V38A20,20 0,0 1,38,18Z">
        <aapt:attr name="android:fillColor">
            <gradient android:type="linear" android:startX="18" android:startY="18" android:endX="90" android:endY="90"
                android:startColor="{hexc(C1)}" android:endColor="{hexc(C2)}" />
        </aapt:attr>
    </path>
''' + fg_paths(plus) + "    </group>\n</vector>\n"
    open(f"{res}/drawable/ic_logo.xml", "w").write(logo)
    adaptive = '''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
'''
    for n in ("ic_launcher", "ic_launcher_round"):
        open(f"{res}/mipmap-anydpi/{n}.xml", "w").write(adaptive)

# ---------- preview ----------
def render(plus, size=432, mask="squircle", mono=False):
    k = size / 72 * 4  # supersample; show the 72dp visible area (18..90)
    S = int(72 * k)
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    if mono:
        bg = Image.new("RGBA", (S, S), (0x2B, 0x2F, 0x3A, 255)); fgc = (0xC8, 0xD6, 0xFF, 255)
    else:
        bg = Image.new("RGBA", (S, S))
        px = bg.load()
        for y in range(S):
            for x in range(S):
                t = (x + y) / (2 * S)
                px[x, y] = tuple(int(C1[i] + (C2[i] - C1[i]) * t) for i in range(3)) + (255,)
        fgc = (255, 255, 255, 255)
    m = Image.new("L", (S, S), 0); md = ImageDraw.Draw(m)
    if mask == "circle": md.ellipse((0, 0, S - 1, S - 1), fill=255)
    else: md.rounded_rectangle((0, 0, S - 1, S - 1), radius=int(S * 0.3), fill=255)
    img.paste(bg, (0, 0), m)
    d = ImageDraw.Draw(img)
    T = lambda p: ((p[0] - 18) * k, (p[1] - 18) * k)
    def line(pts, w):
        pts = [T(p) for p in pts]
        for a, b in zip(pts, pts[1:]): d.line([a, b], fill=fgc, width=int(w * k))
        r = w * k / 2
        for x, y in pts: d.ellipse((x - r, y - r, x + r, y + r), fill=fgc)
    for a in (TOP, BOT):
        line(a["shaft"], W); line(a["head"], W)
    if plus:
        for (cx, cy), h in PLUS:
            line([(cx - h, cy), (cx + h, cy)], 3.5); line([(cx, cy - h), (cx, cy + h)], 3.5)
    return img.resize((size, size), Image.LANCZOS)

if __name__ == "__main__":
    if sys.argv[1] == "preview":
        sheet = Image.new("RGBA", (432 * 3 + 80, 432 * 2 + 60), (245, 245, 245, 255))
        for row, plus in enumerate((False, True)):
            for col, (mask, mono) in enumerate((("squircle", False), ("circle", False), ("circle", True))):
                sheet.paste(r := render(plus, mask=mask, mono=mono), (20 + col * 452, 20 + row * 452), r)
        sheet.save("preview.png")
        small = Image.new("RGBA", (300, 80), (30, 30, 35, 255))
        for i, plus in enumerate((False, True)):
            r = render(plus, size=48, mask="circle"); small.paste(r, (20 + i * 150, 16), r)
        small.save("small.png")
    else:
        write_android(sys.argv[2], sys.argv[1] == "plus")
