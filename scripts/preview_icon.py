"""
按 ic_launcher_foreground.xml 的几何参数，把图标画成 PNG 预览。

目的：矢量图标没法直接"看"，装到手机上也只看到一张小图。
这里用同一套坐标渲染大图，确认构图、留白、裁剪安全区没问题。

用法：python scripts/preview_icon.py
输出：tmp/icon-preview.png（方形/圆形/安全区三种对照）
      tmp/icon-preview-small.png（桌面实际尺寸）
"""

import math
from PIL import Image, ImageDraw

S = 108          # 矢量 viewport
SCALE = 6
SIZE = S * SCALE

BG = (0, 122, 255)
FG = (255, 255, 255)
SAFE = (255, 80, 80)

# ---- 与 XML 保持一致的几何常量 ----
HUB = (54.0, 54.0)
HUB_R = 6.0
ORBIT = 26.0
SAT_R = 5.0
ANGLES = (-90, 30, 150)
LINE_W = 3.6


def to_px(v):
    return v * SCALE


def circle(d, cx, cy, r, fill=FG):
    d.ellipse([to_px(cx - r), to_px(cy - r), to_px(cx + r), to_px(cy + r)], fill=fill)


def line(d, x1, y1, x2, y2, width, fill=FG):
    d.line([to_px(x1), to_px(y1), to_px(x2), to_px(y2)], fill=fill,
           width=int(round(to_px(width))))
    r = width / 2
    circle(d, x1, y1, r, fill)
    circle(d, x2, y2, r, fill)


def satellite(angle_deg):
    a = math.radians(angle_deg)
    return (HUB[0] + ORBIT * math.cos(a), HUB[1] + ORBIT * math.sin(a))


def render(shape="square", with_safe_zone=False):
    img = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    if shape == "square":
        d.rounded_rectangle([0, 0, SIZE - 1, SIZE - 1], radius=to_px(24), fill=BG)
    else:
        d.ellipse([0, 0, SIZE - 1, SIZE - 1], fill=BG)

    # 引线：从 hub 边缘画到卫星边缘，避免两端粗细不均
    for ang in ANGLES:
        sx, sy = satellite(ang)
        a = math.radians(ang)
        ux, uy = math.cos(a), math.sin(a)
        x1, y1 = HUB[0] + ux * HUB_R, HUB[1] + uy * HUB_R
        x2, y2 = HUB[0] + ux * (ORBIT - SAT_R), HUB[1] + uy * (ORBIT - SAT_R)
        line(d, x1, y1, x2, y2, LINE_W)

    circle(d, HUB[0], HUB[1], HUB_R)
    for ang in ANGLES:
        sx, sy = satellite(ang)
        circle(d, sx, sy, SAT_R)

    if with_safe_zone:
        inset = to_px(18)
        d.ellipse([inset, inset, SIZE - inset, SIZE - inset],
                  outline=SAFE + (220,), width=max(2, SCALE))

    if shape == "circle":
        mask = Image.new("L", (SIZE, SIZE), 0)
        ImageDraw.Draw(mask).ellipse([0, 0, SIZE - 1, SIZE - 1], fill=255)
        img.putalpha(mask)

    return img


square = render("square")
round_img = render("circle")
safe = render("square", with_safe_zone=True)

pad = 40
canvas = Image.new("RGBA", (SIZE * 3 + pad * 4, SIZE + pad * 2), (245, 246, 248, 255))
canvas.paste(square, (pad, pad), square)
canvas.paste(round_img, (pad * 2 + SIZE, pad), round_img)
canvas.paste(safe, (pad * 3 + SIZE * 2, pad), safe)
canvas.save("D:/DeepSeekHarness/tmp/icon-preview.png")

square.resize((144, 144), Image.LANCZOS).save("D:/DeepSeekHarness/tmp/icon-preview-small.png")

# 报告实际占用范围，便于确认是否越界
xs, ys = [], []
for ang in ANGLES:
    sx, sy = satellite(ang)
    xs += [sx - SAT_R, sx + SAT_R]
    ys += [sy - SAT_R, sy + SAT_R]
print(f"外接框: x {min(xs):.1f}..{max(xs):.1f}  y {min(ys):.1f}..{max(ys):.1f}")
print(f"安全区: x 18..90  y 18..90  -> "
      f"{'通过' if min(xs) >= 18 and max(xs) <= 90 and min(ys) >= 18 and max(ys) <= 90 else '越界!'}")
