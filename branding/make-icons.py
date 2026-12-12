#!/usr/bin/env python3
"""Builds Musify's app icons from branding/musify_logo.svg, in the same tile design as HIDE, HENGINE and HIMAGINE.
Writes the desktop, installer, uninstaller and Android icons, and VoltMsc's when Voltrix sits beside this folder.
Needs rsvg-convert and magick."""
import pathlib, struct, subprocess, tempfile
import xml.etree.ElementTree as ET

here = pathlib.Path(__file__).resolve().parent
root = here.parent
voltrix = root.parent / "Voltrix"
MARK = "".join(f'<path d="{p.get("d")}"/>' for p in ET.parse(here / "musify_logo.svg").getroot().iter("{http://www.w3.org/2000/svg}path"))
# Flat style: one solid colour for the tile and one for the note. No glow, gradients or edge line.
TILE, ACCENT = "#050B17", "#0C65FE"
CENTRE = (120, 124)  # the middle of the note's own outline


def place(scale):
    return f'transform="translate(128 128) scale({scale}) translate({-CENTRE[0]} {-CENTRE[1]})"'


def glyph(scale):
    return f'<g {place(scale)} fill="{ACCENT}">{MARK}</g>'


def svg(body):
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256">{body}</svg>\n'


def backdrop(shape, inside=""):
    return f'<g fill="{TILE}">{shape}</g>{inside}'


def render(source, size):
    with tempfile.NamedTemporaryFile("w", suffix=".svg") as f:
        f.write(source)
        f.flush()
        return subprocess.run(["rsvg-convert", "-w", str(size), "-h", str(size), f.name], capture_output=True, check=True).stdout


def png(source, size, target):
    target.write_bytes(render(source, size))


def ico(source, target):
    sizes = [16, 24, 32, 48, 64, 128, 256]
    frames = [render(source, n) for n in sizes]
    offset = 6 + 16 * len(sizes)
    head = struct.pack("<HHH", 0, 1, len(sizes))
    for n, frame in zip(sizes, frames):
        head += struct.pack("<BBBBHHII", n % 256, n % 256, 0, 0, 1, 32, len(frame), offset)
        offset += len(frame)
    target.write_bytes(head + b"".join(frames))


ROUNDED = '<rect x="8" y="8" width="240" height="240" rx="58"/>'
tile = svg(backdrop(ROUNDED, glyph(1.08)))
round_tile = svg(backdrop('<circle cx="128" cy="128" r="120"/>', glyph(1.0)))
# Android's adaptive icon: the launcher cuts the shape out of the middle two thirds, so the logo is centred on its own
# outline and kept well inside the safe circle.
ADAPTIVE = 0.70
background = svg(backdrop('<rect width="256" height="256"/>'))
foreground = svg(glyph(ADAPTIVE))
monochrome = svg(f'<g {place(ADAPTIVE)} fill="#FFFFFF">{MARK}</g>')

(here / "musify_app_icon.svg").write_text(tile)
for target in ("Desktop/Assets/logo.ico", "Installer/Assets/logo.ico", "Uninstaller/Assets/logo.ico"):
    ico(tile, root / target)
png(tile, 256, root / "Desktop/Assets/logo.png")
png(svg(backdrop('<rect width="256" height="256"/>', glyph(0.92))), 512, root / "Android/app/src/main/ic_launcher-playstore.png")
for density, factor in {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}.items():
    folder = root / f"Android/app/src/main/res/mipmap-{density}"
    png(tile, int(48 * factor), folder / "ic_launcher.png")
    png(round_tile, int(48 * factor), folder / "ic_launcher_round.png")
    png(background, int(108 * factor), folder / "ic_launcher_bg.png")
    png(foreground, int(108 * factor), folder / "ic_launcher_foreground.png")
    png(monochrome, int(108 * factor), folder / "ic_launcher_monochrome.png")
if voltrix.is_dir():
    ico(tile, voltrix / "Musify/Assets/logo.ico")
    (voltrix / "Launcher/Assets/app-icons/musify.svg").write_text(tile)
    png(tile, 256, voltrix / "Launcher/Assets/app-icons/musify.png")
print("icons written")
