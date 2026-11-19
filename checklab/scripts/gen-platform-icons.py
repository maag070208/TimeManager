"""Ícono de CheckLab Admin para Android: mismo símbolo de marca sobre esmeralda.

La app de clientes conserva el navy del paquete de marca; la interna usa el
verde de la marca para distinguirse a simple vista en el lanzador. Se corre
desde la raíz del repo: python3 checklab/scripts/gen-platform-icons.py
"""

from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
SOURCE_FOREGROUND = ROOT / "checklab/androidApp/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png"
OUT = ROOT / "checklab/androidApp/src/platform/res"
BACKGROUND = (14, 159, 110, 255)  # #0E9F6E
DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def rounded(size: int) -> Image.Image:
    image = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    ImageDraw.Draw(image).rounded_rectangle([0, 0, size - 1, size - 1], radius=int(size * 0.22), fill=BACKGROUND)
    return image


def circle(size: int) -> Image.Image:
    image = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    ImageDraw.Draw(image).ellipse([0, 0, size - 1, size - 1], fill=BACKGROUND)
    return image


def paste_symbol(canvas: Image.Image, symbol: Image.Image, fraction: float) -> None:
    width, height = symbol.size
    box = canvas.size[0] * fraction
    scale = min(box / width, box / height)
    resized = symbol.resize((int(width * scale), int(height * scale)), Image.LANCZOS)
    x = (canvas.size[0] - resized.size[0]) // 2
    y = (canvas.size[1] - resized.size[1]) // 2
    canvas.alpha_composite(resized, (x, y))


foreground = Image.open(SOURCE_FOREGROUND).convert("RGBA")
symbol = foreground.crop(foreground.getbbox())

for density, size in DENSITIES.items():
    target = OUT / f"mipmap-{density}"
    target.mkdir(parents=True, exist_ok=True)

    for name, canvas in (("ic_launcher.png", rounded(size)), ("ic_launcher_round.png", circle(size))):
        paste_symbol(canvas, symbol, 0.60)
        canvas.save(target / name)

    # Adaptive: lienzo de 108 dp para que el símbolo entre en la zona segura.
    layer_size = round(108 * size / 48)
    layer = Image.new("RGBA", (layer_size, layer_size), (0, 0, 0, 0))
    paste_symbol(layer, symbol, 0.45)
    layer.save(target / "ic_launcher_foreground.png")

    monochrome = layer.copy()
    pixels = monochrome.load()
    for y in range(layer_size):
        for x in range(layer_size):
            alpha = pixels[x, y][3]
            if alpha:
                pixels[x, y] = (255, 255, 255, alpha)
    monochrome.save(target / "ic_launcher_monochrome.png")

values = OUT / "values"
values.mkdir(parents=True, exist_ok=True)
(values / "ic_launcher_background.xml").write_text(
    '<?xml version="1.0" encoding="utf-8"?>\n'
    "<resources>\n"
    '    <color name="ic_launcher_background">#0E9F6E</color>\n'
    "</resources>\n",
    encoding="utf-8",
)
