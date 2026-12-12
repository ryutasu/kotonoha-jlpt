"""KanjiVG kanji/*.svg -> kanji_strokes rows (main variant only)."""
import json
import xml.etree.ElementTree as ET
from pathlib import Path

SOURCE_ID = "kanjivg"
_SVG = "{http://www.w3.org/2000/svg}"
_KVG_TYPE = "{http://kanjivg.tagaini.net}type"


def parse(kanji_dir: Path) -> list[dict]:
    rows = []
    for svg in sorted(Path(kanji_dir).glob("*.svg")):
        if "-" in svg.stem:  # 05b57-Kaisho.svg etc. are alternate forms
            continue
        root = ET.parse(svg).getroot()
        paths = root.find(f"{_SVG}g").iter(f"{_SVG}path")  # first group = StrokePaths, in stroke order
        strokes = [{"d": p.get("d"), "type": p.get(_KVG_TYPE)} for p in paths]
        rows.append(dict(literal=chr(int(svg.stem, 16)), source_id=SOURCE_ID, viewbox=root.get("viewBox"),
                         strokes=json.dumps(strokes, ensure_ascii=False, separators=(",", ":"))))
    return rows


SOURCE = dict(
    source_id=SOURCE_ID,
    title="KanjiVG",
    author="Ulrich Apel and contributors",
    url="https://kanjivg.tagaini.net/",
    license="CC-BY-SA-3.0",
    license_url="https://creativecommons.org/licenses/by-sa/3.0/",
    attribution=("筆順資料使用 KanjiVG（https://kanjivg.tagaini.net/），Copyright (C) Ulrich Apel，CC BY-SA 3.0。"
                 "言の葉僅擷取筆畫路徑並轉換格式，本表依同一授權釋出。"),
    redistributable=1,
)
