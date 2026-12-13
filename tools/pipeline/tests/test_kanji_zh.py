import json
import sqlite3
import tempfile
import unittest
from pathlib import Path

from kpack import build, kanjidic2, pack

FIX = Path(__file__).parent / "fixtures"
TSV = FIX / "kanji_zh" / "kanji_zh.tsv"


def rows():
    return kanjidic2.parse(FIX / "kanjidic2.xml")[0]


class KanjiZhTest(unittest.TestCase):
    def test_translated_kanji_get_chinese_meanings_others_stay_null(self):
        r = {x["literal"]: x for x in kanjidic2.apply_zh(rows(), TSV)}
        self.assertEqual(json.loads(r["字"]["meanings_zh"]), ["字", "文字"])
        self.assertIsNone(r["丂"]["meanings_zh"])

    def test_changed_upstream_english_fails(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "t.tsv"
            p.write_text("字\tcharacter\t字\n", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "字"):
                kanjidic2.apply_zh(rows(), p)

    def test_kanji_missing_upstream_fails(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "t.tsv"
            p.write_text("字\tcharacter; letter\t字\n鬱\tgloom\t憂鬱\n", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "鬱"):
                kanjidic2.apply_zh(rows(), p)

    def test_duplicate_row_or_bad_sense_count_fails(self):
        for body in ("字\tcharacter; letter\t字\n字\tcharacter; letter\t文字\n",
                     "字\tcharacter; letter\t字；文字；字母；書；字體\n",
                     "字\tcharacter; letter\t字；\n"):
            with self.subTest(body=body), tempfile.TemporaryDirectory() as d:
                p = Path(d) / "t.tsv"
                p.write_text(body, encoding="utf-8")
                with self.assertRaisesRegex(ValueError, "字"):
                    kanjidic2.apply_zh(rows(), p)

    def test_build_writes_meanings_zh_and_credits_the_translation(self):
        with tempfile.TemporaryDirectory() as d:
            out = Path(d)
            inputs = build.Inputs(notes=FIX / "notes.csv", notes_version="abc", kanjidic2=FIX / "kanjidic2.xml",
                                  kanjivg_dir=FIX / "kanjivg" / "kanji", kanjivg_version="r1",
                                  zh_fixes=FIX / "zh_tw.tsv", kanji_zh=TSV)
            manifest = build.build(inputs, out, pack_version="1.2.3")
            kp = out / "kotonoha-public.kpack"
            self.assertEqual(pack.validate(kp), [])
            db = sqlite3.connect(kp)
            self.assertEqual(db.execute("SELECT meanings_zh FROM kanji WHERE literal='字'").fetchone()[0], '["字", "文字"]')
            db.close()
            self.assertIn("繁中字義由言の葉撰寫", (out / "LICENSES.md").read_text(encoding="utf-8"))
            self.assertIn("繁中字義：1", (out / "report.md").read_text(encoding="utf-8"))
            notes = build.release_notes(manifest, "## 1.2.3\n\n- 新增\n")
            self.assertIn("1 字附繁體中文字義", notes)
            self.assertIn("KANJIDIC2，繁中字義由言の葉撰寫", notes)


if __name__ == "__main__":
    unittest.main()
