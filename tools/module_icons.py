"""Render the three new module icons. Requires Pillow and resvg-py; optional argument: review sheet path."""
from concurrent.futures import ThreadPoolExecutor
from io import BytesIO
from pathlib import Path
import sys
from urllib.request import urlopen

from PIL import Image, ImageDraw
from resvg_py import svg_to_bytes

ROOT = Path(__file__).resolve().parents[1]
DEST = ROOT / "src/main/resources/assets/critclient/textures/modules"
SOURCE = "https://raw.githubusercontent.com/lucide-icons/lucide/0.577.0/icons"
ICONS = {"low_fire": "flame-kindling", "hit_effects": "swords", "custom_totem": "shield-user"}


def render(icon):
    with urlopen(f"{SOURCE}/{icon}.svg", timeout=20) as response:
        svg = response.read().decode().replace("currentColor", "#f4f4f4")
    # Keep Lucide's 2-unit rounded strokes on the original 24-unit viewBox.
    data = svg_to_bytes(svg_string=svg, width=1024, height=1024, skip_system_fonts=True)
    return Image.open(BytesIO(data)).convert("RGBA").resize((128, 128), Image.Resampling.BOX)


def generate():
    with ThreadPoolExecutor(max_workers=3) as workers:
        rendered = list(workers.map(render, ICONS.values()))
    for module, image in zip(ICONS, rendered):
        image.save(DEST / f"{module}.png", dpi=(96, 96))


def sheet(output):
    paths = sorted(DEST.glob("*.png"))
    columns, width, height = 4, 207, 110
    image = Image.new("RGB", (columns * width, ((len(paths) + columns - 1) // columns) * height), "#11161c")
    draw = ImageDraw.Draw(image)
    for i, path in enumerate(paths):
        x, y = (i % columns) * width + 16, (i // columns) * height + 10
        draw.text((x, y), path.stem, fill="#cbd5df")
        with Image.open(path) as icon:
            assert icon.mode == "RGBA" and icon.size == (128, 128), path
            for size, dx, color in [(64, 0, "#7edc5a"), (26, 90, "#b4c0cc"), (13, 140, "#b4c0cc")]:
                mask = icon.getchannel("A").resize((size, size), Image.Resampling.BOX)
                image.paste(color, (x + dx, y + 52 - size // 2, x + dx + size, y + 52 + (size + 1) // 2), mask)
    image.save(output)


if __name__ == "__main__":
    generate()
    if len(sys.argv) > 1:
        sheet(sys.argv[1])
