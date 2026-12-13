"""Text markup of docs/content-pack.md §3: {base|reading} ruby and <b> highlight only."""
import html
import re
import unicodedata

# Anki furigana: an optional space, then the base (no space or '>'), then [reading].
_ANKI_RUBY = re.compile(r" ?([^ >\[\]]+?)\[([^\]]+)\]")
_TAG = re.compile(r"<(/?)([a-zA-Z]+)[^>]*>")
_RUBY = re.compile(r"\{([^{}|]+)\|([^{}|]+)\}")


def clean(text: str) -> str:
    """Drop every HTML tag except <b>/</b>, decode entities, trim."""
    text = _TAG.sub(lambda m: f"<{m[1]}b>" if m[2].lower() == "b" else "", text)
    return html.unescape(text).replace("\xa0", " ").strip()


def anki_to_ruby(text: str) -> str:
    text = clean(text)
    # Anki puts the separating space inside <b> (" <b>間[かん]</b>" or "<b> 高校[こうこう]</b>").
    text = text.replace("<b> ", " <b>")
    return _ANKI_RUBY.sub(r"{\1|\2}", text).replace(" <b>", "<b>")


def plain(text: str) -> str:
    return _RUBY.sub(r"\1", text).replace("<b>", "").replace("</b>", "")


def pitch(text: str) -> str | None:
    digits = [str(int(unicodedata.numeric(c))) for c in text if unicodedata.category(c) == "No"]
    return ",".join(digits) or None


def problems(text: str) -> list[str]:
    out = []
    rest = _RUBY.sub("", text)
    if re.search(r"[{}|\[\]]", rest):
        out.append("stray ruby bracket")
    tags = _TAG.findall(rest)
    if any(name.lower() != "b" for _, name in tags):
        out.append("tag other than <b>")
    depth = 0
    for close, _ in tags:
        depth += -1 if close else 1
        if depth not in (0, 1):
            break
    if depth != 0:
        out.append("unbalanced <b>")
    return out


def grammar_merge_key(pattern: str) -> tuple[str, list[str]]:
    """Grammar pattern -> (merge_key, other forms), docs/content-pack.md §4.8.1. Parsers expand alternatives first."""
    s = re.sub(r"\([^()]*\)", "", unicodedata.normalize("NFKC", pattern))  # NFKC turns （）／～ into ()/~
    forms = []
    for part in s.split("/"):
        part = re.sub(r"\s+", "", part).replace("~", "〜").strip("〜")
        if part and part not in forms:
            forms.append(part)
    return forms[0], forms[1:]
