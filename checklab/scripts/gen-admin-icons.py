#!/usr/bin/env python3
"""Genera AppIconAdmin (normal, dark y tinted) a partir del icono oficial de CheckLab.

Reutiliza el símbolo oficial (credencial + check) y sustituye la insignia del check por un
escudo mint, para distinguir la app interna del equipo CheckLab sin inventar un logo nuevo.

Requiere numpy y Pillow (el Python del workspace). Desde la raíz del repo:
    python3 checklab/scripts/gen-admin-icons.py
Escribe los PNG en `checklab/iosApp/iosApp/Assets.xcassets/AppIconAdmin.appiconset/` (el
Contents.json ya apunta a esos nombres) y una hoja de contacto en el directorio temporal.
"""
import math
import os
import tempfile

import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
BRAND = os.path.join(ROOT, "brand/CheckLab-brand-package/ios/AppIcon.appiconset")
OUT = os.path.join(ROOT, "checklab/iosApp/iosApp/Assets.xcassets/AppIconAdmin.appiconset")
NAVY = np.array([29, 38, 54], dtype=float)
DARK = np.array([17, 22, 31], dtype=float)
BLACK = np.array([0, 0, 0], dtype=float)
WHITE = np.array([244, 246, 250], dtype=float)
MINT = np.array([52, 211, 153], dtype=float)
TINT = np.array([207, 207, 207], dtype=float)
SIZE = 1024
SS = 4  # supersampling del escudo

# --- geometría medida del icono oficial -------------------------------------
OUTER = (230.5, 153.5, 792.5, 869.5)  # credencial: borde exterior
INNER = (297.5, 220.5, 725.5, 802.5)  # credencial: borde interior
R_OUT, R_IN = 114.0, 60.0
CIRCLE = (742.0, 750.5, 123.5)  # insignia oficial (check)


def rounded_rect_cov(x0, y0, x1, y1, r, ss=4):
    """Cobertura (0..1) de un rectángulo redondeado, por supersampling."""
    n = SIZE * ss
    ys, xs = np.mgrid[0:n, 0:n]
    px = (xs + 0.5) / ss
    py = (ys + 0.5) / ss
    # distancia al rectángulo con esquinas redondeadas
    cx = np.clip(px, x0 + r, x1 - r)
    cy = np.clip(py, y0 + r, y1 - r)
    # interior del rectángulo "encogido" (sin esquinas), más las esquinas circulares
    inside_shrunk = (px >= x0 + r) & (px <= x1 - r) & (py >= y0) & (py <= y1)
    inside_shrunk |= (py >= y0 + r) & (py <= y1 - r) & (px >= x0) & (px <= x1)
    corner = ((px >= x0) & (px <= x1) & (py >= y0) & (py <= y1) &
              ((px - cx) ** 2 + (py - cy) ** 2 <= r * r))
    mask = (inside_shrunk | corner).astype(np.float32)
    return mask.reshape(SIZE, ss, SIZE, ss).mean(axis=(1, 3))


def circle_cov(cx, cy, r, ss=4):
    n = SIZE * ss
    ys, xs = np.mgrid[0:n, 0:n]
    d = ((xs + 0.5) / ss - cx) ** 2 + ((ys + 0.5) / ss - cy) ** 2
    return (d <= r * r).astype(np.float32).reshape(SIZE, ss, SIZE, ss).mean(axis=(1, 3))


def shield_polygon(x0, y0, x1, y1, top_r, shoulder):
    """Contorno del escudo (puntos en float): rectángulo redondeado arriba + dos Bézier al vértice."""
    cx = (x0 + x1) / 2
    ys = y0 + (y1 - y0) * shoulder

    def arc(ccx, ccy, rr, a0, a1, steps=48):
        return [(ccx + rr * math.cos(math.radians(a0 + (a1 - a0) * i / steps)),
                 ccy + rr * math.sin(math.radians(a0 + (a1 - a0) * i / steps)))
                for i in range(steps + 1)]

    def quad(p0, p1, p2, steps=96):
        return [((1 - t) ** 2 * p0[0] + 2 * (1 - t) * t * p1[0] + t * t * p2[0],
                 (1 - t) ** 2 * p0[1] + 2 * (1 - t) * t * p1[1] + t * t * p2[1])
                for t in np.linspace(0, 1, steps)]

    pts = []
    pts += arc(x0 + top_r, y0 + top_r, top_r, 180, 270)          # esquina sup izq
    pts += arc(x1 - top_r, y0 + top_r, top_r, 270, 360)          # esquina sup der
    pts += [(x1, ys)]
    pts += quad((x1, ys), (x1, y1 - (y1 - ys) * 0.34), (cx, y1))  # flanco der al vértice
    pts += quad((cx, y1), (x0, y1 - (y1 - ys) * 0.34), (x0, ys))  # flanco izq
    return pts


def shield_cov(x0, y0, x1, y1, top_r=34.0, shoulder=0.40, ss=SS):
    n = SIZE * ss
    img = Image.new("L", (n, n), 0)
    draw = ImageDraw.Draw(img)
    poly = [(x * ss, y * ss) for x, y in shield_polygon(x0, y0, x1, y1, top_r, shoulder)]
    draw.polygon(poly, fill=255)
    arr = np.asarray(img, dtype=np.float32) / 255.0
    return arr.reshape(SIZE, ss, SIZE, ss).mean(axis=(1, 3))


def check_alpha(base_rgb):
    """Extrae el check oficial como alfa (1 = tinta) desde el icono de marca."""
    cx, cy, r = CIRCLE
    im = base_rgb.astype(float)
    v = MINT - NAVY
    a = 1.0 - ((im - NAVY) @ v) / (v @ v)    # 1 = tinta navy, 0 = mint
    a = np.clip(a, 0.0, 1.0)
    ys, xs = np.mgrid[0:SIZE, 0:SIZE]
    inside = (xs - cx) ** 2 + (ys - cy) ** 2 < (r - 16.0) ** 2
    a = np.where(inside, a, 0.0)
    rows = np.where(a.max(axis=1) > 0.02)[0]
    cols = np.where(a.max(axis=0) > 0.02)[0]
    y0, y1 = rows.min(), rows.max() + 1
    x0, x1 = cols.min(), cols.max() + 1
    return a[y0:y1, x0:x1]


def resize_alpha(a, w, h):
    img = Image.fromarray((a * 255).astype(np.uint8), mode="L")
    return np.asarray(img.resize((w, h), Image.LANCZOS), dtype=np.float32) / 255.0


def compose(shot, bg, ring_color, badge_color, ink_color):
    """shot: base del icono oficial; sustituye la insignia del check por un escudo, mismo lenguaje."""
    im = shot.astype(float).copy()
    cx, cy, _r = CIRCLE
    # 1) despintar la insignia oficial (el hueco de la credencial ya es navy en el icono de marca)
    region = circle_cov(cx, cy, 128.0)
    im = im * (1 - region[..., None]) + bg * region[..., None]

    # 2) escudo mint en el lugar de la insignia, con la misma huella óptica
    sx0, sy0, sx1, sy1 = cx - 126.0, 624.0, cx + 126.0, 878.0
    shield = shield_cov(sx0, sy0, sx1, sy1)
    im = im * (1 - shield[..., None]) + badge_color * shield[..., None]

    # 3) check oficial, escalado y centrado en el escudo
    alpha = check_alpha(shot)
    h, w = alpha.shape
    scale = 0.86
    tw, th = int(round(w * scale)), int(round(h * scale))
    alpha = resize_alpha(alpha, tw, th)
    px = int(round(cx - tw / 2.0))
    py = int(round(739.0 - th / 2.0))
    canvas = np.zeros((SIZE, SIZE), dtype=np.float32)
    canvas[py:py + th, px:px + tw] = alpha
    im = im * (1 - canvas[..., None]) + ink_color * canvas[..., None]
    return np.clip(im, 0, 255).astype(np.uint8)


def main():
    os.makedirs(OUT, exist_ok=True)
    variants = {
        "AppIconAdmin-1024.png": ("AppIcon-1024.png", NAVY, WHITE, MINT, NAVY),
        "AppIconAdmin-1024-dark.png": ("AppIcon-1024-dark.png", DARK, WHITE, MINT, DARK),
        "AppIconAdmin-1024-tinted.png": ("AppIcon-1024-tinted.png", BLACK, WHITE, TINT, BLACK),
    }
    for out_name, (src, bg, ring_color, badge, ink) in variants.items():
        shot = np.asarray(Image.open(os.path.join(BRAND, src)).convert("RGB"))
        res = compose(shot, bg, ring_color, badge, ink)
        Image.fromarray(res).save(os.path.join(OUT, out_name))
        print("ok", out_name)

    # hoja de contacto para revisión
    sheet = Image.new("RGB", (3 * 1024 + 80, 1024 + 40), (12, 16, 22))
    for i, name in enumerate(variants):
        sheet.paste(Image.open(os.path.join(OUT, name)), (20 + i * (1024 + 20), 20))
    sheet.resize((sheet.width // 2, sheet.height // 2), Image.LANCZOS).save(
        os.path.join(tempfile.gettempdir(), "appiconadmin-contact.png"))


if __name__ == "__main__":
    main()
