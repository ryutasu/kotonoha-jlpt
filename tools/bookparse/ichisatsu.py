"""Parser for the 'JLPT N1/N2 この一冊で合格する' series (日本語の森).

Input: list of page texts from extract.py. Output: dict of vocab / grammar / questions.
"""
import re
import unicodedata

CIRCLED = {chr(0x2460 + i): i + 1 for i in range(20)}  # ①..⑳
NOISE = re.compile(r"^(https?://|JLPT N\d ?この1冊|J+L+P+T+|文字・語彙 \d+$|文法 \d+$|読解 \d+$|聴解 \d+$)")
VOCAB_HEAD = re.compile(r"^(.+?)\s*[（(](.+?)[）)]\s*(\d+)個$|^(.+?)\s+(\d+)個$")
GRAMMAR_ID = re.compile(r"^(\d{2,3})$")
QHEAD = re.compile(r"^問題(\d+)\s*(.*)$")
OPT = re.compile(r"(?:^|\s)([1-4])\s+(?=\S)")
ANS = re.compile(r"([①-⑳])\s*(\d)(?:\s*[（(]([^）)]*)[）)])?")
QTYPE = {"漢字読み": "kanji_reading", "表記": "orthography", "語形成": "word_formation",
         "文脈規定": "context", "言い換え類義": "paraphrase", "用法": "usage"}


def clean_lines(text):
    lines = [l.strip() for l in text.split("\n") if l.strip() and not NOISE.match(l.strip())]
    if lines and re.fullmatch(r"\d{1,3}", lines[-1]) and int(lines[-1]) > 20:
        lines.pop()  # printed page number (question numbers stay: they never end a page above 20)
    return lines


def kana_only(s):
    return all(unicodedata.name(c, "").startswith(("HIRAGANA", "KATAKANA")) or c in "ー〜～・" for c in s)


# ---------------- vocab ----------------
RUBY = re.compile(r"\{([^|{}]+)\|([^|{}]+)\}")


def plain(s):
    return RUBY.sub(r"\1", s)


def kana_reading(s, alt=0):
    """{汚|よご/けが}す -> よごす (alt=0) / けがす (alt=1)."""
    def pick(m):
        opts = m.group(2).split("/")
        return opts[min(alt, len(opts) - 1)]
    return RUBY.sub(pick, s)


def readings(token):
    """All readings of a token: furigana alternatives and 'a/b' kana alternatives."""
    n = max([len(m.group(2).split("/")) for m in RUBY.finditer(token)] or [1])
    out = [kana_reading(token, k) for k in range(n)]
    if n == 1 and "/" in out[0] and "{" not in token:
        out = out[0].split("/")
    return list(dict.fromkeys(out))


def parse_vocab_line(line, section, tier, page):
    prefix = None
    if not line.startswith("□"):  # e.g. "〜差 □ 気温差 きおんさ" (affix group label)
        head, _, rest = line.partition("□")
        prefix, line = plain(head).strip() or None, "□" + rest
    out = []
    for part in line.split("□")[1:]:
        part = part.strip()
        if not part:
            continue
        suru = bool(re.search(r"[（(]する[）)]", part))
        na = bool(re.search(r"[（(]な[）)]", part))
        part = re.sub(r"[（(](する|な|の|に)[）)]", "", part).strip()
        toks = part.split()
        if "{" in toks[0] or len(toks) == 1:  # furigana style (N1) or kana-only word
            word, rs = plain(toks[0]), readings(toks[0])
            example = " ".join(toks[1:]) or None
        else:  # 'word reading' style (N2)
            word, rs, example = toks[0], readings(toks[1]), None
        if word.startswith(("〜", "～")) and "、" in rs[0]:  # affix + list of examples
            example, rs = rs[0], [word]
        out.append({"word": word, "reading": rs[0], "alt_readings": rs[1:], "example": example,
                    "suru": suru, "na": na, "pos_section": section,
                    "tier": tier, "affix": prefix, "page": page})
    return out


SECTION = re.compile(r"^((?:名詞|動詞|い ?形容詞|な ?形容詞|副詞|カタカナ|接続詞|接頭語|接尾語|慣用表現|尊敬語|謙譲語|敬語)"
                     r"[^□、。]{0,14}?)(?:\s*\d+個|\s+まずは|\s+これを|$)")


def parse_vocab(pages):
    out, section, tier = [], None, None
    for pno, text in pages:
        for l in clean_lines(text.replace("【", "").replace("】", "")):
            p = plain(l)
            if "まずはこれを覚えよう" in p:
                tier = "core"
            elif "これを覚えれば合格" in p:
                tier = "pass"
            m = SECTION.match(p)
            if m and "□" not in l:
                section = unicodedata.normalize("NFKC", re.sub(r"\s", "", m.group(1)))
                continue
            if "□" in l:
                out.extend(parse_vocab_line(l, section, tier, pno))
    return out


# ---------------- grammar ----------------
TOC_CHAPTER = re.compile(r"^(\d{1,2})\s+(.+?)\s+(\d{2,3})$")


def toc_chapters(pages):
    """Grammar chapter titles from the table of contents ('1 「もの」シリーズ 160')."""
    titles, expect = [], 1
    for t in pages[:14]:
        for l in clean_lines(t):
            m = TOC_CHAPTER.match(l)
            if m and int(m.group(1)) == expect:
                titles.append(m.group(2)); expect += 1
    return titles


def parse_grammar(pages, chapters=()):
    entries, cur, field, last_no, chap_idx, seen_q = [], None, None, 0, 0, False
    for pno, text in pages:
        lines = clean_lines(text)
        for i, l in enumerate(lines):
            ahead = lines[i + 1:i + 4]
            if GRAMMAR_ID.match(l) and last_no < int(l) <= last_no + 3 and len(ahead) >= 2 \
                    and any(a.startswith(("意味", "例 ")) for a in ahead[1:]):
                if seen_q:
                    chap_idx, seen_q = chap_idx + 1, False
                last_no = int(l)
                cur = {"no": last_no, "pattern": None, "meaning": [], "connection": [], "forms": [],
                       "notes": [], "examples": [], "page": pno,
                       "chapter": chapters[chap_idx] if chap_idx < len(chapters) else None}
                entries.append(cur)
                field = "pattern"
                continue
            if QHEAD.match(l) or l.startswith("〇問題"):  # practice block: entry finished
                cur, seen_q = None, bool(entries)
                continue
            if cur is None:
                continue
            if re.fullmatch(r"[ぁ-ゖ]{1,4}", l) and i + 1 < len(lines) and GRAMMAR_ID.match(lines[i + 1]):
                continue  # stray furigana above the next entry's number
            if field == "pattern":
                cur["pattern"] = l
                field = None
                continue
            if l.startswith("意味"):
                field = "meaning"; l = l[2:].strip()
            elif l.startswith("接続"):
                field = "connection"; l = l[2:].strip()
            elif l.startswith("例 "):
                field = "forms"; l = l[2:].strip()
            elif l.startswith(("※", "＊")):
                cur["notes"].append(l); continue
            m = re.match(r"^([1-9])(?:\s+(.*))?$", l)
            if m and (m.group(2) or field in ("forms", "example", "connection")) and field != "pattern":
                if m.group(2) is None and field == "meaning":
                    continue
                cur["examples"].append(m.group(2) or "")
                field = "example"; continue
            if field == "connection" and " / " in l and not l.startswith(("V", "N", "イA", "ナA", "普通形")):
                cur["forms"].append(l); field = "forms"; continue
            if field == "meaning":
                cur["meaning"].append(l)
            elif field == "connection":
                cur["connection"].append(l)
            elif field == "forms":
                cur["forms"].append(l)
            elif field == "example" and cur["examples"]:
                sep = "\n" if re.match(r"^\S{1,6}「", l) else ""
                cur["examples"][-1] += sep + l
    for e in entries:
        e["meaning"] = "\n".join(e["meaning"])
        e["connection"] = "\n".join(e["connection"])
        e["forms"] = [f.strip() for f in " / ".join(e["forms"]).split(" / ") if f.strip()]
        e["examples"] = [x for x in e["examples"] if x]
    return entries


# ---------------- questions ----------------
def split_options(line):
    """'1 あ 2 い 3 う 4 え' -> {1:'あ',...}; returns None if line doesn't start with an option."""
    if not re.match(r"^[1-4]\s+\S", line):
        return None
    parts = OPT.split(" " + line)
    res = {}
    for k, v in zip(parts[1::2], parts[2::2]):
        res[int(k)] = v.strip()
    return res


def parse_questions(pages, section):
    """4-option questions; answers come on '正答' lines keyed by circled numbers.

    Passage cloze (文章の文法) keeps the passage once and links its blanks to it.
    """
    lines = [(p, l) for p, t in pages for l in clean_lines(t)]
    qs, passages, pending = [], [], []
    qtype = instr = passage = cur = None
    buf, ans_text = [], ""

    def flush_answers():
        nonlocal pending, ans_text
        for circ, n, note in ANS.findall(ans_text):
            for q in pending:
                if q["no"] == CIRCLED[circ]:
                    q["answer"] = int(n)
                    if note:
                        q["explanation"] = note
        pending, ans_text = [], ""

    i = 0
    while i < len(lines):
        pno, l = lines[i]
        nxt = lines[i + 1][1] if i + 1 < len(lines) else ""
        i += 1
        m = QHEAD.match(l)
        if m and ("選び" in l or "読んで" in l or "選び" in nxt):
            qtype, instr, buf, cur, passage = int(m.group(1)), m.group(2), [], None, None
            continue
        if l.startswith("正答"):
            ans_text = l[2:]
            while i < len(lines) and (ANS.search(lines[i][1]) or lines[i][1].startswith("（")) \
                    and not QHEAD.match(lines[i][1]):
                ans_text += " " + lines[i][1]; i += 1
            flush_answers(); cur = None; buf = []
            continue
        if l.startswith(("意味 ", "接続 ")):  # back in a grammar entry: questions ended
            qtype = cur = passage = None; buf = []
        if qtype is None:
            continue
        if instr is not None and not buf and cur is None and (l.startswith(("なさい", "に入る", "入る", "最もよい")) or re.fullmatch(r"\d+ \d+", l)):
            instr += l  # wrapped instruction (and the 'NN NN' range marker of cloze heads)
            continue
        if re.fullmatch(r"\d{1,2}", l):
            starts_opts = split_options(nxt) is not None
            cloze = instr and "文章" in instr
            if cloze and not starts_opts:  # inline blank marker inside the passage
                buf.append(f"［{l}］")
                continue
            if cloze and passage is None and buf:
                passage = {"id": f"p{pno}_{len(passages)}", "mondai": qtype, "instruction": instr,
                           "text": "\n".join(buf), "page": pno}
                passages.append(passage)
            if buf or cloze:
                cur = {"section": section, "mondai": qtype, "instruction": instr, "no": int(l),
                       "stem": "" if cloze else "\n".join(buf), "options": {}, "answer": None,
                       "page": pno, "passage": passage["id"] if cloze and passage else None}
                qs.append(cur); pending.append(cur); buf = []
                continue
        opts = split_options(l) if cur is not None else None
        if opts and (cur["options"] or 1 in opts):
            cur["options"].update(opts)
            continue
        if cur is not None and not cur["options"] and not cur["passage"]:
            cur["stem"] += l  # stem wrapped past the question number
            continue
        if cur is not None and cur["options"] and len(cur["options"]) < 4:
            cur["options"][max(cur["options"])] += l  # wrapped option text
            continue
        cur = None
        if passage is not None and qs and qs[-1]["passage"] == passage["id"]:
            passage = None  # text after a cloze block starts a new passage
        buf.append(l)
    flush_answers()
    for q in qs:
        q["options"] = [q["options"].get(k, "") for k in range(1, 5)]
    return [q for q in qs if any(q["options"])], passages


# ---------------- driver ----------------
def classify(pages):
    """Split the book into page ranges by its own headings (no hard-coded page numbers)."""
    kinds = []
    zone = None
    for i, t in enumerate(pages):
        head = t[:400]
        if "□" in t and t.count("□") >= 6:
            zone = "vocab"
        elif re.search(r"問題1\s*【", head) and zone in ("vocab", None):
            zone = "vocab_q"
        elif "意味" in t and "接続" in t:
            zone = "grammar"
        elif "読解を解くコツ" in head or "読解問題を解くコツ" in head:
            zone = "reading"
        elif "模擬試験" in head and "問題用紙" in t:
            zone = "mock"
        kinds.append(zone)
    return kinds


def parse_book(pages, ruby_pages=None):
    """pages: furigana-free text; ruby_pages: same pages with {漢字|かな} (needed for N1 word lists)."""
    kinds = classify(pages)
    ruby_pages = ruby_pages or pages
    pick = lambda k: [(i + 1, t) for i, t in enumerate(pages) if kinds[i] == k]
    out = {
        "vocab": parse_vocab([(i + 1, ruby_pages[i]) for i, k in enumerate(kinds) if k == "vocab"]),
        "grammar": parse_grammar(pick("grammar"), toc_chapters(pages)),
    }
    vq, vp = parse_questions(pick("vocab_q"), "vocabulary")
    gq, gp = parse_questions(pick("grammar"), "grammar")
    out["questions"], out["passages"] = vq + gq, vp + gp
    return out
