"""Scanned vocab books: page JSON written by Claude reading the page images (ocr/<source_id>/pNNN.json).

Each page: {"pdf_page", "printed_page", "entries": [...], "extras": [...]}; an entry has id, word, reading,
alt_words, alt_readings, meaning_zh, pos, pitch, example_ruby, example_zh, forms, related, note, uncertain.
"""
import json
from pathlib import Path


def load(folder):
    """All entries of a book in page order; extras (擬聲擬態語 boxes …) become entries tagged with their type."""
    entries = []
    for f in sorted(Path(folder).glob("p[0-9][0-9][0-9].json")):
        page = json.loads(f.read_text(encoding="utf-8"))
        for e in page.get("entries", []):
            entries.append(dict(e, page=page["pdf_page"], tag=None))
        for x in page.get("extras", []):
            entries.append(dict(x, page=page["pdf_page"], tag=x.get("type")))
    return entries


def forms_text(forms):
    return "・".join(f"{k} {v}" for k, v in (forms or {}).items())
