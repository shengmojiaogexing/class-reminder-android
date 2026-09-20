#!/usr/bin/env python3
# -*- coding: utf-8 -*-
# SPDX-License-Identifier: GPL-3.0-or-later
# SPDX-FileCopyrightText: 2026 Zhuang Ze
"""生成「上课提醒」全套安卓图标资源（在仓库根目录运行：python3 tools/gen_icon.py）。
概念：白底课表卡片 + 琥珀色表头 + 深蓝「课」字 + 红色提醒铃徽章，蓝色渐变底。
"""
import os, math
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BASE = os.path.join(ROOT, "app", "src", "main", "res")
N = 10          # 108dp -> 1080px 基准
S = 108 * N     # 1080
SS = 4          # 超采样倍数

BLUE_TOP = (30, 58, 138)      # #1E3A8A
BLUE_BOT = (37, 99, 235)      # #2563EB
AMBER = (245, 158, 11)        # #F59E0B
RED = (220, 38, 38)           # #DC2626
INK = (30, 58, 138)
WHITE = (255, 255, 255)


def load_font(size):
    """尽量取到最粗的中文字体。"""
    cands = [
        ("/System/Library/Fonts/PingFang.ttc", 8),   # PingFang SC Semibold
        ("/System/Library/Fonts/PingFang.ttc", 6),
        ("/System/Library/Fonts/STHeiti Medium.ttc", 0),
        ("/System/Library/Fonts/Hiragino Sans GB.ttc", 1),
    ]
    for path, idx in cands:
        for i in (idx, 0):
            try:
                return ImageFont.truetype(path, size, index=i)
            except Exception:
                continue
    return ImageFont.load_default()


def rounded_mask(size, radius):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, size - 1, size - 1], radius=radius, fill=255)
    return m


def vgrad(size, c1, c2):
    """对角渐变。"""
    w, h = size
    top = Image.new("RGB", (w, 1))
    for x in range(w):
        t = x / max(w - 1, 1)
        top.putpixel((x, 0), tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(3)))
    img = top.resize((w, h))
    d = ImageDraw.Draw(img, "RGBA")
    # 右上角柔光
    glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([w * 0.45, -h * 0.35, w * 1.35, h * 0.55], fill=(255, 255, 255, 34))
    return Image.alpha_composite(img.convert("RGBA"), glow.filter(__import__("PIL.ImageFilter", fromlist=["x"]).GaussianBlur(w // 6)))


def draw_bell(dr, cx, cy, s, color, ss=1):
    """经典铃铛轮廓。s=铃铛半宽，cy 为整体中心。"""
    u = s * ss
    top = cy - 0.95 * s
    bot = cy + 0.62 * s
    pts = []
    steps = 120
    for i in range(steps + 1):
        t = i / steps
        hw = (0.17 + 0.83 * (t ** 2.1)) * s
        pts.append((cx - hw, top + (bot - top) * t))
    for i in range(steps, -1, -1):
        t = i / steps
        hw = (0.17 + 0.83 * (t ** 2.1)) * s
        pts.append((cx + hw, top + (bot - top) * t))
    # 顶部提手
    dr.ellipse([cx - 0.11 * s, top - 0.30 * s, cx + 0.11 * s, top - 0.06 * s], fill=color)
    # 铃身
    dr.polygon(pts, fill=color)
    # 底部外扩唇边
    dr.rounded_rectangle([cx - 1.02 * s, bot - 0.05 * s, cx + 1.02 * s, bot + 0.20 * s],
                         radius=0.12 * s, fill=color)
    # 铃舌
    dr.ellipse([cx - 0.20 * s, bot + 0.20 * s, cx + 0.20 * s, bot + 0.60 * s], fill=color)


def make_background(px):
    img = vgrad((px, px), BLUE_TOP, BLUE_BOT)
    # 细斜纹理，避免大面积纯色单调
    d = ImageDraw.Draw(img, "RGBA")
    step = px // 9
    for k in range(-2, 10):
        d.line([(k * step, 0), (k * step + px, px)], fill=(255, 255, 255, 10), width=max(1, px // 260))
    return img


def make_foreground(px, glyph=True, bell=True):
    """透明底前景：课表卡片 + 铃铛徽章。"""
    scale = px / S
    img = Image.new("RGBA", (px * 1, px * 1), (0, 0, 0, 0))
    big = img.resize((px * SS, px * SS), Image.LANCZOS) if False else Image.new("RGBA", (px * SS, px * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(big, "RGBA")
    u = SS * px / 1080.0   # 1080 设计基准 -> 当前超采样画布

    # ---- 课表卡片 ----
    cw, ch = 540 * u, 500 * u
    cx, cy = px * SS / 2, px * SS / 2 - 10 * u
    left, top = cx - cw / 2, cy - ch / 2
    right, bottom = left + cw, top + ch
    rad = 84 * u
    # 投影
    sh = Image.new("RGBA", big.size, (0, 0, 0, 0))
    ImageDraw.Draw(sh).rounded_rectangle([left, top + 18 * u, right, bottom + 18 * u], radius=rad, fill=(0, 0, 0, 70))
    sh = sh.filter(__import__("PIL.ImageFilter", fromlist=["x"]).GaussianBlur(max(1, int(14 * u))))
    big = Image.alpha_composite(big, sh)
    d = ImageDraw.Draw(big, "RGBA")
    d.rounded_rectangle([left, top, right, bottom], radius=rad, fill=WHITE + (255,))
    # 琥珀表头
    band_h = 110 * u
    d.rounded_rectangle([left, top, right, top + band_h * 1.6], radius=rad, fill=AMBER + (255,))
    d.rectangle([left, top + band_h, right, top + band_h * 1.6], fill=AMBER + (255,))
    # 表头内的装订环
    for i in (-1, 1):
        rx = cx + i * 140 * u
        d.rounded_rectangle([rx - 20 * u, top + 24 * u, rx + 20 * u, top + 74 * u], radius=20 * u, fill=WHITE + (235,))
    # 课程行（右下避让铃铛）
    row_y = top + band_h + 40 * u
    for k in range(3):
        y = row_y + k * 74 * u
        if y + 34 * u > bottom - 20 * u:
            break
        d.rounded_rectangle([left + 48 * u, y, left + 168 * u, y + 34 * u], radius=17 * u, fill=(30, 58, 138, 55))
        d.rounded_rectangle([left + 190 * u, y, right - 48 * u, y + 34 * u], radius=17 * u, fill=(30, 58, 138, 28))
    # 「课」字
    if glyph:
        fnt = load_font(int(230 * u))
        box = [left + 34 * u, top + band_h + 12 * u, right - 34 * u, bottom - 24 * u]
        tb = d.textbbox((0, 0), "课", font=fnt)
        gw, gh = tb[2] - tb[0], tb[3] - tb[1]
        maxw, maxh = box[2] - box[0], box[3] - box[1]
        fit = min(maxw / gw, maxh / gh)
        if fit < 1:
            fnt = load_font(int(230 * u * fit))
        tb = d.textbbox((0, 0), "课", font=fnt)
        gw, gh = tb[2] - tb[0], tb[3] - tb[1]
        d.text(((box[0] + box[2]) / 2 - gw / 2 - tb[0], (box[1] + box[3]) / 2 - gh / 2 - tb[1]),
               "课", font=fnt, fill=INK + (255,))
    # 铃铛徽章
    if bell:
        bx, by = right - 96 * u, bottom - 92 * u
        br = 122 * u
        d.ellipse([bx - br, by - br, bx + br, by + br], fill=WHITE + (255,))
        d.ellipse([bx - br + 8 * u, by - br + 8 * u, bx + br - 8 * u, by + br - 8 * u], fill=RED + (255,))
        draw_bell(d, bx, by + 4 * u, 56 * u, WHITE, SS)
    return big.resize((px, px), Image.LANCZOS)


def make_small(px):
    """通知栏小图标：纯白铃铛剪影（透明底）。"""
    img = Image.new("RGBA", (px * SS, px * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(img, "RGBA")
    u = SS * px / 48.0          # 以 48dp 为设计基准
    draw_bell(d, img.width / 2, img.height / 2 + 2 * u, 15.5 * u, (255, 255, 255, 255), SS)
    return img.resize((px, px), Image.LANCZOS)


def compose_legacy(px, mask_round=False):
    """把背景+前景合成为传统方形/圆形图标。"""
    bg = make_background(px).convert("RGBA")
    fg = make_foreground(px)
    out = Image.alpha_composite(bg, fg)
    if mask_round:
        m = Image.new("L", (px, px), 0)
        ImageDraw.Draw(m).ellipse([0, 0, px - 1, px - 1], fill=255)
        out.putalpha(m)
    else:
        out.putalpha(rounded_mask(px, int(px * 0.225)))
    return out


def make_monochrome(px):
    """Android 13 主题图标层：纯白铃铛剪影（系统会单色着色）。"""
    img = Image.new("RGBA", (px * SS, px * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(img, "RGBA")
    u = SS * px / 1080.0
    draw_bell(d, img.width / 2, img.height / 2, 210 * u, (255, 255, 255, 255), SS)
    return img.resize((px, px), Image.LANCZOS)


def w(img, folder, name):
    p = os.path.join(BASE, folder)
    os.makedirs(p, exist_ok=True)
    img.save(os.path.join(p, name))
    print("wrote", folder + "/" + name, img.size)


MM = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
ADAPT = {k: int(108 * v) for k, v in MM.items()}
LEGACY = {k: int(48 * v) for k, v in MM.items()}

for dens, px in ADAPT.items():
    w(make_background(px), f"mipmap-{dens}", "ic_launcher_background.png")
    w(make_foreground(px), f"mipmap-{dens}", "ic_launcher_foreground.png")
    if dens == "xxxhdpi":
        w(make_monochrome(px), "mipmap-xxxhdpi", "ic_launcher_monochrome.png")

for dens, px in LEGACY.items():
    w(compose_legacy(px), f"mipmap-{dens}", "ic_launcher.png")
    w(compose_legacy(px, mask_round=True), f"mipmap-{dens}", "ic_launcher_round.png")

for dens, px in {"mdpi": 24, "hdpi": 36, "xhdpi": 48, "xxhdpi": 72, "xxxhdpi": 96}.items():
    w(make_small(px), f"drawable-{dens}", "ic_stat_class.png")

# ---- 预览图 ----
prev_dir = os.path.join(ROOT, "icon-preview")
os.makedirs(prev_dir, exist_ok=True)
tile = 216
sheet = Image.new("RGBA", (tile * 4 + 60, tile + 40), (226, 232, 240, 255))
d = ImageDraw.Draw(sheet)
variants = [("圆形", compose_legacy(tile, True)), ("方圆", compose_legacy(tile, False)),
            ("自适应-底+前", Image.alpha_composite(make_background(tile), make_foreground(tile))),
            ("通知小图标", None)]
for i, (label, im) in enumerate(variants):
    x = 20 + i * (tile + 10)
    if im is None:
        d.rectangle([x, 20, x + tile, 20 + tile], fill=(60, 66, 78, 255))
        sm = make_small(96).resize((tile - 80, tile - 80))
        sheet.alpha_composite(sm, (x + 40, 60))
    else:
        sheet.alpha_composite(im, (x, 20))
    d.text((x + 6, tile + 24), label, fill=(30, 41, 59, 255))
sheet.convert("RGB").save(os.path.join(prev_dir, "preview.png"))
print("preview ->", os.path.join(prev_dir, "preview.png"))
