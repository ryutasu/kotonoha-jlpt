"""Fetch pinned sources and build the public pack, its manifest, licence list and sampled QA report."""
import dataclasses
import hashlib
import io
import json
import random
import re
import sqlite3
import tarfile
import time
import tomllib
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter
from pathlib import Path

from . import eggrolls, fixes, kanjidic2, kanjivg, markup, openjlpt, pack

PACK_FILE = "kotonoha-public.kpack"
SOURCES_TOML = Path(__file__).parent.parent / "sources.toml"


@dataclasses.dataclass
class Inputs:
    notes: Path
    notes_version: str
    kanjidic2: Path
    kanjivg_dir: Path
    kanjivg_version: str
    zh_fixes: Path = fixes.FIXES_DIR / "zh_tw.tsv"
    grammar: list[Path] = dataclasses.field(default_factory=list)  # OpenJLPT data/json/grammar/n5..n1.json
    grammar_version: str = ""
    grammar_zh: Path = openjlpt.TRANSLATIONS
    kanji_zh: Path | None = None  # fetch() uses the repo table; tests pass their own


def configured_version() -> str:
    return tomllib.loads(SOURCES_TOML.read_text(encoding="utf-8"))["pack"]["version"]


def _download(url: str, dest: Path) -> Path:
    if not dest.exists():
        dest.parent.mkdir(parents=True, exist_ok=True)
        for attempt in range(4):  # EDRDG times out now and then; one slow response must not fail the build
            try:
                req = urllib.request.Request(url, headers={"User-Agent": "kotonoha-pipeline"})
                with urllib.request.urlopen(req, timeout=120) as r:
                    data = r.read()
                break
            except (urllib.error.URLError, TimeoutError):
                if attempt == 3:
                    raise
                time.sleep(15 * (attempt + 1))
        tmp = dest.with_suffix(dest.suffix + ".part")
        tmp.write_bytes(data)
        tmp.replace(dest)  # an interrupted download must not leave a truncated file in the cache
    return dest


def fetch(cache: Path, kanjidic2_path: Path | None = None) -> Inputs:
    """Download pinned inputs into cache (re-used when present). kanjidic2_path overrides the EDRDG download."""
    cfg = tomllib.loads(SOURCES_TOML.read_text(encoding="utf-8"))
    e, v, k, o = cfg["eggrolls"], cfg["kanjivg"], cfg["kanjidic2"], cfg["openjlpt"]
    grammar = [_download(f"https://raw.githubusercontent.com/{o['repo']}/{o['commit']}/data/json/grammar/n{lv}.json",
                         cache / f"openjlpt-{o['commit'][:12]}-n{lv}.json") for lv in range(5, 0, -1)]
    notes = _download(f"https://raw.githubusercontent.com/{e['repo']}/{e['commit']}/{e['notes']}",
                      cache / f"notes-{e['commit'][:12]}.csv")
    kanjivg_dir = cache / f"kanjivg-{v['tag']}"
    if not kanjivg_dir.exists():
        tgz = _download(f"https://codeload.github.com/{v['repo']}/tar.gz/refs/tags/{v['tag']}",
                        cache / f"kanjivg-{v['tag']}.tar.gz")
        with tarfile.open(tgz) as t:
            members = [m for m in t.getmembers() if re.fullmatch(r"[^/]+/kanji/[0-9a-f]+(-\w+)?\.svg", m.name)]
            for m in members:
                m.name = Path(m.name).name
            t.extractall(kanjivg_dir, members=members, filter="data")
    kd = kanjidic2_path
    if kd is None:
        tag = k["mirror_tag"]
        try:
            kd = _download(f"https://github.com/{k['mirror_repo']}/releases/download/"
                           f"{urllib.parse.quote(tag)}/kanjidic2-all-{urllib.parse.quote(tag)}.json.zip",
                           cache / f"kanjidic2-all-{tag}.json.zip")
        except urllib.error.URLError as err:
            print(f"KANJIDIC2 mirror failed ({err}); falling back to EDRDG")
            kd = _download(k["url"], cache / "kanjidic2.xml.gz")
    return Inputs(notes, f"{e['commit']}", Path(kd), kanjivg_dir, v["tag"], grammar=grammar, grammar_version=o["commit"],
                  kanji_zh=kanjidic2.TRANSLATIONS)


def build(inputs: Inputs, out: Path, pack_version: str, build_id: str | None = None) -> dict:
    out.mkdir(parents=True, exist_ok=True)
    vocab, examples = eggrolls.parse(inputs.notes)
    fixed = fixes.apply(vocab, examples, inputs.zh_fixes)
    hits = fixes.term_hits(vocab, examples)
    kanji, kd_version = kanjidic2.parse(inputs.kanjidic2)
    if inputs.kanji_zh:
        kanjidic2.apply_zh(kanji, inputs.kanji_zh)
    kanji_zh = sum(1 for k in kanji if k.get("meanings_zh"))
    strokes = kanjivg.parse(inputs.kanjivg_dir)
    grammar, grammar_examples = openjlpt.parse(inputs.grammar, inputs.grammar_zh) if inputs.grammar else ([], [])
    sources = [dict(eggrolls.SOURCE, version=inputs.notes_version),
               dict(kanjidic2.SOURCE, version=kd_version, attribution=kanjidic2.SOURCE["attribution"] + (
                   "資料檔取自 jmdict-simplified 的 JSON 轉換版（https://github.com/scriptin/jmdict-simplified）。"
                   if str(inputs.kanjidic2).endswith(".json.zip") else "") + (kanjidic2.ZH_CREDIT if kanji_zh else "")),
               dict(kanjivg.SOURCE, version=inputs.kanjivg_version)]
    if grammar:
        sources.append(dict(openjlpt.SOURCE, version=inputs.grammar_version))

    path = out / PACK_FILE
    with pack.create(path, pack_id="kotonoha-public", pack_version=pack_version, kind="public",
                     title="言の葉 公開內容包", sources=sources, build=build_id) as db:
        pack.insert(db, "vocab", vocab)
        pack.insert(db, "vocab_example", examples)
        pack.insert(db, "kanji", kanji)
        pack.insert(db, "kanji_strokes", strokes)
        pack.insert(db, "grammar", grammar)
        pack.insert(db, "grammar_example", grammar_examples)

    errors = pack.validate(path)
    manifest = dict(
        format="kotonoha-pack", schema_version=pack.SCHEMA_VERSION, schema_minor=pack.SCHEMA_MINOR,
        pack_id="kotonoha-public", pack_version=pack_version, build=build_id, file=PACK_FILE,
        size=path.stat().st_size, sha256=hashlib.sha256(path.read_bytes()).hexdigest(),
        counts={"vocab": len(vocab), "vocab_example": len(examples), "kanji": len(kanji), "kanji_strokes": len(strokes)}
        | ({"kanji_zh": kanji_zh} if kanji_zh else {})
        | ({"grammar": len(grammar), "grammar_example": len(grammar_examples)} if grammar else {}),
        sources=[{k: s[k] for k in ("source_id", "license", "version")} for s in sources],
    )
    (out / "pack-manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (out / "LICENSES.md").write_text(_licenses(sources), encoding="utf-8")
    (out / "report.md").write_text(_report(path, manifest, errors, fixed, hits), encoding="utf-8")
    if errors:
        raise SystemExit("內容包驗證失敗：\n" + "\n".join(errors))
    return manifest


def release_notes(manifest: dict, changelog: str) -> str:
    """User-facing release notes: this version's CHANGELOG section, contents, how to get and use it, licences."""
    version = manifest["pack_version"]
    section = re.search(rf"^## {re.escape(version)}\n(.*?)(?=^## |\Z)", changelog, re.S | re.M)
    if not section:
        raise SystemExit(f"CHANGELOG.md 缺少「## {version}」一節")
    c = manifest["counts"]
    return f"""## 這一版的變更
{section[1].strip()}

## 內容
- 單字 {c['vocab']:,} 筆（N5–N1，繁體中文釋義）
- 例句、關聯詞與反義詞 {c['vocab_example']:,} 筆
- 漢字 {c['kanji']:,} 字，其中 {c['kanji_strokes']:,} 字附筆順{f"、{c['kanji_zh']:,} 字附繁體中文字義" if 'kanji_zh' in c else ''}
{f"- 文法 {c['grammar']:,} 條（N5–N1，附接續、解說與例句 {c['grammar_example']:,} 句）" + chr(10) if 'grammar' in c else ''}
## 下載與使用
- 在言の葉 APP 中選擇「下載公開內容包」，會自動取得最新版。
- 手動下載：下方附件 `{manifest['file']}`（{manifest['size'] / 1e6:.1f} MB），在 APP 中選擇「匯入內容包」。
- 永遠指向最新版的網址：https://github.com/ryutasu/kotonoha-jlpt/releases/download/pack-latest/{manifest['file']}
- 檔案完整性 SHA-256：`{manifest['sha256']}`

## 授權
內容包由多個來源彙編而成，各依原授權：單字與例句 CC BY-NC 4.0（egg rolls），漢字 CC BY-SA 4.0（KANJIDIC2{"，繁中字義由言の葉撰寫" if "kanji_zh" in c else ""}），筆順 CC BY-SA 3.0（KanjiVG）{"，文法 CC BY-SA 4.0（OpenJLPT，繁中由言の葉翻譯）" if 'grammar' in c else ''}。完整署名見附件 `LICENSES.md`，品質檢查結果見附件 `report.md`。
"""


def _licenses(sources: list[dict]) -> str:
    lines = ["# 言の葉 公開內容包：資料來源與授權\n",
             "本內容包是下列來源的彙編，各來源分表保存、互不混合。使用時請遵守各自授權。\n"]
    for s in sources:
        lines += [f"## {s['title']}\n", f"- 來源 ID：`{s['source_id']}`", f"- 作者：{s['author']}",
                  f"- 網址：{s['url']}", f"- 版本：{s['version']}",
                  f"- 授權：{s['license']}（{s['license_url']}）", f"- 署名：{s['attribution']}\n"]
    lines.append("未收錄：Anki 牌組的單字音檔（NHK）、例句音檔（VOICEPEAK）與簡體中文欄位。\n")
    return "\n".join(lines)


def _report(path: Path, manifest: dict, errors: list[str], fixed: int = 0, hits: dict | None = None) -> str:
    db = sqlite3.connect(path)
    q = lambda sql, *args: db.execute(sql, args).fetchall()  # noqa: E731
    rnd = random.Random(manifest["pack_version"])  # same version -> same sample
    lines = [f"# 公開內容包抽樣驗證報告 {manifest['pack_version']}\n",
             f"- 檔案：`{manifest['file']}`，{manifest['size'] / 1e6:.1f} MB，sha256 `{manifest['sha256']}`",
             f"- 驗證：{'通過' if not errors else '失敗'}"]
    lines += [f"  - {e}" for e in errors]
    lines += ["\n## 筆數\n", "| 表 | 筆數 |", "|---|---|"] + [f"| {k} | {v:,} |" for k, v in manifest["counts"].items()]

    lines += ["\n## 單字分級\n", "| 級 | 總數 | 高頻 | 中頻 | 低頻 |", "|---|---|---|---|---|"]
    for level, total, hi, mid, lo in q("SELECT level, COUNT(*), SUM(freq_band='high'), SUM(freq_band='mid'), "
                                       "SUM(freq_band='low') FROM vocab GROUP BY level ORDER BY level DESC"):
        lines.append(f"| N{level} | {total:,} | {hi or '-'} | {mid or '-'} | {lo or '-'} |")

    kinds = dict(q("SELECT kind, COUNT(*) FROM vocab_example GROUP BY kind"))
    no_example = q("SELECT COUNT(*) FROM vocab WHERE vocab_key NOT IN "
                   "(SELECT vocab_key FROM vocab_example WHERE kind='example')")[0][0]
    dup = q("SELECT COUNT(*) FROM (SELECT merge_key FROM vocab GROUP BY merge_key HAVING COUNT(*) > 1)")[0][0]
    vocab_kanji = Counter(c for (h,) in q("SELECT headword FROM vocab") for c in h if "一" <= c <= "鿿")
    in_kd = {r[0] for r in q("SELECT literal FROM kanji")}
    in_vg = {r[0] for r in q("SELECT literal FROM kanji_strokes")}
    marked_head = q("SELECT COUNT(*) FROM vocab WHERE headword GLOB '*[[<{|]*'")[0][0]
    odd_reading = sum(1 for (r,) in q("SELECT reading FROM vocab") if re.search(r"[^ぁ-ゖァ-ヺー〜・]", r))
    loanwords = q("SELECT COUNT(*) FROM vocab WHERE origin IS NOT NULL")[0][0]
    pct = lambda n, d: f"{n:,}/{d:,}（{100 * n / d:.1f}%）" if d else "0/0"  # noqa: E731
    lines += ["\n## 自動檢查\n",
              f"- 例句種類：{kinds}",
              f"- 沒有任何「例句」（只有關聯詞／反義詞）的單字：{no_example:,}",
              f"- 共用 merge_key 的詞形組數（同表記同讀音不同義，見規格 §4.3.1）：{dup}",
              f"- 表記含標記或括號：{marked_head}",
              f"- 讀音含假名以外字元：{odd_reading}（外來語語源已移至 origin：{loanwords:,}）",
              f"- 台灣用語修正表套用：{fixed} 處（fixes/zh_tw.tsv）",
              f"- 大陸用語檢查清單命中（人工確認後列入修正表或保留）：{hits or '無'}",
              f"- 釋義為空：{q('SELECT COUNT(*) FROM vocab WHERE meaning_zh = \"\"')[0][0]}",
              f"- 單字表出現的漢字 {len(vocab_kanji):,} 個，KANJIDIC2 收錄 {pct(len(set(vocab_kanji) & in_kd), len(vocab_kanji))}，"
              f"KanjiVG 有筆順 {pct(len(set(vocab_kanji) & in_vg), len(vocab_kanji))}",
              f"- 單字表漢字缺筆順者：{''.join(sorted(set(vocab_kanji) - in_vg)) or '無'}",
              f"- KANJIDIC2 常用漢字（grade≤8）有筆順：{pct(*q('SELECT SUM(literal IN (SELECT literal FROM kanji_strokes)), COUNT(*) FROM kanji WHERE grade <= 8')[0])}"]
    zh = {r[0] for r in q("SELECT literal FROM kanji WHERE meanings_zh IS NOT NULL")}
    joyo = {r[0] for r in q("SELECT literal FROM kanji WHERE grade <= 8")}
    lines.append(f"- 繁中字義：{len(zh):,} 字（常用漢字 {pct(len(zh & joyo), len(joyo))}，"
                 f"單字表漢字 {pct(len(zh & set(vocab_kanji)), len(vocab_kanji))}；translations/kanji_zh.tsv）")

    lines += ["\n## 單字抽樣（30 筆，依版本號固定亂數）\n", "請人工核對：讀音、釋義、例句翻譯、振假名位置。\n",
              "| 級 | 表記 | 讀音 | 音調 | 詞性 | 釋義 | 第一個例句（振假名） | 翻譯 |", "|---|---|---|---|---|---|---|---|"]
    keys = [r[0] for r in q("SELECT vocab_key FROM vocab ORDER BY vocab_key")]
    for key in sorted(rnd.sample(keys, min(30, len(keys)))):
        level, head, reading, pitch, pos, meaning = q(
            "SELECT level, headword, reading, pitch, pos, meaning_zh FROM vocab WHERE vocab_key=?", key)[0]
        ex = q("SELECT ruby, zh FROM vocab_example WHERE vocab_key=? ORDER BY ord LIMIT 1", key) or [("", "")]
        cell = lambda s: (s or "").replace("|", "｜")  # noqa: E731
        lines.append(f"| N{level} | {head} | {reading} | {pitch or ''} | {pos or ''} | {cell(meaning)} | "
                     f"{cell(ex[0][0]).replace('<b>', '**').replace('</b>', '**')} | {cell(ex[0][1])} |")

    lines += ["\n## 漢字抽樣（15 筆，單字表中出現者）\n", "| 漢字 | 學年 | 畫數 | 筆順筆畫數 | 音讀 | 訓讀 | 英文字義 | 繁中字義 |", "|---|---|---|---|---|---|---|---|"]
    for c in sorted(rnd.sample(sorted(set(vocab_kanji) & in_kd), min(15, len(set(vocab_kanji) & in_kd)))):
        grade, count, on, kun, meanings, zh_meanings = q(
            "SELECT grade, stroke_count, on_readings, kun_readings, meanings_en, meanings_zh FROM kanji WHERE literal=?", c)[0]
        s = q("SELECT strokes FROM kanji_strokes WHERE literal=?", c)
        n = len(json.loads(s[0][0])) if s else "-"
        flag = "" if n == count else " ⚠"
        lines.append(f"| {c} | {grade or '-'} | {count} | {n}{flag} | {'、'.join(json.loads(on))} | "
                     f"{'、'.join(json.loads(kun))} | {', '.join(json.loads(meanings)[:4])} | {'；'.join(json.loads(zh_meanings or '[]'))} |")
    mismatch = [lit for lit, cnt, st in q("SELECT k.literal, k.stroke_count, s.strokes FROM kanji k "
                                          "JOIN kanji_strokes s USING(literal)") if len(json.loads(st)) != cnt]
    lines.append(f"\n- KANJIDIC2 畫數與 KanjiVG 筆畫數不一致：{len(mismatch)} 字"
                 f"{'，例 ' + ''.join(mismatch[:30]) if mismatch else ''}")
    lines += _grammar_report(q, rnd)
    lines.append("\n## 已知限制\n\n- 繁中釋義來自原牌組（作者註明採台灣用語），另以 fixes/zh_tw.tsv 修正部分用語。"
                 "\n- KANJIDIC2 沒有中文字義，漢字表只有英文字義。"
                 "\n- KANJIDIC2 畫數與 KanjiVG 筆畫數不一致的字，多為字形差異（如辶的一點／兩點、飠），筆順以 KanjiVG 字形為準。"
                 "\n- 漢字新制 N 級不寫入內容包，由 APP 依單字表推算（規格 §7）。")
    db.close()
    return "\n".join(lines) + "\n"


def _grammar_report(q, rnd) -> list[str]:
    rows = q("SELECT grammar_key, level, pattern, meaning_zh, connection, explanation_zh FROM grammar ORDER BY level DESC, sort_key")
    if not rows:
        return []
    per_level = Counter(f"N{r[1]}" for r in rows)
    shared = q("SELECT merge_key, GROUP_CONCAT(pattern, '、') FROM grammar GROUP BY merge_key HAVING COUNT(*) > 1")
    hits = fixes.term_hits([{"meaning_zh": r[3]} for r in rows], [{"zh": z} for (z,) in q("SELECT zh FROM grammar_example")])
    cell = lambda s: (s or "").replace("|", "｜")  # noqa: E731
    lines = ["\n## 文法\n", f"- 條數：{dict(per_level)}（分級依常見教材共識，非官方）",
             f"- 共用 merge_key 的句型組（同來源的同形句型已加義項後綴，跨來源才會共用）：{len(shared)}"
             + (f"，{'；'.join(f'{k}＝{v}' for k, v in shared)}" if shared else ""),
             f"- 大陸用語檢查清單命中：{hits or '無'}",
             "\n### 文法抽樣（20 條）\n", "| 級 | 句型 | 意思 | 接續 | 解說 | 例句 | 翻譯 |", "|---|---|---|---|---|---|---|"]
    for key, level, pattern, meaning, conn, expl in sorted(rnd.sample(rows, min(20, len(rows))), key=lambda r: (-r[1], r[0])):
        ruby, zh = q("SELECT ruby, zh FROM grammar_example WHERE grammar_key=? ORDER BY ord LIMIT 1", key)[0]
        lines.append(f"| N{level} | {cell(pattern)} | {cell(meaning)} | {cell(conn)} | {cell(expl)} | {cell(ruby)} | {cell(zh)} |")
    return lines
