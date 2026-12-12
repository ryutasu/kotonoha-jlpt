"""VOICEVOX synthesis of vocab words and example sentences (needs voicevox_core + ffmpeg; CI only)."""
import dataclasses
import json
import random
import sqlite3
import subprocess
import time
from pathlib import Path

from . import voice

VOICE_NAME, STYLE_NAME = "四国めたん", "ノーマル"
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
