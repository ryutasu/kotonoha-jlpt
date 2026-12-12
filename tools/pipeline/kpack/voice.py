"""Text helpers for VOICEVOX synthesis: deck pitch -> VOICEVOX accent, readings from ruby (no engine needed)."""
import re

from . import markup

_SMALL = set("ゃゅょぁぃぅぇぉゎャュョァィゥェォヮ")
_E_ROW = set("えけげせぜてでねへべぺめれエケゲセゼテデネヘベペメレ")
_O_ROW = set("おこごそぞとどのほぼぽもよろょオコゴソゾトドノホボポモヨロョ")
_U_ROW = set("うくぐすずつづぬふぶぷむゆるゅウクグスズツヅヌフブプムユルュ")


def hira(s: str) -> str:
    return "".join(chr(ord(c) - 0x60) if "ァ" <= c <= "ヶ" else c for c in s)


def kata(s: str) -> str:
    return "".join(chr(ord(c) + 0x60) if "ぁ" <= c <= "ゖ" else c for c in s)


def _norm(s: str) -> str:
    """Spelling-insensitive reading: drop ー and the う/い that only lengthen the previous vowel."""
    out = []
    for c in hira(s).replace("〜", ""):
        prev = out[-1] if out else ""
        if c == "ー" or (c == "う" and prev in _O_ROW | _U_ROW) or (c == "い" and prev in _E_ROW):
            continue
        out.append(c)
    return "".join(out)


def same_reading(engine_kana: str, deck_reading: str) -> bool:
    return _norm(engine_kana) == _norm(deck_reading)


def mora_count(reading: str) -> int:
    return sum(1 for c in reading if c not in _SMALL)


def accent(pitch: str | None, morae: int) -> int | None:
    """Deck pitch ("0", "2,0") -> VOICEVOX accent (1..morae; heiban = morae). None = let the engine decide."""
    if not pitch:
        return None
    first = int(pitch.split(",")[0])
    if first == 0:
        return morae
    return first if first <= morae else None


def kana(reading: str, acc: int) -> str:
    """AquesTalk-style kana for create_accent_phrases_from_kana: ' after the accent nucleus mora."""
    out, n = [], 0
    k = kata(reading)
    for i, c in enumerate(k):
        out.append(c)
        if c not in _SMALL:
            n += 1
        nxt = k[i + 1] if i + 1 < len(k) else ""
        if n == acc and nxt not in _SMALL:
            out.append("'")
    return "".join(out)


def ruby_reading(ruby: str) -> str:
    """{漢字|かな} -> かな, markup removed: the whole sentence as the reading our data gives."""
    return markup.plain(re.sub(r"\{[^{}|]+\|([^{}|]+)\}", r"\1", ruby))
