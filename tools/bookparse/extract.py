"""PDF -> per-page text with furigana (ruby) removed and underlined spans marked 【】.

The book itself never leaves the user's machine; only this code is public.
"""
import json
import sys

import pdfplumber

RUBY_MAX_SIZE = 6.5  # furigana is ~5pt in these books, body text 8-18pt


def mark_underlines(page, chars):
    """Wrap chars sitting on a thin horizontal line (JLPT 'underlined word') in 【】."""
    for ln in page.lines:
        if abs(ln["top"] - ln["bottom"]) > 1 or ln["x1"] - ln["x0"] > 300:
            continue
        hit = [c for c in chars
               if ln["x0"] - 1 <= (c["x0"] + c["x1"]) / 2 <= ln["x1"] + 1
               and (c["top"] + c["bottom"]) / 2 < ln["top"] <= c["bottom"] + 6]
        if hit:
            hit.sort(key=lambda c: c["x0"])
            hit[0]["text"] = "【" + hit[0]["text"]
            hit[-1]["text"] = hit[-1]["text"] + "】"


def inline_blank_numbers(chars):
    """Cloze blanks: a small number printed inside a gap of a text line -> '［16］' placed in that line."""
    small = sorted((c for c in chars if 7 <= c["size"] < 9.5 and c["text"].isdigit()), key=lambda c: (c["top"], c["x0"]))
    body = [c for c in chars if c["size"] >= 9.5]
    runs = []
    for c in small:
        if runs and abs(runs[-1][-1]["top"] - c["top"]) < 1 and c["x0"] - runs[-1][-1]["x1"] < 2:
            runs[-1].append(c)
        else:
            runs.append([c])
    for run in runs:
        cy = (run[0]["top"] + run[0]["bottom"]) / 2
        x0, x1 = run[0]["x0"], run[-1]["x1"]
        line = [c for c in body if c["top"] - 2 <= cy <= c["bottom"] + 2]
        gap = sorted((c for c in line if c["text"].isspace() and c["x0"] < x1 + 10 and c["x1"] > x0 - 10),
                     key=lambda c: c["x0"])
        if not gap:  # the blank is printed as full-width spaces; anything else is not a cloze blank
            continue
        gap[0]["text"] = "［" + "".join(c["text"] for c in run) + "］"
        for c in gap[1:] + run:
            c["text"] = ""


def is_kanji(ch):
    return "\u4e00" <= ch <= "\u9fff" or ch in "々〆ヶ"


def attach_ruby(body, ruby):
    """Rewrite kanji runs as {漢字|かな} using the furigana printed above them."""
    rows = {}
    for c in body:
        rows.setdefault(round(c["top"]), []).append(c)
    for row in rows.values():
        row.sort(key=lambda c: c["x0"])
        runs, run = [], []
        for c in row:
            if is_kanji(c["text"]) and (not run or c["x0"] - run[-1]["x1"] < 2):
                run.append(c)
            else:
                if run:
                    runs.append(run)
                run = [c] if is_kanji(c["text"]) else []
        if run:
            runs.append(run)
        for run in runs:
            x0, x1, top = run[0]["x0"], run[-1]["x1"], run[0]["top"]
            rb = sorted((r for r in ruby
                         if x0 - 3 <= (r["x0"] + r["x1"]) / 2 <= x1 + 3 and top - 9 <= r["bottom"] <= top + 2),
                        key=lambda r: r["x0"])
            if rb:
                run[0]["text"] = "{" + run[0]["text"]
                run[-1]["text"] += "|" + "".join(r["text"] for r in rb) + "}"


def page_text(page, ruby=False, ruby_max=RUBY_MAX_SIZE):
    """ruby=False drops furigana; ruby=True keeps it as {漢字|かな}."""
    small = [c for c in page.chars if c["size"] <= ruby_max]
    edge = page.bbox[2] - 22  # mock-exam side tabs ('1 回') live in the outer margin
    page = page.filter(lambda o: o.get("object_type") != "char" or (o["size"] > ruby_max and o["x0"] < edge))
    if ruby:
        attach_ruby(page.chars, small)
    else:
        mark_underlines(page, page.chars)
        inline_blank_numbers(page.chars)
    return page.extract_text() or ""


def extract(pdf_path, ruby=False):
    with pdfplumber.open(pdf_path) as pdf:
        return [page_text(p, ruby) for p in pdf.pages]


def extract_columns(pdf_path, page_numbers):
    """Two-column pages (mock-exam listening scripts): left column text, then right column text."""
    out = {}
    with pdfplumber.open(pdf_path) as pdf:
        for n in page_numbers:
            p = pdf.pages[n - 1]
            body = [c for c in p.chars if c["size"] > RUBY_MAX_SIZE]
            # gutter = the x near the middle crossed by the fewest characters
            mid = min(range(int(p.width * 0.4), int(p.width * 0.6)),
                      key=lambda x: (sum(c["x0"] < x < c["x1"] for c in body), abs(x - p.width / 2)))
            out[n] = page_text(p.crop((0, 0, mid, p.height))) + "\n" + page_text(p.crop((mid, 0, p.width, p.height)))
    return out


if __name__ == "__main__":
    ruby = "--ruby" in sys.argv
    src, dst = [a for a in sys.argv[1:] if a != "--ruby"]
    json.dump(extract(src, ruby), open(dst, "w", encoding="utf-8"), ensure_ascii=False)
