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
# The logo's own gradient, with its two dark stops lifted so the top of the note still reads on the dark tile.
DEFS = """<defs>
  <filter id="blur" x="-40%" y="-40%" width="180%" height="180%"><feGaussianBlur stdDeviation="9"/></filter>
  <linearGradient id="bg" x1="0" y1="0" x2="0" y2="1">
    <stop offset="0" stop-color="#232509"/><stop offset="0.6" stop-color="#111204"/><stop offset="1" stop-color="#060601"/>
  </linearGradient>
  <radialGradient id="ambient" cx="0.5" cy="0.46" r="0.54">
    <stop offset="0" stop-color="#FBFE02" stop-opacity="0.26"/><stop offset="0.6" stop-color="#C9CC12" stop-opacity="0.08"/>
    <stop offset="1" stop-color="#111204" stop-opacity="0"/>
  </radialGradient>
  <radialGradient id="vignette" cx="0.5" cy="0.45" r="0.75">
    <stop offset="0.55" stop-color="#000" stop-opacity="0"/><stop offset="1" stop-color="#000" stop-opacity="0.65"/>
  </radialGradient>
  <linearGradient id="mark" gradientUnits="userSpaceOnUse" x1="120" y1="52" x2="119" y2="198">
    <stop offset="0" stop-color="#77776C"/><stop offset="0.33" stop-color="#A1A455"/>
    <stop offset="0.75" stop-color="#DFE237"/><stop offset="1" stop-color="#FBFE02"/>
  </linearGradient>
</defs>"""
CENTRE = (120, 124)  # the middle of the note's own outline


def place(scale):
    return f'transform="translate(128 128) scale({scale}) translate({-CENTRE[0]} {-CENTRE[1]})"'


def glyph(scale):
    return (f'<g {place(scale)}><g opacity="0.30" filter="url(#blur)" fill="#FBFE02">{MARK}</g>'
            f'<g fill="url(#mark)">{MARK}</g></g>')


def svg(body):
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256">{DEFS}{body}</svg>\n'


def backdrop(shape, inside=""):
    return (f'<clipPath id="tile">{shape}</clipPath><g clip-path="url(#tile)"><rect width="256" height="256" fill="url(#bg)"/>'
            f'<circle cx="128" cy="128" r="108" fill="url(#ambient)"/>{inside}<rect width="256" height="256" fill="url(#vignette)"/></g>')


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
EDGE = 'fill="none" stroke="#FBFE02" stroke-opacity="0.38" stroke-width="2.2"'
tile = svg(backdrop(ROUNDED, glyph(1.08)) + f'<rect x="9.5" y="9.5" width="237" height="237" rx="56.5" {EDGE}/>')
round_tile = svg(backdrop('<circle cx="128" cy="128" r="120"/>', glyph(1.0)) + f'<circle cx="128" cy="128" r="118.5" {EDGE}/>')
# Android's adaptive icon: the launcher cuts the shape out of the middle two thirds, so the logo is centred on its own
# outline and kept well inside the safe circle.
ADAPTIVE = 0.70
background = svg(backdrop('<rect width="256" height="256"/>'))
foreground = svg(glyph(ADAPTIVE))
monochrome = svg(f'<g {place(ADAPTIVE)} fill="#fff">{MARK}</g>')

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
