#!/usr/bin/env python3
"""Draws the other colours of Cuttle Apps' icon from ic_launcher_foreground.xml.

Run it again after that drawing or the colours below change. IconChoice.kt and the manifest name each of them.
"""
from pathlib import Path

RES = Path(__file__).resolve().parent.parent / "app/src/main/res"
# Name: background, cuttlefish's disc, cuttlefish.
COLOURS = {
    "ocean": ("#FFD3E4FF", "#FF0A4FA3", "#FFFFFFFF"),
    "coral": ("#FFFFDCC5", "#FFB8430F", "#FFFFFFFF"),
    "urchin": ("#FFEADDFF", "#FF5B3FA0", "#FFFFFFFF"),
    "anemone": ("#FFFFD8E8", "#FFA8205F", "#FFFFFFFF"),
    "kelp": ("#FFE3EFA8", "#FF4B6300", "#FFFFFFFF"),
    "deep": ("#FF0B1B2B", "#FF8FE3FF", "#FF0B1B2B"),
}

drawing = (RES / "drawable/ic_launcher_foreground.xml").read_text()
launcher = (RES / "mipmap-anydpi-v26/ic_launcher.xml").read_text()
colours = ['<?xml version="1.0" encoding="utf-8"?>', "<!-- Written by tools/draw-icon-choices.py. -->", "<resources>"]
for name, (background, disc, glyph) in COLOURS.items():
    colours.append(f'    <color name="icon_bg_{name}">{background}</color>')
    (RES / f"drawable/ic_launcher_{name}.xml").write_text(
        drawing.replace("@color/icon_shape", disc).replace("@color/icon_glyph", glyph)
        .replace("Drawn by scripts/draw-icons.py in the website's repo.", "Written by tools/draw-icon-choices.py.")
    )
    (RES / f"mipmap-anydpi-v26/ic_launcher_{name}.xml").write_text(
        launcher.replace("@color/icon_bg", f"@color/icon_bg_{name}").replace("@drawable/ic_launcher_foreground", f"@drawable/ic_launcher_{name}")
    )
(RES / "values/icon_choices.xml").write_text("\n".join(colours + ["</resources>"]) + "\n")
