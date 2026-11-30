#!/usr/bin/env python3
"""Собирает VectorDrawable из design/icar_icons_24.svg.

Обводка всегда с fillColor=transparent: иначе Android заливает path чёрным.
android:tint на vector нет — цвет задаёт Compose (SRC_IN затёр бы заливку молнии).
Подпись RPM вырезается: на карточке иконка 20dp, буквы сливаются.
"""
import pathlib
import re
import xml.sax.saxutils as sx

ROOT = pathlib.Path(__file__).resolve().parents[1]
SPRITE = ROOT / "design" / "icar_icons_24.svg"
OUT = ROOT / "app" / "src" / "main" / "res" / "drawable"
STROKE_DEFAULT = 1.8

svg = SPRITE.read_text(encoding="utf-8")
symbols = re.findall(r'<symbol id="([^"]+)".*?>(.*?)</symbol>', svg, re.S)

HDR = (
    '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
    '    android:width="24dp"\n'
    '    android:height="24dp"\n'
    '    android:viewportWidth="24"\n'
    '    android:viewportHeight="24">\n'
)


def path_xml(path: str) -> str:
    width = re.search(r'data-w="([\d.]+)"', path)
    filled = re.search(r'data-fill="1"', path)
    data = re.search(r'\bd="([^"]+)"', path).group(1)
    stroke = width.group(1) if width else str(STROKE_DEFAULT)
    attrs = [f'        android:pathData="{sx.escape(data)}"']
    if filled:
        attrs += [
            '        android:fillColor="@android:color/white"',
            '        android:strokeWidth="0"',
        ]
    else:
        attrs += [
            '        android:fillColor="@android:color/transparent"',
            f'        android:strokeWidth="{stroke}"',
            '        android:strokeColor="@android:color/white"',
            '        android:strokeLineCap="round"',
            '        android:strokeLineJoin="round"',
        ]
    return "    <path\n" + "\n".join(attrs) + " />\n"


OUT.mkdir(parents=True, exist_ok=True)
for name, body in symbols:
    drawn = body
    if name == "ic_w_rpm":
        drawn = re.sub(r'<g data-name="rpm_label">.*?</g>', "", body, flags=re.S)
    paths = re.findall(r"<path\b[^>]*?/>", drawn)
    xml = HDR + "".join(path_xml(path) for path in paths) + "</vector>\n"
    (OUT / f"{name}.xml").write_text(xml, encoding="utf-8")
    print(f"{name}.xml  ({len(paths)} path)")
