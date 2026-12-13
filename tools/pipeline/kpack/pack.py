"""Create and validate .kpack files (docs/content-pack.md). Personal-pack scripts use this module too."""
import contextlib
import datetime
import json
import re
import sqlite3
from pathlib import Path

from . import markup

SCHEMA_VERSION = 1
SCHEMA_MINOR = 4
GENERATOR = "kotonoha-pipeline 1.0"
META_KEYS = ("format", "schema_version", "schema_minor", "pack_id", "pack_version", "kind", "title",
             "created_at", "generator")

JSON_COLUMNS = {"vocab": ["tags"], "kanji": ["on_readings", "kun_readings", "nanori", "meanings_en", "meanings_zh"],
                "kanji_strokes": ["strokes"], "question": ["choices"], "synonym_note": ["members"],
                "grammar": ["forms"],
                "kanji_mnemonic": ["components", "on_readings", "kun_readings", "glosses_ja"]}
MARKUP_COLUMNS = {"vocab_example": ["ruby"], "grammar_example": ["ruby"], "grammar": ["pattern"],
                  "passage": ["ruby"], "synonym_note": ["explanation_zh", "explanation_ja"], "question": ["stem"],
                  "kanji_example": ["ruby"]}
UNDERLINE_OK = ("question", "passage")  # §3: <u> marks the tested part in question stems and passages
RUBY_PAIRS = ("vocab_example", "grammar_example", "kanji_example")  # ruby without markup must equal ja
FOREIGN_KEYS = [("vocab_example", "vocab_key", "vocab", "vocab_key"),
                ("grammar_example", "grammar_key", "grammar", "grammar_key"),
                ("question", "passage_key", "passage", "passage_key")]
LEVEL_TABLES = ("vocab", "grammar", "passage", "question", "synonym_note", "kanji_mnemonic")


@contextlib.contextmanager
def create(path: Path, *, pack_id: str, pack_version: str, kind: str, title: str, sources: list[dict],
           build: str | None = None):
    """Yield a connection to a fresh pack; commit + VACUUM on success, delete the file on failure."""
    if kind not in ("public", "personal") or not re.fullmatch(r"[a-z0-9-]+", pack_id):
        raise ValueError("kind must be public|personal and pack_id [a-z0-9-]+")
    path = Path(path)
    path.unlink(missing_ok=True)
    db = sqlite3.connect(path)
    try:
        db.executescript((Path(__file__).parent / "schema.sql").read_text(encoding="utf-8"))
        db.execute(f"PRAGMA user_version = {SCHEMA_VERSION}")
        meta = dict(format="kotonoha-pack", schema_version=SCHEMA_VERSION, schema_minor=SCHEMA_MINOR,
                    pack_id=pack_id, pack_version=pack_version, kind=kind, title=title,
                    created_at=datetime.datetime.now(datetime.UTC).isoformat(timespec="seconds"),
                    generator=GENERATOR)
        if build:
            meta["build"] = build  # optional: date + git sha of the build, for tracing
        db.executemany("INSERT INTO pack_meta VALUES (?, ?)", [(k, str(v)) for k, v in meta.items()])
        insert(db, "source", sources)
        yield db
        db.commit()
        db.execute("VACUUM")
        db.close()
    except BaseException:
        db.close()
        path.unlink(missing_ok=True)
        raise


def insert(db: sqlite3.Connection, table: str, rows: list[dict]) -> None:
    if not rows:
        return
    cols = list(rows[0])
    db.executemany(f"INSERT INTO {table} ({','.join(cols)}) VALUES ({','.join('?' * len(cols))})",
                   [tuple(r[c] for c in cols) for r in rows])


def validate(path: Path, limit: int = 5) -> list[str]:
    """Return human-readable errors (empty list = valid). Checks docs/content-pack.md §5."""
    db = sqlite3.connect(f"file:{path}?mode=ro", uri=True)
    errors = []

    def bad(msg, items):
        items = list(items)
        if items:
            errors.append(f"{msg}: {len(items)} 筆，例 {items[:limit]}")

    tables = {r[0] for r in db.execute("SELECT name FROM sqlite_master WHERE type='table'")}
    meta = dict(db.execute("SELECT key, value FROM pack_meta")) if "pack_meta" in tables else {}
    bad("pack_meta 缺少 key", [k for k in META_KEYS if k not in meta])
    if meta.get("format") != "kotonoha-pack":
        errors.append("pack_meta.format 必須是 kotonoha-pack")
    if meta.get("schema_version") != str(db.execute("PRAGMA user_version").fetchone()[0]):
        errors.append("pack_meta.schema_version 與 PRAGMA user_version 不符")
    if not re.fullmatch(r"\d+\.\d+\.\d+", meta.get("pack_version", "")):
        errors.append("pack_version 必須是語意化版本號 MAJOR.MINOR.PATCH（例 1.0.0）")
    elif meta["pack_version"].split(".")[0] != meta.get("schema_version"):
        errors.append("pack_version 的 MAJOR 必須等於 schema_version")
    if meta.get("kind") not in ("public", "personal"):
        errors.append("pack_meta.kind 必須是 public 或 personal")

    sources = {r[0]: r[1] for r in db.execute("SELECT source_id, redistributable FROM source")}
    if meta.get("kind") == "public":
        bad("公開包含有 redistributable=0 的來源", [s for s, ok in sources.items() if ok != 1])

    for table in sorted(tables - {"pack_meta", "source"}):
        cols = [r[1] for r in db.execute(f"PRAGMA table_info({table})")]
        if "source_id" in cols:
            bad(f"{table}.source_id 不在 source 表",
                [r[0] for r in db.execute(f"SELECT DISTINCT source_id FROM {table}") if r[0] not in sources])

    columns = {t: {r[1] for r in db.execute(f"PRAGMA table_info({t})")} for t in tables}
    has = lambda t, c: c in columns.get(t, ())  # noqa: E731  older minors may lack newer tables/columns

    for table, cols in JSON_COLUMNS.items():
        for col in (c for c in cols if has(table, c)):
            bad(f"{table}.{col} 不是 JSON 陣列",
                [v for (v,) in db.execute(f"SELECT {col} FROM {table} WHERE {col} IS NOT NULL") if not _is_json_list(v)])

    for table, cols in MARKUP_COLUMNS.items():
        for col in (c for c in cols if has(table, c)):
            values = [v for (v,) in db.execute(f"SELECT {col} FROM {table} WHERE {col} IS NOT NULL")]
            if table in UNDERLINE_OK:
                values = [v.replace("<u>", "").replace("</u>", "") for v in values]
            bad(f"{table}.{col} 標記錯誤", [v for v in values if markup.problems(v)])

    for table in (t for t in RUBY_PAIRS if has(t, "ruby")):
        bad(f"{table}.ruby 去標記後不等於 ja",
            [(ja, ruby) for ja, ruby in db.execute(f"SELECT ja, ruby FROM {table}") if markup.plain(ruby) != ja])

    for table in (t for t in LEVEL_TABLES if has(t, "level")):
        bad(f"{table}.level 不在 1..5",
            [v for (v,) in db.execute(f"SELECT level FROM {table} WHERE level IS NOT NULL AND level NOT BETWEEN 1 AND 5")])

    if has("synonym_note", "explanation_ja"):
        bad("synonym_note 沒有任何解說", [k for (k,) in db.execute(
            "SELECT note_key FROM synonym_note WHERE explanation_zh IS NULL AND explanation_ja IS NULL")])

    bad("question.answer 不是 choices 的有效索引",
        [k for k, c, a in db.execute("SELECT question_key, choices, answer FROM question")
         if not _is_json_list(c) or not 0 <= a < len(json.loads(c))])

    if has("grammar", "merge_key") and int(meta.get("schema_minor") or 0) >= 3:  # §4.8.1 normalization
        bad("grammar.merge_key 未依規格 §4.8.1 正規化",
            [k for (k,) in db.execute("SELECT merge_key FROM grammar") if markup.grammar_merge_key(k)[0] != k])

    for child, col, parent, pcol in FOREIGN_KEYS:
        bad(f"{child}.{col} 指不到 {parent}",
            [v for (v,) in db.execute(f"SELECT DISTINCT {col} FROM {child} WHERE {col} IS NOT NULL "
                                      f"AND {col} NOT IN (SELECT {pcol} FROM {parent})")])
    for table in tables:
        if "audio_media_key" in [r[1] for r in db.execute(f"PRAGMA table_info({table})")]:
            bad(f"{table}.audio_media_key 指不到 media",
                [v for (v,) in db.execute(f"SELECT DISTINCT audio_media_key FROM {table} WHERE audio_media_key "
                                          "IS NOT NULL AND audio_media_key NOT IN (SELECT media_key FROM media)")])
    db.close()
    return errors


def _is_json_list(value) -> bool:
    try:
        return isinstance(json.loads(value), list)
    except (TypeError, ValueError):
        return False
