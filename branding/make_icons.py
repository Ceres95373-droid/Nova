from PIL import Image, ImageDraw
import os

SRC = r"D:\Nova\branding\nova_icon.jpg"
RES = r"D:\Nova\app\src\main\res"
src = Image.open(SRC).convert("RGBA")
# sample a matching adaptive background from the artwork's corners / edges
px = src.resize((64, 64))
samples = [px.getpixel((x, y)) for x in range(2, 8) for y in range(2, 10)]
bg = tuple(sum(c[i] for c in samples) // len(samples) for i in range(3))
bg_hex = "#%02X%02X%02X" % bg
print("adaptive background:", bg_hex)


def rounded(img, radius_frac):
    w, h = img.size
    mask = Image.new("L", (w, h), 0)
    d = ImageDraw.Draw(mask)
    r = int(min(w, h) * radius_frac)
    d.rounded_rectangle([0, 0, w - 1, h - 1], radius=r, fill=255)
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    return out


def circle(img):
    w, h = img.size
    mask = Image.new("L", (w, h), 0)
    d = ImageDraw.Draw(mask)
    d.ellipse([0, 0, w - 1, h - 1], fill=255)
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    out.paste(img, (0, 0), mask)
    return out


def save(img, folder, name):
    d = os.path.join(RES, folder)
    os.makedirs(d, exist_ok=True)
    img.save(os.path.join(d, name), "PNG")

# Legacy + round launcher icons (mipmap-{density}/ic_launcher.png, ic_launcher_round.png)
legacy_sizes = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
for dens, sz in legacy_sizes.items():
    base = src.resize((sz, sz), Image.LANCZOS)
    save(rounded(base, 0.22), f"mipmap-{dens}", "ic_launcher.png")
    save(circle(base), f"mipmap-{dens}", "ic_launcher_round.png")

# Adaptive foreground: 108dp canvas, rounded-square artwork in the safe zone.
fg_sizes = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
for dens, sz in fg_sizes.items():
    canvas = Image.new("RGBA", (sz, sz), (0, 0, 0, 0))
    art_sz = int(round(sz * 0.82))
    art = src.resize((art_sz, art_sz), Image.LANCZOS)
    art = rounded(art, 0.20)
    off = (sz - art_sz) // 2
    canvas.alpha_composite(art, (off, off))
    save(canvas, f"mipmap-{dens}", "ic_launcher_foreground.png")

# Adaptive XML
anydpi = os.path.join(RES, "mipmap-anydpi-v26")
os.makedirs(anydpi, exist_ok=True)
xml = '''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
</adaptive-icon>
'''
for name in ("ic_launcher.xml", "ic_launcher_round.xml"):
    with open(os.path.join(anydpi, name), "w", encoding="utf-8") as f:
        f.write(xml)

# colors.xml with launcher background
colors_path = os.path.join(RES, "values", "colors.xml")
with open(colors_path, "w", encoding="utf-8") as f:
    f.write('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <color name="nova_background">#F8F3EB</color>\n    <color name="ic_launcher_background">%s</color>\n</resources>\n' % bg_hex)
print("icons written")
