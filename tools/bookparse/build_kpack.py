"""Build the personal content pack (.kpack, docs/content-pack.md v1) from the user's own books.

Usage (on the user's PC):
    python build_kpack.py --books "I:/言の葉/參考資料" --out "I:/言の葉/個人內容包"

Writes personal-books.kpack plus the intermediate JSON per book. Nothing here contains book text;
the output must never be committed (redistributable=0).
"""
import argparse
import json
import re
import unicodedata
from pathlib import Path

import sys

import extract
import ichisatsu
import kiso_jiten
import oishii
import scanned

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "pipeline"))
from kpack import markup, pack as kpack  # noqa: E402  one schema for every pack: tools/pipeline/kpack/schema.sql

BOOKS = [  # (file name, source_id, title, level, parser)
    ("JLPT N2 この一冊で合格する.pdf", "book-ichisatsu-n2", "JLPT N2 この一冊で合格する", 2, "ichisatsu"),
    ("JLPT N1 この一冊で合格する.pdf", "book-ichisatsu-n1", "JLPT N1 この一冊で合格する", 1, "ichisatsu"),
    ("おいしいかんじ N1 .pdf", "book-oishii-kanji-n1", "おいしいかんじ N1", 1, "oishii"),
    ("違いをあらわす「基礎日本語辞典」 (角川ソフィア文庫).azw3", "book-kiso-jiten", "違いをあらわす「基礎日本語辞典」",
     None, "kiso"),
    # Scanned books: read from the page JSON in <out>/ocr/<source_id>/ (see scanned.py), not from the PDF.
    ("新日檢JLPT N1關鍵單字2500.pdf", "book-keyword2500-n1", "新日檢JLPT N1關鍵單字2500", 1, "scanned"),
    ("新日檢JLPT N2關鍵單字2,500.pdf", "book-keyword2500-n2", "新日檢JLPT N2關鍵單字2,500", 2, "scanned"),
]
# N1 book has no 表記/語形成, so its 問題 numbers mean different types: map by instruction text instead.
INSTR_SUBTYPE = [("読み方", "漢字読み"), ("漢字で書く", "表記"), ("使い方", "用法"), ("意味が最も近い", "言い換え類義"),
                 ("★", "文の組み立て"), ("文章", "文章の文法")]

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
    return "語形成" if q["mondai"] == 3 else "文脈規定"  # N2 問題3＝語形成; N1 has no 語形成


SECTION = {"vocabulary": "vocab", "vocab": "vocab", "grammar": "grammar", "reading": "reading",
           "listening": "listening"}


def add_ichisatsu(db, data, sid, level):
    rows, seen = [], {}
    for i, v in enumerate(data["vocab"]):
        mk = nfkc(f"{v['word']}|{v['reading']}")
        n = seen[mk] = seen.get(mk, 0) + 1
        tags = [t for t in [v["pos_section"], v["affix"], "コア" if v["tier"] == "core" else None,
                            "する動詞" if v["suru"] else None] if t]
        note = "／".join(filter(None, ["別讀：" + "、".join(v["alt_readings"]) if v["alt_readings"] else None,
                                       v.get("example")])) or None
        rows.append(dict(vocab_key=f"{sid}:v:{mk}" + (f"#{n}" if n > 1 else ""), merge_key=mk, source_id=sid,
                         level=level, sort_key=i, headword=v["word"], reading=v["reading"], pos=v["pos_section"],
                         meaning_zh=None, note_ja=note, tags=json.dumps(tags, ensure_ascii=False)))
    kpack.insert(db, "vocab", rows)
    grammar, examples = [], []
    for g in data["grammar"]:
        key = f"{sid}:g:{g['no']}"
        mk, other = markup.grammar_merge_key(ichisatsu.expand_variants(g["pattern"]))
        grammar.append(dict(grammar_key=key, merge_key=mk, source_id=sid, level=level,
                            pattern=g["pattern"], meaning_zh=None, connection=g["connection"] or None,
                            note="\n".join(g["notes"]) or None, sort_key=g["no"], meaning_ja=g["meaning"],
                            forms=json.dumps(list(dict.fromkeys(g["forms"] + other)), ensure_ascii=False),
                            chapter=g["chapter"]))
        examples += [dict(grammar_key=key, ord=o, ja=strip_marks(ex), ruby=b(ex), source_id=sid)
                     for o, ex in enumerate(g["examples"], 1)]
    kpack.insert(db, "grammar", grammar)
    kpack.insert(db, "grammar_example", examples)
    passages = [dict(passage_key=f"{sid}:{p['id']}", source_id=sid, level=level, title=None, ruby=u(p["text"]))
                for p in data["passages"]]
    questions, keys = [], set()
    for q in data["questions"]:
        exam = q.get("exam")
        if exam and q["section"] == "listening":
            key = f"{sid}:q:mock{exam}:listening{q['mondai']}-{q['no']}" + (f"({q['sub']})" if q.get("sub") else "")
        elif exam:
            key = f"{sid}:q:mock{exam}:{q['no']}"
        else:
            key = f"{sid}:q:{q['section']}:p{q['page']}:{q['mondai']}-{q['no']}"
        if key in keys:
            continue
        keys.add(key)
        passage_key = f"{sid}:{q['passage']}" if q.get("passage") else None
        if q["section"] == "listening":  # the script is the passage; the audio stays with the user
            passage_key = re.sub(r"\(\d\)$", "", key) + ":script"  # 質問1/2 share one script
            if passage_key not in keys:
                keys.add(passage_key)
                passages.append(dict(passage_key=passage_key, source_id=sid, level=level, title=q.get("track"),
                                     ruby=q["script"]))
        section = SECTION.get(q["section"], "reading")
        subtype = (q["instruction"] if section == "listening" else
                   subtype_of({**q, "section": "vocabulary" if section == "vocab" else section})
                   if section in ("vocab", "grammar") else None)
        sub_ref = f" 質問{q['sub']}" if q.get("sub") else ""
        ref = (f"模擬試験第{exam}回 聴解 問題{q['mondai']} {q['no']}番{sub_ref}" if exam and section == "listening" else
               f"模擬試験第{exam}回 問{q['no']}") if exam else (f"音声 {q['track']}" if q.get("track") else f"p.{q['page']}")
        questions.append(dict(question_key=key, source_id=sid, level=level, section=section, subtype=subtype,
                              exam_ref=ref, passage_key=passage_key, ord=q["no"], stem=u(q["stem"]),
                              choices=json.dumps([strip_marks(c) for c in q["options"]], ensure_ascii=False),
                              answer=q["answer"] - 1, explanation_ja=q.get("explanation")))
    kpack.insert(db, "passage", passages)
    kpack.insert(db, "question", questions)


def add_oishii(db, entries, sid, level):
    kanji, examples, seen = [], [], set()
    for i, e in enumerate(entries):
        if e["kanji"] in seen:  # the book shows a few kanji twice; keep the first full entry
            continue
        seen.add(e["kanji"])
        kanji.append(dict(literal=e["kanji"], source_id=sid, level=level,
                          components=json.dumps(e["components"], ensure_ascii=False), mnemonic_ja=e["mnemonic"] or None,
                          on_readings=json.dumps(list(dict.fromkeys(e["on"])), ensure_ascii=False),
                          kun_readings=json.dumps(list(dict.fromkeys(e["kun"])), ensure_ascii=False),
                          glosses_ja=json.dumps(e["glosses"], ensure_ascii=False), family=e["group"], sort_key=i))
        examples += [dict(literal=e["kanji"], source_id=sid, ord=o, ja=ex["text"], ruby=ex["ruby"], reading=ex["reading"])
                     for o, ex in enumerate(e["examples"], 1)]
    kpack.insert(db, "kanji_mnemonic", kanji)
    kpack.insert(db, "kanji_example", examples)


def add_kiso(db, entries, sid, level):
    # The book gives readings only for headwords; take related words' readings from the vocab already in this pack.
    reading = dict(k.split("|", 1) for (k,) in db.execute("SELECT merge_key FROM vocab") if "|" in k)
    notes = []
    for e in entries:
        head = e["kanji"] or e["kana"]
        members = [nfkc(f"{head}|{e['kana']}")] + [nfkc(f"{w}|{reading.get(w, '' if KANJI.search(w) else w)}")
                                                     for w in e["related"]]
        examples = [dict(ja=kiso_jiten.plain(x), ruby=x, zh=None) for x in e["examples"]]
        notes.append(dict(note_key=f"{sid}:{head}", source_id=sid, level=level, title="／".join([head, *e["related"]]),
                          members=json.dumps(members, ensure_ascii=False), explanation_zh=None,
                          explanation_ja="\n".join(e["paragraphs"]),
                          examples=json.dumps(examples, ensure_ascii=False) if examples else None))
    kpack.insert(db, "synonym_note", notes)


def add_scanned(db, entries, sid, level):
    rows, examples, seen, bad = [], [], {}, []
    for i, e in enumerate(entries):
        if not e.get("word") or not e.get("reading"):
            continue
        mk = nfkc(f"{e['word']}|{e['reading']}")
        n = seen[mk] = seen.get(mk, 0) + 1
        key = f"{sid}:v:{mk}" + (f"#{n}" if n > 1 else "")
        note = "／".join(filter(None, [
            "別寫：" + "、".join(e["alt_words"]) if e.get("alt_words") else None,
            "別讀：" + "、".join(e["alt_readings"]) if e.get("alt_readings") else None,
            "活用：" + scanned.forms_text(e.get("forms")) if e.get("forms") else None, e.get("note")])) or None
        rows.append(dict(vocab_key=key, merge_key=mk, source_id=sid, level=level, sort_key=i, headword=e["word"],
                         reading=e["reading"], pitch=e.get("pitch") or None, pos=e.get("pos") or None,
                         meaning_zh=e.get("meaning_zh") or None, note_ja=note,
                         tags=json.dumps([e["tag"]] if e.get("tag") else [], ensure_ascii=False)))
        ex = []
        if e.get("example_ruby"):  # the scans set digits apart with a space ("10 年"); the sentence has none
            ex.append(("example", re.sub(r"(?<=\d) | (?=\d)", "", e["example_ruby"]), e.get("example_zh")))
        for r in e.get("related") or []:
            w = r.get("word") or r.get("text")
            if w:
                ruby = f"{{{w}|{r['reading']}}}" if r.get("word") and r.get("reading") and r["reading"] != w else w
                ex.append(("antonym" if r.get("type") == "相反字" else "related", ruby, r.get("meaning_zh")))
        bad += [f"{e.get('id')}: {ruby}" for _, ruby, _ in ex if markup.problems(ruby)]
        examples += [dict(vocab_key=key, ord=o, kind=k, ja=markup.plain(ruby), ruby=ruby, zh=zh or None,
                          source_id=sid) for o, (k, ruby, zh) in enumerate(ex, 1) if not markup.problems(ruby)]
    if bad:
        print(f"{sid}：{len(bad)} 句標記有誤，未收錄：", *bad[:10], sep="\n  ")
    kpack.insert(db, "vocab", rows)
    kpack.insert(db, "vocab_example", examples)


KANJI = re.compile(r"[\u3400-\u9fff々]")
ADD = {"ichisatsu": add_ichisatsu, "oishii": add_oishii, "kiso": add_kiso, "scanned": add_scanned}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--books", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--cache", help="reuse intermediate JSON from this folder instead of re-reading PDFs")
    a = ap.parse_args()
    out = Path(a.out); out.mkdir(parents=True, exist_ok=True)
    (out / "intermediate").mkdir(exist_ok=True)
    parsed, report = [], {}
    for fname, sid, title, level, kind in BOOKS:
        pdf = Path(a.books) / fname
        cached = Path(a.cache) / f"{sid}.json" if a.cache else None
        if cached and cached.exists():
            data = json.loads(cached.read_text(encoding="utf-8"))
        elif kind == "scanned":
            if not (out / "ocr" / sid).is_dir():
                print("略過（還沒有辨識結果）：", out / "ocr" / sid); continue
            data = scanned.load(out / "ocr" / sid)
        elif not pdf.exists():
            print("略過（找不到檔案）：", pdf); continue
        else:
            print("解析中：", fname, flush=True)
            if kind == "ichisatsu":
                pages = extract.extract(pdf)
                data = ichisatsu.parse_book(pages, extract.extract(pdf, ruby=True),
                                            extract.extract_columns(pdf, ichisatsu.script_pages(pages)))
            elif kind == "kiso":
                try:
                    data = kiso_jiten.parse(pdf)
                except ImportError:
                    print("略過（請先執行 pip install mobi）：", fname); continue
            else:
                data = oishii.parse(pdf)
        (out / "intermediate" / f"{sid}.json").write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")
        parsed.append((sid, title, level, kind, data))
        report[sid] = {k: len(v) for k, v in data.items()} if isinstance(data, dict) else {"entries": len(data)}
    sources = [dict(source_id=sid, title=title, author="（書籍出版社）", url=None, version=None, license="proprietary",
                    license_url=None, attribution=f"{title}（使用者自有書籍，僅供個人學習）", redistributable=0)
               for sid, title, *_ in parsed]
    pack = out / "personal-books.kpack"
    tmp = out / "personal-books.tmp.kpack"  # build aside so a failed run never destroys the last good pack
    with kpack.create(tmp, pack_id="personal-books", pack_version="1.2.0", kind="personal",
                      title="我的參考書（個人內容包）", sources=sources) as db:
        for sid, title, level, kind, data in parsed:
            ADD[kind](db, data, sid, level)
    errors = kpack.validate(tmp)
    if errors:
        print("格式檢查失敗，未覆蓋舊的內容包：", *errors, sep="\n")
        sys.exit(1)
    tmp.replace(pack)
    print(json.dumps(report, ensure_ascii=False, indent=1))
    print("完成，格式檢查通過：", pack)


if __name__ == "__main__":
    main()
