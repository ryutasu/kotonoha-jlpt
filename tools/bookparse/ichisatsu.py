"""Parser for the 'JLPT N1/N2 この一冊で合格する' series (日本語の森).

Input: list of page texts from extract.py. Output: dict of vocab / grammar / questions.
"""
import re
import unicodedata

CIRCLED = {chr(0x2460 + i): i + 1 for i in range(20)}  # ①..⑳
NOISE = re.compile(r"^(https?://|模擬試験 第\d回|JLPT N\d ?この1冊|J+L+P+T+|文字・語彙 \d+$|文法 \d+$|読解 \d+$|聴解 \d+$)")
VOCAB_HEAD = re.compile(r"^(.+?)\s*[（(](.+?)[）)]\s*(\d+)個$|^(.+?)\s+(\d+)個$")
GRAMMAR_ID = re.compile(r"^(\d{2,3})$")
QHEAD = re.compile(r"^問題(\d+)\s*(.*)$")
OPT = re.compile(r"(?:^|\s)([1-4])\s+(?=\S)")
ANS = re.compile(r"([①-⑳])\s*(\d)(?:\s*[（(]([^）)]*)[）)])?")


def clean_lines(text):
    lines = [l.strip() for l in text.split("\n") if l.strip() and not NOISE.match(l.strip())]
    if lines and re.fullmatch(r"\d{1,4}", lines[-1]):
        lines.pop()  # printed page number (a question number never ends a page: its options follow)
    return lines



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
        if instr is not None and not buf and cur is None and (l.startswith(("なさい", "に入る", "入る", "最もよい", "よいもの", "対する答え")) or re.fullmatch(r"\d+ \d+", l)):
            instr += l  # wrapped instruction (and the 'NN NN' range marker of cloze heads)
            continue
        if re.fullmatch(r"\d{1,2}", l):
            starts_opts = split_options(nxt) is not None
            cloze = instr and "文章" in instr and "問い" not in instr
            if cloze and not starts_opts:  # inline blank marker inside the passage
                buf.append(f"［{l}］")
                continue
            reading = instr and "問い" in instr
            if reading and buf:
                # the question sits right above its number; whatever came before it is the passage
                if len(buf) > 2 or passage is None:
                    passage = {"id": f"p{pno}_{len(passages)}", "mondai": qtype, "instruction": instr,
                               "text": "\n".join(buf[:-1]), "page": pno}
                    passages.append(passage)
                cur = {"section": section, "mondai": qtype, "instruction": instr, "no": int(l),
                       "stem": buf[-1], "options": {}, "answer": None, "page": pno, "passage": passage["id"]}
                qs.append(cur); pending.append(cur); buf = []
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
        if cur is not None and not cur["options"] and (not cur["passage"] or cur["stem"]):
            cur["stem"] += l  # stem wrapped past the question number
            continue
        if cur is not None and cur["options"] and len(cur["options"]) < 4:
            cur["options"][max(cur["options"])] += l  # wrapped option text
            continue
        cur = None
        if passage is not None and qs and qs[-1]["passage"] == passage["id"] and not (instr and "問い" in instr):
            passage = None  # text after a cloze block starts a new passage
        buf.append(l)
    flush_answers()
    for q in qs:
        q["options"] = [q["options"].get(k, "") for k in range(1, 5)]
    return [q for q in qs if any(q["options"])], passages


# ---------------- driver ----------------
def classify(pages):
    """Split the book into zones by its own headings (no hard-coded page numbers)."""
    kinds, zone, exam = [], None, 0
    for t in pages:
        head = t[:400]
        if "□" in t and t.count("□") >= 6:
            zone = "vocab"
        elif re.search(r"問題1\s*【", head) and zone in ("vocab", None):
            zone = "vocab_q"
        elif "意味" in t and "接続" in t and not zone or zone in ("vocab_q", "grammar") and "意味" in t and "接続" in t:
            zone = "grammar"
        elif "読解を解くコツ" in head or "読解問題を解くコツ" in head:
            zone = "reading"
        elif zone == "reading" and "解き方の説明と練習問題" in head:
            zone = "listening"
        elif "問題用紙" in t and "Listening" in t:
            zone = "mock_listen"
        elif "問題用紙" in t and ("言語知識" in t or "Language" in t):
            exam += 1
            zone = "mock"
        elif "正答表" in head:
            zone = "mock_key"
        elif "聴解スクリプト" in head:
            zone = "mock_script"
        kinds.append((zone, exam) if zone and zone.startswith("mock") else zone)
    return kinds


KEY_ITEM = re.compile(r"(\d+)(?:\((\d)\))?\s*([①-⑳])(?:\s*[（(](\d+)[）)])?")


def parse_answer_key(text):
    """Mock-exam 正答表 page -> {"exam": n, "lang": {no: (answer, order)}, "listen": {(mondai, no): answer},
    "section": {mondai: 'vocab'|'grammar'|'reading'}}."""
    m = re.search(r"第\s*(\d)\s*回", text)
    key = {"exam": int(m.group(1)) if m else None, "lang": {}, "listen": {}, "section": {}}
    part, sec, mondai = "lang", None, None
    for l in text.replace("［", " ").replace("］", " ").split("\n"):
        if "文字・語彙" in l:
            sec = "vocab"
        elif "（文法）" in l:
            sec = "grammar"
        elif l.strip() == "読解":
            sec = "reading"
        elif l.strip() == "聴解":
            part = "listen"
        mm = re.match(r"^問題\s*(\d+)\s*(.*)$", l.strip())
        if mm:
            mondai, l = int(mm.group(1)), mm.group(2)
            if part == "lang":
                key["section"][mondai] = sec
        for no, sub, circ, order in KEY_ITEM.findall(l):
            if part == "lang":
                key["lang"][int(no)] = (CIRCLED[circ], order or None)
            else:
                key["listen"][(mondai, f"{no}({sub})" if sub else no)] = CIRCLED[circ]
    return key


def is_explanation(text):
    return "解説" in clean_lines(text)[:3]


def parse_explanations(pages):
    """Reading-practice 解説 pages: stem, per-option notes, answer."""
    out = []
    for pno, text in pages:
        if not is_explanation(text):
            continue
        lines = clean_lines(text)
        cur, opt = None, None
        for l in lines[lines.index("解説") + 1:]:
            if re.fullmatch(r"\d{1,2}", l) and (cur is None or not cur["notes"]):
                continue
            m = re.match(r"^([1-4])\s+(.*)$", l)
            if l.startswith(("正答", "解答")) and cur:
                a = re.search(r"\d", l)
                cur["answer"] = int(a.group()) if a else None
                out.append(cur); cur = None
            elif m and cur is not None:
                opt = int(m.group(1)); cur["notes"][opt] = ""
            elif cur is not None and opt is None and not cur["notes"]:
                cur["stem"] += l
            elif cur is not None and opt:
                cur["notes"][opt] += l
            elif cur is None:
                cur, opt = {"stem": l, "notes": {}, "page": pno}, None
    return out


TRACK = re.compile(r"^\d{2}\s?-\s?\d{2}$")
LISTEN_TYPE = {1: "課題理解", 2: "ポイント理解", 3: "概要理解", 4: "即時応答", 5: "統合理解"}


GROUP_ANS = re.compile(r"[（(](\d+)番[）)]\s*(\d)")


OPTION = r"^(\S{1,3}：\s*)?[1-4]\s+\S"
SCRIPT_FOOTER = re.compile(r"^(模擬試験|聴解スクリプト|https?://|JL[A-Z]*$|\d+$)|この[1一]冊で合格す")


def listening_question(blk):
    """Script block -> question dict, or None when it is not a 3/4-choice item with one answer."""
    body, opts, tail = list(blk["lines"]), [], ""
    while body:
        l = body.pop()
        if re.match(OPTION, l):
            opts.insert(0, re.sub(r"^(\S{1,3}：\s*)?[1-4]\s+", "", l) + tail); tail = ""
        elif body and re.match(OPTION, body[-1]) and len(body[-1]) >= 25 and len(l) <= 15:
            tail = l + tail  # a long option wrapped onto the next line
        elif opts:
            body.append(l); break
        else:
            tail = ""  # page footer or colophon cut into the column after the last option
    if not blk.get("answer") or len(opts) < 3:
        return None
    if re.match(r"^\S{1,3}：\s*$", body[-1] if body else ""):
        body.pop()  # speaker label left alone after its inline options ('男： 1 …')
    question = body.pop() if body and blk["mondai"] in (1, 2, 3) and body[-1].endswith(("か。", "か", "か？")) else ""
    return {"section": "listening", "mondai": blk["mondai"], "instruction": LISTEN_TYPE.get(blk["mondai"]),
            "no": blk.get("ban") or 0, "stem": question, "options": opts, "answer": blk["answer"],
            "page": blk["page"], "track": blk["track"], "script": "\n".join(body)}


def parse_listening(pages):
    """Listening practice scripts: '音声' [track], script, question, options, '正答 N' (several per page).

    即時応答 answers come grouped after the last item ('正答 (1番) 2 (2番) 1 …').
    The audio itself is not in the PDF; the track id lets the app link the user's own audio files later.
    """
    mondai, ban, blocks, open_blk = None, None, [], None
    for pno, text in pages:
        if "〇問題" in text:  # worked example pages, not questions
            continue
        lines = clean_lines(text)
        for i, l in enumerate(lines):
            m = re.match(r"^問題(\d)$", l)
            if m:
                mondai, open_blk = int(m.group(1)), None
            m = re.fullmatch(r"(\d{1,2})番", l)
            if m:
                ban = int(m.group(1))
                continue
            if l.startswith("音声"):
                track = l[2:].strip().replace(" ", "")
                for near in (lines[i - 1] if i else "", lines[i + 1] if i + 1 < len(lines) else ""):
                    if not track and TRACK.match(near):
                        track = near.replace(" ", "")
                open_blk = {"mondai": mondai, "ban": ban, "track": track or None, "page": pno, "lines": []}
                blocks.append(open_blk)
                continue
            if l.startswith("正答") or GROUP_ANS.match(l):
                pairs = GROUP_ANS.findall(l)
                if pairs:
                    for n, a in pairs:
                        for blk in blocks:
                            if blk["mondai"] == mondai and blk["ban"] == int(n) and not blk.get("answer"):
                                blk["answer"] = int(a)
                else:
                    a = re.fullmatch(r"正答\s*(\d)", l)
                    if open_blk and a:
                        open_blk["answer"] = int(a.group(1))
                open_blk = None
                continue
            if open_blk is not None and not TRACK.match(l) and l != "ばん":
                open_blk["lines"].append(l)
    return [q for q in map(listening_question, blocks) if q]


SCRIPT_HEAD = re.compile(r"【\s*(例|\d{1,2}\s*番)([^正】]*)正\s*答\s*((?:1\s*)?[①-⑳](?:\s*2\s*[①-⑳])?)?\s*】")


def parse_mock_scripts(pdf_pages, exam, key=None):
    """Mock-exam listening scripts: two columns per page, items headed '【3番 01-04 正答 ②】'."""
    text = "\n".join(pdf_pages)
    text = re.sub(r"【([^】]*?)\n([^】]*?)】", r"【\1 \2】", text)  # headers wrapped over two lines
    text = re.sub(r"(?m)^［([1-4])］\s*", r"\1 ", text)  # option number in small type read as a blank
    mondai, blocks, cur, key = None, [], None, key or {}
    for l in clean_lines(text):
        m = re.match(r"^問題\s*([1-5１-５])$", l)
        if m:
            mondai = int(unicodedata.normalize("NFKC", m.group(1))); cur = None
            continue
        h = SCRIPT_HEAD.search(l)
        if h:
            ban = re.sub(r"\D", "", h.group(1))
            t = re.search(r"(\d{2})\s*-\s*(\d{2})", re.sub(r"[［］]", "", h.group(2)))
            cur = None if h.group(1) == "例" else {
                "mondai": mondai, "ban": int(ban), "page": None, "lines": [],
                "track": f"{t.group(1)}-{t.group(2)}" if t else None,
                "answers": [CIRCLED[c] for c in re.findall("[①-⑳]", h.group(3) or "")]}
            if cur:
                cur["answer"] = cur["answers"][0] if len(cur["answers"]) == 1 else key.get(f"{exam}:{mondai}-{ban}")
                blocks.append(cur)
            continue
        if cur is not None and not SCRIPT_FOOTER.search(l):
            cur["lines"].append(l)
    out = []
    for blk in (b for blk in blocks for b in split_questions(blk, exam, key)):
        q = listening_question(blk)
        if q:
            q.update(exam=exam, page=None, **({"sub": blk["sub"], "stem": blk["stem"]} if "sub" in blk else {}))
            out.append(q)
    return out


def split_questions(blk, exam, key):
    """統合理解 3番: one script, then '質問1 …' and '質問2 …', each with its own options and answer."""
    at = [i for i, l in enumerate(blk["lines"]) if re.match(r"^質問\s*[12]", l)]
    if len(at) != 2:
        return [blk]
    out = []
    for n, (a, z) in enumerate(zip(at, at[1:] + [len(blk["lines"])]), 1):
        answer = (blk["answers"][n - 1] if len(blk["answers"]) == 2
                  else key.get(f"{exam}:{blk['mondai']}-{blk['ban']}({n})"))
        out.append(dict(blk, sub=n, answer=answer, stem=re.sub(r"^質問\s*[12]\s*", "", blk["lines"][a]),
                        lines=blk["lines"][:at[0]] + blk["lines"][a + 1:z]))
    return out


def norm(s):
    return re.sub(r"[\s【】]", "", s)


def script_pages(pages):
    """Page numbers of the mock-exam listening scripts (they need column-wise text)."""
    return [i + 1 for i, k in enumerate(classify(pages)) if isinstance(k, tuple) and k[0] == "mock_script"]


def parse_book(pages, ruby_pages=None, column_pages=None):
    """pages: furigana-free text; ruby_pages: same pages with {漢字|かな} (needed for N1 word lists);
    column_pages: {page_no: text read column by column} for script_pages()."""
    kinds = classify(pages)
    ruby_pages = ruby_pages or pages
    pick = lambda k: [(i + 1, t) for i, t in enumerate(pages) if kinds[i] == k]
    out = {
        "vocab": parse_vocab([(i + 1, ruby_pages[i]) for i, k in enumerate(kinds) if k == "vocab"]),
        "grammar": parse_grammar(pick("grammar"), toc_chapters(pages)),
    }
    vq, vp = parse_questions(pick("vocab_q"), "vocabulary")
    gq, gp = parse_questions(pick("grammar"), "grammar")
    # reading practice: questions on content pages, answers + notes on the following 解説 pages
    rpages = pick("reading")
    rq, rp = parse_questions([(p, t) for p, t in rpages if not is_explanation(t)], "reading")
    expl = {norm(e["stem"]): e for e in parse_explanations(rpages)}
    for q in rq:
        e = expl.get(norm(q["stem"]))
        if e:
            q["answer"] = e["answer"]
            notes = [f"{k}：{v}" for k, v in sorted(e["notes"].items()) if v]
            q["explanation"] = "\n".join(notes) or None
    unanswered = [q for q in rq if not q["answer"]]
    rq = [q for q in rq if q["answer"]]
    mq, mp = [], []
    keys = {}
    for i, k in enumerate(kinds):
        if isinstance(k, tuple) and k[0] == "mock_key":
            key = parse_answer_key(pages[i])
            if key["exam"] and key["lang"]:
                keys[key["exam"]] = key
    for exam, key in sorted(keys.items()):
        qs, ps = parse_questions([(i + 1, t) for i, t in enumerate(pages) if kinds[i] == ("mock", exam)], "mock")
        for q in qs:
            ans = key["lang"].get(q["no"])
            q["answer"], order = ans if ans else (None, None)
            if order:
                q["explanation"] = order
            q["section"] = key["section"].get(q["mondai"]) or "mock"
            q["exam"] = exam
        mq += [q for q in qs if q["answer"]]
        mp += ps
    out["mock_listening_key"] = {f"{e}:{m}-{n}": a for e, k in keys.items() for (m, n), a in k["listen"].items()}
    lq = parse_listening(pick("listening"))
    by_exam = {}
    for n, t in sorted((column_pages or {}).items()):
        m = re.search(r"第\s*(\d)\s*回", pages[n - 1][:300])
        exam = int(m.group(1)) if m else (max(by_exam) if by_exam else 1)
        by_exam.setdefault(exam, []).append(t)
    for exam, texts in by_exam.items():
        lq += parse_mock_scripts(texts, exam, out["mock_listening_key"])
    out["questions"] = vq + gq + rq + mq + lq
    out["passages"] = vp + gp + rp + mp
    out["unanswered_reading"] = [(q["page"], q["stem"][:30]) for q in unanswered]
    return out


def expand_variants(pattern):
    """Spell out this book's shorthand as '/'-separated forms for markup.grammar_merge_key (§4.8.1).

    '〜ないでは（ずには）おかない' -> '〜ないではおかない / 〜ずにはおかない': a parenthesis that does not start
    with 〜 replaces everything between the leading 〜 and itself. 'お / ご〜願う' -> 'お〜願う / ご〜願う'.
    """
    m = re.match(r"^([〜～]?)([^（(〜～]+)[（(]([^〜～）)]+)[）)](.*)$", pattern)
    if m:
        pattern = f"{m[1]}{m[2]}{m[4]} / {m[1]}{m[3]}{m[4]}"
    m = re.match(r"^(\S{1,2})\s*/\s*(\S{1,2})([〜～].+)$", pattern)
    if m:
        pattern = f"{m[1]}{m[3]} / {m[2]}{m[3]}"
    return pattern
