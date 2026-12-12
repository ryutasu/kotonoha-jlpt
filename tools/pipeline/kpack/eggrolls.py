"""5mdld/anki-jlpt-decks deck-source/notes.csv -> vocab / vocab_example rows (Traditional Chinese fields only)."""
import json
import re
import unicodedata
from pathlib import Path

from . import markup

SOURCE_ID = "eggrolls-jlpt10k"

FIELDS = ["Notetype", "Deck", "NoteID", "VocabKanji", "VocabPitch", "VocabPoS", "VocabFurigana",
          "VocabDefSC", "VocabDefTC", "VocabPlus", "VocabAudio"]
for _i in range(1, 5):
    FIELDS += [f"SentType{_i}", f"SentKanji{_i}", f"SentFurigana{_i}", f"SentDefSC{_i}", f"SentDefTC{_i}", f"SentAudio{_i}"]
FIELDS += ["Sort", "Alt1", "Alt2", "Tags"]

LEVELS = {"N5": 5, "N4": 4, "N3": 3, "N2": 2, "N1": 1}
BANDS = {"高频": "high", "中频": "mid", "低频": "low"}
KINDS = {"": "example", "関": "related", "対": "antonym"}
TAGS = ("カタカナ語", "オノマトペ")


def parse(path: Path) -> tuple[list[dict], list[dict]]:
    vocab, examples = [], []
    with open(path, encoding="utf-8") as f:
        for lineno, line in enumerate(f, 1):
            if line.startswith("#") or not line.strip():
                continue
            cells = line.rstrip("\n").split("\t")
            if len(cells) != len(FIELDS):
                raise ValueError(f"{path}:{lineno}: expected {len(FIELDS)} columns, got {len(cells)}")
            r = dict(zip(FIELDS, cells))
            deck = r["Deck"].split("::")  # e.g. eggrolls-JLPT10k-v3.5::3-N3::3-低频
            level = LEVELS[deck[1].split("-")[1]]
            band = BANDS[deck[2].split("-")[1]] if len(deck) > 2 else None
            # VocabKanji may carry Anki ruby for rare kanji ("石 鹸[けん]"); keep the plain form.
            headword = markup.plain(markup.anki_to_ruby(r["VocabKanji"]))
            reading, origin = markup.clean(r["VocabFurigana"]), None
            if re.search(r"[A-Za-z]", reading):  # loanwords hold the etymon here ("camera"), not a reading
                reading, origin = headword, reading
            tags = [t for t in TAGS if any(tag.endswith("::" + t) for tag in r["Tags"].split())]
            vocab.append(dict(
                vocab_key=r["NoteID"],
                merge_key=unicodedata.normalize("NFKC", f"{headword}|{reading}"),
                source_id=SOURCE_ID, level=level, freq_band=band,
                sort_key=float(r["Sort"]) if r["Sort"] else None,
                headword=headword, reading=reading, origin=origin, pitch=markup.pitch(r["VocabPitch"]),
                pos=markup.clean(r["VocabPoS"]) or None,
                meaning_zh=markup.clean(r["VocabDefTC"]),
                note_ja=markup.clean(r["VocabPlus"]) or None,
                tags=json.dumps(tags, ensure_ascii=False), audio_media_key=None,
            ))
            ord_ = 0
            for i in range(1, 5):
                if not r[f"SentKanji{i}"]:
                    continue
                ord_ += 1
                ja = markup.plain(markup.clean(r[f"SentKanji{i}"]))
                ruby = markup.anki_to_ruby(r[f"SentFurigana{i}"] or r[f"SentKanji{i}"])
                if " " not in ja:  # leftover Anki separator spaces the plain sentence does not have
                    ruby = ruby.replace(" ", "")
                examples.append(dict(
                    vocab_key=r["NoteID"], ord=ord_, kind=KINDS[r[f"SentType{i}"]], ja=ja, ruby=ruby,
                    zh=markup.clean(r[f"SentDefTC{i}"]) or None,
                    source_id=SOURCE_ID, audio_media_key=None,
                ))
    return vocab, examples


SOURCE = dict(
    source_id=SOURCE_ID,
    title="【egg rolls】JLPT N1–N5 一万词（繁體中文欄位）",
    author="egg rolls",
    url="https://github.com/5mdld/anki-jlpt-decks",
    license="CC-BY-NC-4.0",
    license_url="https://creativecommons.org/licenses/by-nc/4.0/",
    attribution=("單字、釋義與例句來自 egg rolls《JLPT N1–N5 一万词》"
                 "（https://github.com/5mdld/anki-jlpt-decks），CC BY-NC 4.0。"
                 "言の葉僅取繁體中文欄位並轉換格式（去除 HTML、改寫振假名標記），並修正部分用語"
                 "（修正表見 https://github.com/ryutasu/kotonoha-jlpt/blob/main/tools/pipeline/fixes/zh_tw.tsv），未收錄音檔。"),
    redistributable=1,
)
