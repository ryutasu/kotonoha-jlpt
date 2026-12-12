"""Parser for 'おいしいかんじ N1' (kanji mnemonic book, InDesign layout: up to 4 kanji per page).

Works on the PDF directly because entries are laid out in boxes, not text flow.
"""
import re

import pdfplumber

from extract import attach_ruby

RUBY_MAX = 7.5      # furigana 7pt, body 10-14pt
HEAD_MIN = 60       # the entry kanji is printed at 72pt
GROUP_MIN = 25      # the shared component at the page top (~33pt)
KATA = re.compile(r"^[ァ-ヺー]+$")
HIRA = re.compile(r"^[ぁ-ゖー]+$")
RUBY = re.compile(r"\{([^|{}]+)\|([^|{}]+)\}")


def kana(s):
    return RUBY.sub(r"\2", s)


def plain(s):
    return RUBY.sub(r"\1", s)


SPLIT_X = 158      # left column (labels, readings) | right column (examples)
MNEMONIC_X = 290   # mnemonic text sits in the right third


def segments(chars, gap=6):
    """Rows of chars -> list of (top, x0, text) segments split at horizontal gaps."""
    rows = []
    for c in sorted(chars, key=lambda c: (c["top"], c["x0"])):
        if rows and abs(rows[-1][0]["top"] - c["top"]) <= 3:
            rows[-1].append(c)
        else:
            rows.append([c])
    out = []
    for row in rows:
        row.sort(key=lambda c: c["x0"])
        seg = [row[0]]
        for c in row[1:]:
            if c["x0"] - seg[-1]["x1"] > gap:
                out.append((seg[0]["top"], seg[0]["x0"], "".join(x["text"] for x in seg).strip()))
                seg = []
            seg.append(c)
        out.append((seg[0]["top"], seg[0]["x0"], "".join(x["text"] for x in seg).strip()))
    return [s for s in out if s[2]]


def parse_block(chars, head):
    body = [c for c in chars if c["size"] > RUBY_MAX and c is not head and "(cid:" not in c["text"]]
    ruby = [c for c in chars if c["size"] <= RUBY_MAX]
    for c in body:
        c["text"] = c["text"].replace(" ", "").replace("\u3000", "")
    attach_ruby(body, ruby)
    e = {"kanji": head["text"], "components": [], "mnemonic": "", "kun": [], "on": [], "glosses": [], "examples": []}
    labels = [c for c in body if c["text"] in ("訓", "音") and c["x0"] < SPLIT_X]
    y_read = min([c["top"] for c in labels] + [c["top"] for c in body if c["text"] in "（(" and c["x0"] < SPLIT_X] or [1e9])
    # components: the 14pt glyphs in the middle column above the reading rows ('⺘ + 易', possibly stacked)
    comp = [c for c in body if 13.5 <= c["size"] < 20 and SPLIT_X - 20 <= c["x0"] < MNEMONIC_X - 10
            and c["top"] < y_read - 6 and c["text"] != "+"]
    e["components"] = [s[2] for s in segments(comp, gap=3)]
    mn = [c for c in body if c["x0"] >= MNEMONIC_X - 10 and c["top"] < y_read - 6 and c["size"] < 13 and c["text"] not in "覚え方"]
    # segments can cut a {漢字|かな} run in half, so drop furigana with a tolerant pattern
    e["mnemonic"] = re.sub(r"\{?([^{}|]*)\|[^{}|]*\}", r"\1", "".join(s[2] for s in segments(mn, gap=40))).replace("{", "")
    left = [c for c in body if c["x0"] < SPLIT_X and c["top"] >= y_read - 6]
    right = [c for c in body if c["x0"] >= SPLIT_X and c["top"] >= y_read - 8 and 12 <= c["size"] < 13.5]
    mode = None
    for _, _, seg in segments(left):
        for tok in seg.replace("訓", " 訓 ").replace("音", " 音 ").split():
            if tok in ("訓", "音"):
                mode = tok
            elif tok.startswith(("（", "(")):
                e["glosses"].append(plain(tok.strip("（）()")))
            elif KATA.match(tok.replace("・", "")):
                e["on"].extend(tok.split("・"))
            elif HIRA.match(tok) and mode != "音":
                e["kun"].append(tok.replace("ー", ".", 1))
    for _, _, seg in segments(right, gap=8):
        if seg in ("×",):
            continue
        if KATA.match(seg):
            e["on"].append(seg)
        elif seg.startswith(("（", "(")):
            e["glosses"].append(plain(seg.strip("（）()")))
        elif HIRA.match(seg) and "ー" in seg:
            e["kun"].append(seg.replace("ー", ".", 1))
        else:
            seg = re.sub(r"\|([^{}|]*)\}\{\|([^{}|]*)\}", r"|\1\2}", seg)  # furigana split over a kanji run
            seg = re.sub(r"\{\|([^{}|]*)\}", "", seg)
            e["examples"].append({"text": plain(seg), "ruby": seg, "reading": kana(seg)})
    if not e["on"] and not e["kun"]:
        e["warning"] = "no readings found"
    return e


def parse(pdf_path):
    entries, chapter = [], None
    with pdfplumber.open(pdf_path) as pdf:
        for pno, page in enumerate(pdf.pages, 1):
            heads = sorted((c for c in page.chars if c["size"] > HEAD_MIN), key=lambda c: c["top"])
            if not heads:
                m = re.search(r"(\d+)章", page.extract_text() or "")
                chapter = int(m.group(1)) if m else chapter
                continue
            group = "".join(c["text"] for c in page.chars if GROUP_MIN < c["size"] < HEAD_MIN)
            for i, h in enumerate(heads):
                # each box starts with its cue row ~30pt above the big kanji; readings run until the next box
                top = h["top"] - 42
                bottom = page.height - 25 if i == len(heads) - 1 else heads[i + 1]["top"] - 42
                chars = [dict(c) for c in page.chars if top <= c["top"] < bottom and c["size"] <= HEAD_MIN]
                e = parse_block(chars, h)
                e.update(group=group or None, chapter=chapter, page=pno)
                entries.append(e)
    return entries
