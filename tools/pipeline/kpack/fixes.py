"""Reviewed wording fixes (fixes/zh_tw.tsv) and the mainland-term checklist (fixes/mainland_terms.txt)."""
from collections import Counter
from pathlib import Path

FIXES_DIR = Path(__file__).parent.parent / "fixes"


def _lines(path: Path):
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        if line.strip() and not line.startswith("#"):
            yield line.split("\t")


def apply(vocab: list[dict], examples: list[dict], path: Path = FIXES_DIR / "zh_tw.tsv") -> int:
    rows = {("vocab", v["vocab_key"], ""): v for v in vocab}
    rows |= {("vocab_example", e["vocab_key"], str(e["ord"])): e for e in examples}
    count = 0
    for table, key, ord_, field, find, replace in _lines(path):
        row = rows.get((table, key, ord_))
        if row is None or find not in (row.get(field) or ""):
            raise ValueError(f"{path}: 修正對不上來源資料，請重新檢查：{table} {key} {ord_} {field} 「{find}」")
        row[field] = row[field].replace(find, replace)
        count += 1
    return count


def term_hits(vocab: list[dict], examples: list[dict], path: Path = FIXES_DIR / "mainland_terms.txt") -> dict:
    texts = [v["meaning_zh"] for v in vocab] + [e["zh"] for e in examples if e["zh"]]
    terms = [t[0] for t in _lines(path)]
    return dict(Counter(t for s in texts for t in terms if t in s))
