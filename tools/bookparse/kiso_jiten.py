"""違いをあらわす「基礎日本語辞典」(azw3, no DRM) -> one synonym note per headword.

Needs `pip install mobi` to unpack the azw3 into its epub. Each entry starts with <p class="font-1em20">
(headword 〔kanji〕 + POS span); ［関連語］ paragraphs list the words it is contrasted with.
"""
import html
import re
import shutil
import zipfile

GAIJI = {"しかく１": "❶", "しかく２": "❷", "しかく３": "❸", "しかく４": "❹", "マイナス": "−", "": "〓"}
QUOTE_ONLY = re.compile(r"(?:「[^「」]*(?:「[^「」]*」[^「」]*)*」[\s　]*)+")
QUOTE = re.compile(r"「((?:[^「」]|「[^「」]*」)*)」")


def epub_pages(path):
    import mobi  # only this book needs it
    tmp, epub = mobi.extract(str(path))
    try:
        with zipfile.ZipFile(epub) as z:
            names = sorted(n for n in z.namelist() if re.search(r"Text/part\d+\.xhtml$", n))
            return [z.read(n).decode("utf-8") for n in names]
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def inline(h):
    """Book XHTML -> spec §3 text: ruby -> {base|kana}, sesame dots -> <b>, gaiji -> their alt text."""
    h = re.sub(r"<ruby>(.*?)<rt>(.*?)</rt></ruby>", lambda m: "{%s|%s}" % (strip(m[1]), strip(m[2])), h)
    h = re.sub(r'<img class="gaiji"[^>]*alt="([^"]*)"[^>]*>', lambda m: GAIJI.get(m[1], m[1]), h)
    h = re.sub(r'<span class="em-sesame">(.*?)</span>', "\x01\\1\x02", h)
    h = strip(h).replace("<", "＜").replace(">", "＞")
    return h.replace("\x01", "<b>").replace("\x02", "</b>").strip()


def strip(h):
    return html.unescape(re.sub(r"<[^>]+>", "", h))


def plain(s):
    return re.sub(r"\{([^{}|]+)\|[^{}|]+\}", r"\1", s).replace("<b>", "").replace("</b>", "")


def words(s):
    return [w for w in re.split(r"[\s　・／]+", s) if w]


def headword(h):
    """'いちじるしい　〔著しい〕<span>形容詞</span>' -> (kana, kanji or None, pos)."""
    head, _, pos = h.partition("<span")
    text = strip(head)
    m = re.match(r"\s*([^〔]+?)\s*(?:〔([^〕]*)〕)?\s*$", text)
    kanji = words(m[2])[0] if m[2] else None
    return m[1].replace("　", " ").split()[0], kanji, strip("<span" + pos).strip() if pos else ""


def parse_pages(pages):
    entries = []
    for page in (p for p in pages if 'class="font-1em20"' in p):  # skips preface and colophon files
        for cls, body in re.findall(r'<p(?: class="([^"]*)")?[^>]*>(.*?)</p>', page, re.S):
            if cls == "font-1em20":
                kana, kanji, pos = headword(body)
                entries.append(dict(kana=kana, kanji=kanji, pos=pos, related=[], paragraphs=[], examples=[]))
                continue
            if not entries:
                continue
            text = inline(body)
            if not text:
                continue
            e = entries[-1]
            if text.startswith("［関連語］"):
                e["related"] += words(plain(text[len("［関連語］"):]))
            e["paragraphs"].append(text)
            quotes = re.sub(r"^【[^】]*】[\s　]*", "", text)
            if QUOTE_ONLY.fullmatch(quotes):
                e["examples"] += [q for q in QUOTE.findall(quotes) if q.strip()]
    return entries


def parse(path):
    return parse_pages(epub_pages(path))
