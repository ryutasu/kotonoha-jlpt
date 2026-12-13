"""OpenJLPT grammar points (CC BY-SA 4.0) + our Traditional Chinese translation table -> grammar rows."""
import json
import re
from collections import Counter
from pathlib import Path

from . import markup

SOURCE_ID = "openjlpt-grammar"
TRANSLATIONS = Path(__file__).parent.parent / "translations" / "grammar_zh.tsv"

# OpenJLPT formation tokens (sources/grammar/README.md) -> terms used in Taiwanese Japanese classes; longest first.
TOKENS = {
    "Verb-nai stem": "動詞ない形（去ない）", "Verb-volitional": "動詞意向形", "Verb-plain": "動詞普通形",
    "Verb-stem": "動詞ます形（去ます）", "Verb-dict": "動詞辭書形", "Verb-nai": "動詞ない形", "Verb-te": "動詞て形",
    "Verb-ta": "動詞た形", "Verb-ba": "動詞ば形", "i-Adj stem": "い形容詞語幹", "i-Adj-ku": "い形容詞く形",
    "i-Adj": "い形容詞", "na-Adj": "な形容詞", "Noun": "名詞", "Sentence": "句子", "Question word": "疑問詞",
}
_TOKEN = re.compile("|".join(re.escape(t) for t in TOKENS))


def connection(formation: str) -> str | None:
    """Formation -> 接續 in Chinese terms; None when free English text remains (it needs a translation entry)."""
    s = _TOKEN.sub(lambda m: TOKENS[m[0]], formation).replace(" + ", "＋").replace(" / ", "／")
    return None if re.search(r"[A-Za-z]", s) else s


def _translations(path: Path) -> dict[tuple[str, str], tuple[str, str]]:
    out = {}
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        if line.strip() and not line.startswith("#"):
            gid, field, en, zh = line.split("\t")
            out[(gid, field)] = (en, zh)
    return out


def parse(files: list[Path], translations: Path = TRANSLATIONS) -> tuple[list[dict], list[dict]]:
    """Entries with a translation become grammar rows; untranslated entries are left out, a half-done one fails."""
    tr = _translations(translations)
    levels = [json.loads(Path(f).read_text(encoding="utf-8")) for f in files]
    # §4.8.1: homographs within this source get "#<upstream id>"; counted over every upstream entry, translated or not
    shared = Counter(markup.grammar_merge_key(g["pattern"])[0] for entries in levels for g in entries)
    grammar, examples = [], []
    for entries in levels:
        for order, g in enumerate(entries):
            gid = g["id"]
            if not any(k[0] == gid for k in tr):
                continue
            conn = connection(g["formation"])
            need = {"meaning": g["meaning"]} | ({"notes": g["notes"]} if g.get("notes") else {})
            need |= {f"ex{i}": e["en"] for i, e in enumerate(g["examples"], 1)}
            need |= {"pattern": g["pattern"]} if re.search(r"[A-Za-z]", g["pattern"]) else {}
            need |= {"formation": g["formation"]} if conn is None else {}
            for field, en in need.items():
                if tr.get((gid, field), (None,))[0] != en:
                    raise ValueError(f"{translations}: {gid} {field} 缺翻譯或上游英文已改，請（重新）翻譯：{en}")
            zh = {field: tr[(gid, field)][1] for field in need}
            key, forms = markup.grammar_merge_key(g["pattern"])
            key += f"#{gid}" if shared[key] > 1 else ""
            grammar.append(dict(
                grammar_key=gid, merge_key=key, source_id=SOURCE_ID, level=int(g["level"][1]),
                pattern=zh.get("pattern", g["pattern"]), meaning_zh=zh["meaning"],
                connection=zh.get("formation", conn), explanation_zh=zh.get("notes"), note=None,
                sort_key=float(order), meaning_ja=None, forms=json.dumps(forms, ensure_ascii=False) if forms else None,
                chapter=None))
            examples += [dict(grammar_key=gid, ord=i, ja=e["ja"], ruby=e.get("furigana") or e["ja"],
                              zh=zh[f"ex{i}"], source_id=SOURCE_ID, audio_media_key=None)
                         for i, e in enumerate(g["examples"], 1)]
    if orphans := {k[0] for k in tr} - {g["grammar_key"] for g in grammar}:
        raise ValueError(f"{translations}: 上游已沒有這些條目（改名或刪除），請更新翻譯表：{sorted(orphans)}")
    return grammar, examples


SOURCE = dict(
    source_id=SOURCE_ID,
    title="OpenJLPT 文法（繁體中文翻譯）",
    author="OpenJLPT contributors（https://github.com/evanclan/OpenJLPT）；繁體中文翻譯：言の葉",
    url="https://github.com/evanclan/OpenJLPT",
    license="CC-BY-SA-4.0",
    license_url="https://creativecommons.org/licenses/by-sa/4.0/",
    attribution=("文法條目、解說與例句來自 OpenJLPT（https://github.com/evanclan/OpenJLPT），CC BY-SA 4.0。"
                 "繁體中文由言の葉翻譯（改作），翻譯對照表見 "
                 "https://github.com/ryutasu/kotonoha-jlpt/blob/main/tools/pipeline/translations/grammar_zh.tsv ，"
                 "本表依同一授權（CC BY-SA 4.0）釋出。文法分級依常見教材的共識，非 JLPT 官方分級。"),
    redistributable=1,
)
