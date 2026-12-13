"""VOICEVOX synthesis of vocab words and example sentences (needs voicevox_core + ffmpeg; CI only)."""
import dataclasses
import hashlib
import json
import random
import re
import sqlite3
import subprocess
import time
from pathlib import Path

from . import build, pack, voice

VOICE_NAME, STYLE_NAME = "四国めたん", "ノーマル"
SOURCE = dict(
    source_id="voicevox-shikoku-metan",
    title="VOICEVOX:四国めたん（語音合成）",
    author="VOICEVOX（Hiroshiba Kazuyuki）；四国めたん（東北ずん子・ずんだもんプロジェクト）",
    url="https://voicevox.hiroshiba.jp/product/shikoku_metan/",
    version=None,
    license="LicenseRef-VOICEVOX-Shikoku-Metan",  # SPDX LicenseRef allows ASCII only
    license_url="https://zunko.jp/con_ongen_kiyaku.html",
    attribution=("VOICEVOX:四国めたん。音檔以 VOICEVOX（https://voicevox.hiroshiba.jp/）的「四国めたん」合成，"
                 "依 VOICEVOX 與四国めたん音源利用規約使用：https://zunko.jp/con_ongen_kiyaku.html 。"
                 "朗讀的單字與例句文字來自言の葉公開內容包，授權見同表的文字來源。"),
    redistributable=1,
)
PITCH_OVERRIDE_DEMO = ["せっかく", "大体", "繰り返し", "あまり", "たった"]


@dataclasses.dataclass
class Clip:
    key: str
    kind: str  # word | sentence
    text: str
    reading: str  # reading our data gives
    engine_reading: str  # what OpenJTalk read
    reading_source: str  # engine | data (we fell back to our reading) | engine-fallback (our reading failed to parse)
    deck_accent: int | None  # words: accent from the deck pitch
    engine_accent: int | None  # words: what OpenJTalk would have used (single phrase only)
    final_accents: list[int]
    seconds: float = 0.0


class Voicevox:
    def __init__(self, root: Path):
        from voicevox_core.blocking import Onnxruntime, OpenJtalk, Synthesizer, VoiceModelFile
        ort = Onnxruntime.load_once(filename=str(next(root.glob("onnxruntime/lib/libvoicevox_onnxruntime.so*"))))
        self.synth = Synthesizer(ort, OpenJtalk(str(next(root.glob("dict/open_jtalk_dic_utf_8-*")))))
        with VoiceModelFile.open(next(root.glob("models/vvms/0.vvm"))) as model:
            self.synth.load_voice_model(model)
        self.style = next(s.id for c in self.synth.metas() if c.name == VOICE_NAME
                          for s in c.styles if s.name == STYLE_NAME)

    def _phrases(self, text):
        return self.synth.create_accent_phrases(text, self.style)

    def word(self, key, headword, reading, pitch) -> tuple[Clip, bytes]:
        phrases = self._phrases(headword.replace("〜", ""))
        engine_kana = "".join(m.text for p in phrases for m in p.moras)
        engine_acc = phrases[0].accent if len(phrases) == 1 else None
        if voice.same_reading(engine_kana, reading):
            source, morae = "engine", sum(len(p.moras) for p in phrases)
        else:  # OpenJTalk misread the headword: speak our reading instead
            source, morae = "data", voice.mora_count(reading.replace("〜", ""))
        acc = voice.accent(pitch, morae)
        if source == "data":
            try:
                phrases = self.synth.create_accent_phrases_from_kana(
                    voice.kana(reading.replace("〜", ""), acc or morae), self.style)
            except Exception:  # kana the parser rejects: keep the engine reading, flagged in the report
                source, acc = "engine-fallback", None
        elif acc:  # one word = one accent phrase with the deck's accent
            moras = [m for p in phrases for m in p.moras]
            phrases = self.synth.replace_mora_data(
                [dataclasses.replace(phrases[0], moras=moras, accent=acc, pause_mora=None)], self.style)
        clip = Clip(key, "word", headword, reading, engine_kana, source, acc, engine_acc, [p.accent for p in phrases])
        return clip, self._synth(phrases)

    def sentence(self, key, ja, ruby) -> tuple[Clip, bytes]:
        reading = voice.ruby_reading(ruby)
        phrases = self._phrases(ja)
        engine_kana = "".join(m.text for p in phrases for m in p.moras)
        source = "engine"
        if not voice.same_reading(engine_kana, reading):  # follow our furigana where the engine misreads
            phrases, source = self._phrases(reading), "data"
        clip = Clip(key, "sentence", ja, reading, engine_kana, source, None, None, [p.accent for p in phrases])
        return clip, self._synth(phrases)

    def _synth(self, phrases) -> bytes:
        query = self.synth.create_audio_query("あ", self.style)
        query.accent_phrases = phrases
        return self.synth.synthesis(query, self.style)


def to_opus(wav: bytes, out: Path, kbps: int = 24) -> float:
    """Encode to Ogg Opus; returns the audio duration in seconds."""
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", "pipe:0", "-ac", "1", "-c:a", "libopus",
                    "-b:a", f"{kbps}k", "-application", "voip", str(out)], input=wav, check=True)
    # WAV from VOICEVOX: 44-byte header, 16-bit mono at the query's sampling rate (bytes 24..27)
    rate = int.from_bytes(wav[24:28], "little")
    return (len(wav) - 44) / (2 * rate)


def sample(pack_path: Path, voicevox_root: Path, out: Path, per_level: int = 9) -> dict:
    """50 clips: the pitch-override demo words + words and sentences from every level, with a readback table."""
    out.mkdir(parents=True, exist_ok=True)
    db = sqlite3.connect(pack_path)
    rnd = random.Random(1)
    words = [db.execute("SELECT vocab_key, headword, reading, pitch FROM vocab WHERE headword=? LIMIT 1", (h,)).fetchone()
             for h in PITCH_OVERRIDE_DEMO]
    sentences = []
    for level in range(5, 0, -1):
        rows = db.execute("SELECT vocab_key, headword, reading, pitch FROM vocab WHERE level=? ORDER BY vocab_key",
                          (level,)).fetchall()
        words += rnd.sample(rows, per_level - 3)
        ex = db.execute("SELECT e.vocab_key || '#' || e.ord, e.ja, e.ruby FROM vocab_example e JOIN vocab v USING (vocab_key)"
                        " WHERE v.level=? AND e.kind='example' ORDER BY 1", (level,)).fetchall()
        sentences += rnd.sample(ex, 3)
    vv = Voicevox(voicevox_root)
    clips, synth_time = [], 0.0
    jobs = [(vv.word, w) for w in words if w] + [(vv.sentence, s) for s in sentences]
    for i, (fn, args) in enumerate(jobs, 1):
        t = time.perf_counter()
        clip, wav = fn(*args)
        synth_time += time.perf_counter() - t
        clip.seconds = to_opus(wav, out / f"{i:02d}-{clip.kind}.opus")
        clips.append(clip)
    audio = sum(c.seconds for c in clips)
    size = sum(f.stat().st_size for f in out.glob("*.opus"))
    stats = dict(clips=len(clips), audio_seconds=round(audio, 1), synth_seconds=round(synth_time, 1),
                 realtime_factor=round(synth_time / audio, 3), opus_bytes=size,
                 bytes_per_audio_second=round(size / audio))
    (out / "index.md").write_text(_index(clips, stats), encoding="utf-8")
    (out / "clips.json").write_text(json.dumps([dataclasses.asdict(c) for c in clips], ensure_ascii=False, indent=1),
                                    encoding="utf-8")
    return stats


def _index(clips: list[Clip], stats: dict) -> str:
    lines = [f"# VOICEVOX:{VOICE_NAME} 語音樣本\n", f"- 統計：{stats}\n",
             "| 檔案 | 種類 | 文字 | 讀音（資料） | 引擎讀音 | 採用 | 牌組重音 | 引擎原重音 | 最終重音 | 秒 |",
             "|---|---|---|---|---|---|---|---|---|---|"]
    for i, c in enumerate(clips, 1):
        lines.append(f"| {i:02d}-{c.kind}.opus | {c.kind} | {c.text} | {c.reading} | {c.engine_reading} | "
                     f"{c.reading_source} | {c.deck_accent or ''} | {c.engine_accent or ''} | "
                     f"{','.join(map(str, c.final_accents))} | {c.seconds:.1f} |")
    lines.append("\n署名：VOICEVOX:四国めたん")
    return "\n".join(lines) + "\n"


def targets(pack_path: Path, kind: str, level: int) -> list[tuple[str, tuple]]:
    """(media_key, Voicevox.word/sentence args) for one level. media_key = "<table>:<row key>" (docs §4.7)."""
    db = sqlite3.connect(pack_path)
    if kind == "words":
        rows = db.execute("SELECT vocab_key, headword, reading, pitch FROM vocab WHERE level=? ORDER BY vocab_key",
                          (level,)).fetchall()
        table = "vocab"
    else:
        rows = db.execute("SELECT e.vocab_key || '#' || e.ord, e.ja, e.ruby FROM vocab_example e JOIN vocab v "
                          "USING (vocab_key) WHERE v.level=? AND e.kind='example' ORDER BY v.vocab_key, e.ord",
                          (level,)).fetchall()
        table = "vocab_example"
    db.close()
    return [(f"{table}:{r[0]}", tuple(r)) for r in rows]


def _stem(out: Path, media_key: str, args: tuple) -> Path:
    """File name from the key and its text: a changed word or sentence gets a new clip, an unchanged one is reused."""
    return out / hashlib.sha1(json.dumps([media_key, *args], ensure_ascii=False).encode()).hexdigest()[:20]


def synthesize(items, make_voice, out: Path, encode=to_opus) -> dict:
    """Synthesize every item not already in out (resumable). Failures go to out/failures.json and are retried next run."""
    out.mkdir(parents=True, exist_ok=True)
    vv, failures, done, skipped, t0 = None, [], 0, 0, time.perf_counter()
    for media_key, args in items:
        stem = _stem(out, media_key, args)
        if stem.with_suffix(".json").exists():  # written last: the clip is complete
            skipped += 1
            continue
        vv = vv or make_voice()
        try:
            clip, wav = (vv.word if media_key.startswith("vocab:") else vv.sentence)(*args)
            clip.seconds = encode(wav, stem.with_suffix(".opus"))
        except Exception as e:  # one bad clip must not stop hours of work
            failures.append(dict(media_key=media_key, text=args[1], error=repr(e)))
            continue
        stem.with_suffix(".json").write_text(json.dumps(dict(media_key=media_key, **dataclasses.asdict(clip)),
                                                        ensure_ascii=False), encoding="utf-8")
        done += 1
    (out / "failures.json").write_text(json.dumps(failures, ensure_ascii=False, indent=1), encoding="utf-8")
    return dict(done=done, skipped=skipped, failed=len(failures), seconds=round(time.perf_counter() - t0))


def assemble(base_pack: Path, kind: str, level_dirs: list[tuple[int, Path]], out: Path, version: str,
             build_id: str | None = None, voice_version: str | None = None) -> str:
    """Write one audio pack (media rows only) from synthesized clips; return its Markdown report."""
    db = sqlite3.connect(base_pack)
    base_version, = db.execute("SELECT value FROM pack_meta WHERE key='pack_version'").fetchone()
    cur = db.execute("SELECT * FROM source WHERE source_id IN (SELECT source_id FROM vocab)")  # the spoken text
    text_sources = [dict(zip([c[0] for c in cur.description], row)) for row in cur]
    db.close()
    levels = "".join(f"n{lv}" for lv, _ in level_dirs)
    pack_id = "kotonoha-audio-words" if kind == "words" else f"kotonoha-audio-examples-{levels}"
    title = f"言の葉 音檔包：{'單字' if kind == 'words' else '例句 ' + levels.upper()}（VOICEVOX:四国めたん）"
    clips, missing = [], []
    with pack.create(out, pack_id=pack_id, pack_version=version, kind="public", title=title,
                     sources=[dict(SOURCE, version=voice_version), *text_sources], build=build_id) as w:
        w.execute("INSERT INTO pack_meta VALUES ('base_pack_version', ?)", (base_version,))
        for level, d in level_dirs:
            failed = {f["media_key"]: f["error"] for f in _load(d / "failures.json", [])}
            for media_key, args in targets(base_pack, kind, level):
                stem = _stem(d, media_key, args)
                if not stem.with_suffix(".json").exists():
                    missing.append((media_key, args[1], failed.get(media_key, "沒有生成（job 中斷或逾時）")))
                    continue
                clips.append(_load(stem.with_suffix(".json"), None))
                pack.insert(w, "media", [dict(media_key=media_key, source_id=SOURCE["source_id"], mime="audio/ogg",
                                              data=stem.with_suffix(".opus").read_bytes())])
    lines = [f"# {title} {version}\n", f"- 對應公開內容包 {base_version}",
             f"- 音檔 {len(clips):,} 段，共 {sum(c['seconds'] for c in clips) / 3600:.1f} 小時，"
             f"{out.stat().st_size / 1e6:.1f} MB；缺 {len(missing):,} 段"]
    errors = pack.validate(out)
    lines.append(f"- 驗證：{'通過' if not errors else '失敗'}")
    lines += [f"  - {e}" for e in errors]
    lines += _table("缺少的音檔（下次執行會重試）", ["key", "文字", "原因"], missing)
    lines += _table("engine-fallback：我們的讀音無法解析，改用引擎讀音（請人工確認）", ["key", "文字", "資料讀音", "引擎讀音"],
                    [(c["media_key"], c["text"], c["reading"], c["engine_reading"])
                     for c in clips if c["reading_source"] == "engine-fallback"])
    lines += _table("data：引擎讀錯，已改用資料讀音（可抽聽）", ["key", "文字", "資料讀音", "引擎讀音"],
                    [(c["media_key"], c["text"], c["reading"], c["engine_reading"])
                     for c in clips if c["reading_source"] == "data"])
    lines.append("\n署名：VOICEVOX:四国めたん")
    (out.parent / f"{pack_id}-LICENSES.md").write_text(
        build._licenses([dict(SOURCE, version=voice_version), *text_sources]), encoding="utf-8")
    return "\n".join(lines) + "\n"


def _load(path: Path, default):
    return json.loads(path.read_text(encoding="utf-8")) if path.exists() else default


def _table(title: str, head: list[str], rows: list) -> list[str]:
    if not rows:
        return [f"\n## {title}\n", "無。"]
    return ([f"\n## {title}（{len(rows):,}）\n", "| " + " | ".join(head) + " |", "|" + "---|" * len(head)]
            + ["| " + " | ".join(str(x).replace("|", "\\|") for x in r) + " |" for r in rows])


def release(dist: Path, version: str) -> tuple[dict, str]:
    """Manifest and Release notes for the audio packs in dist; refuse when a report lists missing clips."""
    files, base = [], None
    for f in sorted(dist.glob("*.kpack")):
        missing = re.search(r"缺 ([\d,]+) 段", f.with_suffix(".md").read_text(encoding="utf-8"))
        if not missing or missing[1] != "0":
            raise ValueError(f"{f.name} 缺音檔，先補齊再發佈（見 {f.with_suffix('.md').name}）")
        db = sqlite3.connect(f)
        meta = dict(db.execute("SELECT key, value FROM pack_meta"))
        media, = db.execute("SELECT count(*) FROM media").fetchone()
        db.close()
        base = meta["base_pack_version"]
        files.append(dict(file=f.name, title=meta["title"], media=media, size=f.stat().st_size,
                          sha256=hashlib.sha256(f.read_bytes()).hexdigest()))
    if not files:
        raise ValueError(f"{dist} 沒有音檔包")
    rows = "\n".join(f"| `{x['file']}` | {x['title']} | {x['media']:,} | {x['size'] / 1e6:.1f} MB |" for x in files)
    sums = "\n".join(f"- `{x['file']}`：`{x['sha256']}`" for x in files)
    notes = f"""## 內容
言の葉的單字與例句錄音，以 VOICEVOX 的「四国めたん」語音合成，對應公開內容包 {base} 起的單字與例句。

| 檔案 | 內容 | 音檔段數 | 大小 |
|---|---|---|---|
{rows}

## 下載與使用
1. 下載下方需要的音檔包：單字包涵蓋 N5–N1 全部單字；例句包依級數分開，只下載要學的級數即可。
2. 在言の葉 APP（0.2.0 以上）的「書庫」選擇「匯入內容包」，選取下載的 `.kpack` 檔。
3. 匯入後，單字卡與例句會播放錄音；沒有錄音的項目仍使用手機內建的日語語音。

## 檔案完整性（SHA-256）
{sums}

## 授權
VOICEVOX:四国めたん。音檔依 VOICEVOX 與四国めたん音源利用規約（https://zunko.jp/con_ongen_kiyaku.html ）使用；朗讀的文字來自言の葉公開內容包，完整署名見附件中各音檔包的 `-LICENSES.md`。
"""
    return dict(version=version, base_pack_version=base, files=files), notes
