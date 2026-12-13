"""KANJIDIC2 (EDRDG XML, or the jmdict-simplified JSON mirror) -> kanji rows."""
import gzip
import json
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path

SOURCE_ID = "kanjidic2"
TRANSLATIONS = Path(__file__).parent.parent / "translations" / "kanji_zh.tsv"
ZH_CREDIT = "繁中字義由言の葉撰寫（依 KANJIDIC2 英文字義），本表依同一授權釋出。"


def _int(el):
    return int(el.text) if el is not None else None


def parse(path: Path) -> tuple[list[dict], str]:
    if str(path).endswith(".json.zip"):
        return _parse_json(path)
    opener = gzip.open if str(path).endswith(".gz") else open
    with opener(path, "rb") as f:
        root = ET.parse(f).getroot()  # stdlib expat does not expand external entities
    head = root.find("header")
    version = f"{head.findtext('database_version')} ({head.findtext('date_of_creation')})"
    rows = []
    for c in root.iter("character"):
        def readings(kind):
            return [r.text for r in c.iter("reading") if r.get("r_type") == kind]
        rows.append(dict(
            literal=c.findtext("literal"), source_id=SOURCE_ID,
            grade=_int(c.find("misc/grade")),
            stroke_count=_int(c.find("misc/stroke_count")),  # first one is the accepted count
            freq_rank=_int(c.find("misc/freq")),
            jlpt_old=_int(c.find("misc/jlpt")),
            radical=_int(c.find("radical/rad_value[@rad_type='classical']")),
            on_readings=json.dumps(readings("ja_on"), ensure_ascii=False),
            kun_readings=json.dumps(readings("ja_kun"), ensure_ascii=False),
            nanori=json.dumps([n.text for n in c.iter("nanori")], ensure_ascii=False),
            meanings_en=json.dumps([m.text for m in c.iter("meaning") if m.get("m_lang") is None], ensure_ascii=False),
        ))
    return rows, version


def _parse_json(path: Path) -> tuple[list[dict], str]:
    """scriptin/jmdict-simplified kanjidic2-all-*.json.zip: same data, GitHub-hosted and versioned (the -en file drops characters without English meanings)."""
    with zipfile.ZipFile(path) as z:
        d = json.loads(z.read(z.namelist()[0]))
    rows = []
    for c in d["characters"]:
        rm = c["readingMeaning"] or {"groups": [], "nanori": []}
        readings = [r for g in rm["groups"] for r in g["readings"]]
        dump = lambda xs: json.dumps(xs, ensure_ascii=False)  # noqa: E731
        rows.append(dict(
            literal=c["literal"], source_id=SOURCE_ID, grade=c["misc"]["grade"],
            stroke_count=(c["misc"]["strokeCounts"] or [None])[0], freq_rank=c["misc"]["frequency"],
            jlpt_old=c["misc"]["jlptLevel"],
            radical=next((r["value"] for r in c["radicals"] if r["type"] == "classical"), None),
            on_readings=dump([r["value"] for r in readings if r["type"] == "ja_on"]),
            kun_readings=dump([r["value"] for r in readings if r["type"] == "ja_kun"]),
            nanori=dump(rm["nanori"]),
            meanings_en=dump([m["value"] for g in rm["groups"] for m in g["meanings"] if m["lang"] == "en"]),
        ))
    return rows, f"{d['databaseVersion']} ({d['dictDate']})"


def apply_zh(rows: list[dict], path: Path) -> list[dict]:
    """Fill meanings_zh from the translation table (literal, English as translated, Chinese separated by ；).

    Fails when the English in KANJIDIC2 changed since translation, or a listed kanji is no longer upstream."""
    by_literal = {r["literal"]: r for r in rows}
    for r in rows:
        r["meanings_zh"] = None
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        literal, en, zh = line.split("\t")
        row = by_literal.get(literal)
        if row is None:
            raise ValueError(f"{path}: {literal} 已不在 KANJIDIC2，請刪除這一列")
        upstream = "; ".join(json.loads(row["meanings_en"]))
        if upstream != en:
            raise ValueError(f"{path}: {literal} 的英文字義已改為「{upstream}」，請重新翻譯")
        if row["meanings_zh"] is not None:
            raise ValueError(f"{path}: {literal} 重複出現")
        senses = zh.split("；")
        if not 1 <= len(senses) <= 4 or not all(senses):
            raise ValueError(f"{path}: {literal} 的繁中字義要 1–4 個、不可留空")
        row["meanings_zh"] = json.dumps(senses, ensure_ascii=False)
    return rows


SOURCE = dict(
    source_id=SOURCE_ID,
    title="KANJIDIC2",
    author="Electronic Dictionary Research and Development Group (EDRDG)",
    url="https://www.edrdg.org/wiki/index.php/KANJIDIC_Project",
    license="CC-BY-SA-4.0",
    license_url="https://www.edrdg.org/edrdg/licence.html",
    attribution=("漢字資料使用 KANJIDIC2，著作權屬 Electronic Dictionary Research and Development Group，"
                 "依其授權（CC BY-SA 4.0）使用：https://www.edrdg.org/edrdg/licence.html 。"
                 "言の葉僅轉換格式，本表依同一授權釋出。"),
    redistributable=1,
)
