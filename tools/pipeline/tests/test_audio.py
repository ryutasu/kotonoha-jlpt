import json
import sqlite3
import tempfile
import unittest
from pathlib import Path

from kpack import audio, build, pack

FIX = Path(__file__).parent / "fixtures"


class FakeVoice:
    """Stands in for VOICEVOX: fails on one headword, flags another as engine-fallback."""
    def __init__(self):
        self.calls = 0

    def word(self, key, headword, reading, pitch):
        self.calls += 1
        if headword == FAIL:
            raise RuntimeError("boom")
        src = "engine-fallback" if headword == FALLBACK else "engine"
        return audio.Clip(key, "word", headword, reading, reading, src, None, None, [1]), b"wav"

    def sentence(self, key, ja, ruby):
        self.calls += 1
        return audio.Clip(key, "sentence", ja, ruby, ruby, "data", None, None, [1]), b"wav"


def fake_encode(wav, out):
    out.write_bytes(b"OggS" + wav)
    return 1.5


class AudioBuildTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.base = Path(cls.tmp.name) / "base"
        inputs = build.Inputs(notes=FIX / "notes.csv", notes_version="abc", kanjidic2=FIX / "kanjidic2.xml",
                              kanjivg_dir=FIX / "kanjivg" / "kanji", kanjivg_version="r1", zh_fixes=FIX / "zh_tw.tsv")
        build.build(inputs, cls.base, pack_version="1.1.0", build_id="b1")
        cls.pack = cls.base / "kotonoha-public.kpack"
        db = sqlite3.connect(cls.pack)
        cls.level, = db.execute("SELECT level FROM vocab GROUP BY level ORDER BY count(*) DESC LIMIT 1").fetchone()
        heads = [h for (h,) in db.execute("SELECT headword FROM vocab WHERE level=? ORDER BY vocab_key", (cls.level,))]
        db.close()
        global FAIL, FALLBACK
        FAIL, FALLBACK = heads[0], heads[1]

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def test_targets_cover_words_and_example_sentences_of_a_level(self):
        words = audio.targets(self.pack, "words", self.level)
        db = sqlite3.connect(self.pack)
        n, = db.execute("SELECT count(*) FROM vocab WHERE level=?", (self.level,)).fetchone()
        self.assertEqual(len(words), n)
        self.assertTrue(all(k.startswith("vocab:") for k, _ in words))
        sentences = audio.targets(self.pack, "examples", self.level)
        self.assertTrue(all(k.startswith("vocab_example:") and "#" in k for k, _ in sentences))

    def test_resume_skips_done_clips_and_retries_failures(self):
        with tempfile.TemporaryDirectory() as d:
            out = Path(d)
            items = audio.targets(self.pack, "words", self.level)
            vv = FakeVoice()
            stats = audio.synthesize(items, lambda: vv, out, encode=fake_encode)
            self.assertEqual((stats["done"], stats["failed"]), (len(items) - 1, 1))
            self.assertEqual(json.loads((out / "failures.json").read_text())[0]["text"], FAIL)
            vv2 = FakeVoice()
            stats = audio.synthesize(items, lambda: vv2, out, encode=fake_encode)
            self.assertEqual(vv2.calls, 1)  # only the failed clip is tried again
            self.assertEqual(stats["skipped"], len(items) - 1)

    def test_assemble_writes_a_valid_audio_pack_and_report(self):
        with tempfile.TemporaryDirectory() as d:
            clips = Path(d) / "clips"
            audio.synthesize(audio.targets(self.pack, "words", self.level), FakeVoice, clips, encode=fake_encode)
            out = Path(d) / "kotonoha-audio-words.kpack"
            report = audio.assemble(self.pack, "words", [(self.level, clips)], out, "1.0.0", "b1")
            self.assertEqual(pack.validate(out), [])
            db = sqlite3.connect(out)
            meta = dict(db.execute("SELECT key, value FROM pack_meta"))
            self.assertEqual((meta["pack_id"], meta["base_pack_version"]), ("kotonoha-audio-words", "1.1.0"))
            keys = {k for (k,) in db.execute("SELECT media_key FROM media")}
            self.assertEqual(db.execute("SELECT DISTINCT mime FROM media").fetchall(), [("audio/ogg",)])
            self.assertIn(audio.SOURCE["source_id"], {s for (s,) in db.execute("SELECT source_id FROM source")})
            db.close()
            want = {k for k, _ in audio.targets(self.pack, "words", self.level)}
            self.assertEqual(want - keys, {k for k, a in audio.targets(self.pack, "words", self.level) if a[1] == FAIL})
            self.assertIn(FAIL, report)  # missing clips listed
            self.assertIn(FALLBACK, report)  # engine-fallback words listed for a human to check
            self.assertIn("VOICEVOX:四国めたん", report)


if __name__ == "__main__":
    unittest.main()
