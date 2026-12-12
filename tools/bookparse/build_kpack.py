"""Build the personal content pack (.kpack, docs/content-pack.md v1) from the user's own books.

Usage (on the user's PC):
    python build_kpack.py --books "I:/言の葉/參考資料" --out "I:/言の葉/個人內容包"

Writes personal-books.kpack plus the intermediate JSON per book. Nothing here contains book text;
the output must never be committed (redistributable=0).
"""
import argparse
import datetime
import json
import re
import sqlite3
import unicodedata
from pathlib import Path

import extract
import ichisatsu
import oishii

BOOKS = [  # (file name, source_id, title, level, parser)
    ("JLPT N2 この一冊で合格する.pdf", "book-ichisatsu-n2", "JLPT N2 この一冊で合格する", 2, "ichisatsu"),
    ("JLPT N1 この一冊で合格する.pdf", "book-ichisatsu-n1", "JLPT N1 この一冊で合格する", 1, "ichisatsu"),
    ("おいしいかんじ N1 .pdf", "book-oishii-kanji-n1", "おいしいかんじ N1", 1, "oishii"),
]
SUBTYPE = {("vocabulary", 1): "漢字読み", ("vocabulary", 2): "表記", ("vocabulary", 3): "語形成",
           ("vocabulary", 4): "文脈規定", ("vocabulary", 5): "言い換え類義", ("vocabulary", 6): "用法"}
# N1 book has no 表記/語形成, so its 問題 numbers mean different types: map by instruction text instead.
INSTR_SUBTYPE = [("読み方", "漢字読み"), ("漢字で書く", "表記"), ("使い方", "用法"), ("意味が最も近い", "言い換え類義"),
                 ("★", "文の組み立て"), ("文章", "文章の文法")]

SCHEMA = """
CREATE TABLE pack_meta(key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE source(source_id TEXT PRIMARY KEY, title TEXT, author TEXT, url TEXT, version TEXT, license TEXT,
  license_url TEXT, attribution TEXT, redistributable INTEGER);
CREATE TABLE vocab(vocab_key TEXT PRIMARY KEY, merge_key TEXT NOT NULL, source_id TEXT NOT NULL, level INTEGER,
  freq_band TEXT, sort_key REAL, headword TEXT, reading TEXT, origin TEXT, pitch TEXT, pos TEXT, meaning_zh TEXT,
  note_ja TEXT, tags TEXT, audio_media_key TEXT);
CREATE INDEX vocab_merge ON vocab(merge_key);
CREATE INDEX vocab_level ON vocab(level, sort_key);
CREATE TABLE vocab_example(vocab_key TEXT, ord INTEGER, kind TEXT, ja TEXT, ruby TEXT, zh TEXT, source_id TEXT,
  audio_media_key TEXT, PRIMARY KEY(vocab_key, ord));
CREATE TABLE kanji(literal TEXT PRIMARY KEY, source_id TEXT, grade INTEGER, stroke_count INTEGER, freq_rank INTEGER,
  jlpt_old INTEGER, radical INTEGER, on_readings TEXT, kun_readings TEXT, nanori TEXT, meanings_en TEXT);
CREATE TABLE kanji_strokes(literal TEXT PRIMARY KEY, source_id TEXT, viewbox TEXT, strokes TEXT);
CREATE TABLE media(media_key TEXT PRIMARY KEY, source_id TEXT, mime TEXT, data BLOB);
CREATE TABLE grammar(grammar_key TEXT PRIMARY KEY, merge_key TEXT, source_id TEXT, level INTEGER, pattern TEXT,
  meaning_zh TEXT, connection TEXT, explanation_zh TEXT, note TEXT, sort_key REAL,
  meaning_ja TEXT, forms TEXT, chapter TEXT);
CREATE TABLE grammar_example(grammar_key TEXT, ord INTEGER, ja TEXT, ruby TEXT, zh TEXT, source_id TEXT,
  audio_media_key TEXT, PRIMARY KEY(grammar_key, ord));
CREATE TABLE passage(passage_key TEXT PRIMARY KEY, source_id TEXT, level INTEGER, title TEXT, ruby TEXT, zh TEXT,
  audio_media_key TEXT);
CREATE TABLE confusable(group_key TEXT, ord INTEGER, source_id TEXT, item_type TEXT, merge_key TEXT, note_zh TEXT,
  PRIMARY KEY(group_key, ord));
CREATE TABLE synonym_note(note_key TEXT PRIMARY KEY, source_id TEXT, level INTEGER, title TEXT, members TEXT,
  explanation_zh TEXT, examples TEXT);
CREATE TABLE question(question_key TEXT PRIMARY KEY, source_id TEXT, level INTEGER, section TEXT, subtype TEXT,
  exam_ref TEXT, passage_key TEXT, ord INTEGER, stem TEXT, choices TEXT, answer INTEGER, explanation_zh TEXT,
  audio_media_key TEXT, explanation_ja TEXT);
CREATE TABLE kanji_mnemonic(literal TEXT, source_id TEXT, level INTEGER, components TEXT, mnemonic_ja TEXT,
  on_readings TEXT, kun_readings TEXT, glosses_ja TEXT, family TEXT, sort_key REAL, PRIMARY KEY(literal, source_id));
CREATE TABLE kanji_example(literal TEXT, source_id TEXT, ord INTEGER, ja TEXT, ruby TEXT, reading TEXT,
  PRIMARY KEY(literal, source_id, ord));
"""
# kanji_mnemonic / kanji_example and the extra columns (meaning_ja, forms, chapter, explanation_ja) are
# proposals not yet in content-pack.md v1; the app ignores unknown tables/columns (schema_minor rule).


def nfkc(s):
    return unicodedata.normalize("NFKC", s)


def u(s):
    """Book underline marks 【…】 -> spec markup."""
    return re.sub(r"【\s*】|【[\s\u3000]+】", "＿＿＿", s).replace("【", "<u>").replace("】", "</u>")


def b(s):
    return s.replace("【", "<b>").replace("】", "</b>")


def strip_marks(s):
    return re.sub(r"</?[bu]>", "", s).replace("【", "").replace("】", "")


def subtype_of(q):
    if q["section"] == "grammar":
        if "★" in (q["instruction"] or ""):
            return "文の組み立て"
        if "文章" in (q["instruction"] or ""):
            return "文章の文法"
        return "文法形式の判断"
    for k, v in INSTR_SUBTYPE:
        if k in (q["instruction"] or ""):
            return v
    return SUBTYPE.get((q["section"], q["mondai"])) if q["mondai"] in (3, 4) else "文脈規定"


def add_ichisatsu(db, data, sid, level):
    seen = {}
    for i, v in enumerate(data["vocab"]):
        mk = nfkc(f"{v['word']}|{v['reading']}")
        n = seen[mk] = seen.get(mk, 0) + 1
        key = f"{sid}:v:{mk}" + (f"#{n}" if n > 1 else "")
        tags = [t for t in [v["pos_section"], v["affix"], "コア" if v["tier"] == "core" else None,
                            "する動詞" if v["suru"] else None] if t]
        note = "／".join(filter(None, ["別讀：" + "、".join(v["alt_readings"]) if v["alt_readings"] else None,
                                       v.get("example")])) or None
        db.execute("INSERT INTO vocab(vocab_key,merge_key,source_id,level,sort_key,headword,reading,pos,meaning_zh,"
                   "note_ja,tags) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                   (key, mk, sid, level, i, v["word"], v["reading"], v["pos_section"], "", note,
                    json.dumps(tags, ensure_ascii=False)))
    for g in data["grammar"]:
        key = f"{sid}:g:{g['no']}"
        db.execute("INSERT INTO grammar(grammar_key,merge_key,source_id,level,pattern,meaning_zh,connection,note,"
                   "sort_key,meaning_ja,forms,chapter) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
                   (key, nfkc(g["pattern"]), sid, level, g["pattern"], "", g["connection"] or None,
                    "\n".join(g["notes"]) or None, g["no"], g["meaning"],
                    json.dumps(g["forms"], ensure_ascii=False), g["chapter"]))
        for o, ex in enumerate(g["examples"], 1):
            db.execute("INSERT INTO grammar_example(grammar_key,ord,ja,ruby,source_id) VALUES(?,?,?,?,?)",
                       (key, o, strip_marks(ex), b(ex), sid))
    for p in data["passages"]:
        db.execute("INSERT INTO passage(passage_key,source_id,level,title,ruby) VALUES(?,?,?,?,?)",
                   (f"{sid}:{p['id']}", sid, level, None, u(p["text"])))
    for q in data["questions"]:
        key = f"{sid}:q:{q['section']}:p{q['page']}:{q['mondai']}-{q['no']}"
        db.execute("INSERT OR IGNORE INTO question(question_key,source_id,level,section,subtype,exam_ref,passage_key,"
                   "ord,stem,choices,answer,explanation_ja) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
                   (key, sid, level, "vocab" if q["section"] == "vocabulary" else "grammar", subtype_of(q),
                    f"p.{q['page']}", f"{sid}:{q['passage']}" if q.get("passage") else None, q["no"], u(q["stem"]),
                    json.dumps([strip_marks(c) for c in q["options"]], ensure_ascii=False), q["answer"] - 1,
                    q.get("explanation")))


def add_oishii(db, entries, sid, level):
    for i, e in enumerate(entries):
        db.execute("INSERT OR IGNORE INTO kanji_mnemonic VALUES(?,?,?,?,?,?,?,?,?,?)",
                   (e["kanji"], sid, level, json.dumps(e["components"], ensure_ascii=False), e["mnemonic"] or None,
                    json.dumps(list(dict.fromkeys(e["on"])), ensure_ascii=False),
                    json.dumps(list(dict.fromkeys(e["kun"])), ensure_ascii=False),
                    json.dumps(e["glosses"], ensure_ascii=False), e["group"], i))
        for o, ex in enumerate(e["examples"], 1):
            db.execute("INSERT OR IGNORE INTO kanji_example VALUES(?,?,?,?,?,?)",
                       (e["kanji"], sid, o, ex["text"], ex["ruby"], ex["reading"]))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--books", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--cache", help="reuse intermediate JSON from this folder instead of re-reading PDFs")
    a = ap.parse_args()
    out = Path(a.out); out.mkdir(parents=True, exist_ok=True)
    (out / "intermediate").mkdir(exist_ok=True)
    pack = out / "personal-books.kpack"
    pack.unlink(missing_ok=True)
    db = sqlite3.connect(pack)
    db.executescript(SCHEMA)
    now = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    meta = {"format": "kotonoha-pack", "schema_version": "1", "schema_minor": "0", "pack_id": "personal-books",
            "pack_version": now[:10].replace("-", ""), "kind": "personal", "title": "我的參考書（個人內容包）",
            "created_at": now, "generator": "kotonoha-bookparse 0.1"}
    db.executemany("INSERT INTO pack_meta VALUES(?,?)", meta.items())
    report = {}
    for fname, sid, title, level, kind in BOOKS:
        pdf = Path(a.books) / fname
        cached = Path(a.cache) / f"{sid}.json" if a.cache else None
        if cached and cached.exists():
            data = json.loads(cached.read_text(encoding="utf-8"))
        elif not pdf.exists():
            print("skip (not found):", pdf); continue
        elif kind == "ichisatsu":
            data = ichisatsu.parse_book(extract.extract(pdf), extract.extract(pdf, ruby=True))
        else:
            data = oishii.parse(pdf)
        (out / "intermediate" / f"{sid}.json").write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")
        db.execute("INSERT INTO source VALUES(?,?,?,?,?,?,?,?,?)",
                   (sid, title, None, None, None, "proprietary", None, f"{title}（使用者自有書籍，僅供個人學習）", 0))
        (add_ichisatsu if kind == "ichisatsu" else add_oishii)(db, data, sid, level)
        report[sid] = {k: len(v) for k, v in data.items()} if isinstance(data, dict) else {"kanji": len(data)}
    db.commit()
    db.execute("PRAGMA user_version = 1")
    db.execute("VACUUM")
    db.close()
    print(json.dumps(report, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
