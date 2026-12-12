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
    page = page.filter(lambda o: o.get("object_type") != "char" or o["size"] > ruby_max)
    if ruby:
        attach_ruby(page.chars, small)
    else:
        mark_underlines(page, page.chars)
    return page.extract_text() or ""


def extract(pdf_path, ruby=False):
    with pdfplumber.open(pdf_path) as pdf:
        return [page_text(p, ruby) for p in pdf.pages]


if __name__ == "__main__":
    ruby = "--ruby" in sys.argv
    src, dst = [a for a in sys.argv[1:] if a != "--ruby"]
    json.dump(extract(src, ruby), open(dst, "w", encoding="utf-8"), ensure_ascii=False)
