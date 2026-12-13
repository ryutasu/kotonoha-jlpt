import tempfile
import unittest
from pathlib import Path

from kpack import openjlpt

FIX = Path(__file__).parent / "fixtures" / "openjlpt"


class OpenJLPTTest(unittest.TestCase):
    def setUp(self):
        self.grammar, self.examples = openjlpt.parse(sorted(FIX.glob("n*.json")), FIX / "grammar_zh.tsv")

    def test_only_translated_entries_are_included(self):
        self.assertEqual([g["grammar_key"] for g in self.grammar], ["ni-time", "de-wa-arimasen-ja-nai"])

    def test_grammar_row(self):
        g = self.grammar[1]
        self.assertEqual(g["merge_key"], "ではありません")
        self.assertEqual(g["forms"], '["じゃない"]')
        self.assertEqual(g["level"], 5)
        self.assertEqual(g["meaning_zh"], "不是")
        self.assertEqual(g["connection"], "名詞＋ではありません／な形容詞＋ではありません／名詞＋じゃない／な形容詞＋じゃない")
        self.assertEqual(self.grammar[0]["pattern"], "〜に（時間）")  # English note in the pattern translated

    def test_homographs_in_one_source_get_sense_suffix(self):
        # 〜に（time） shares に with the untranslated 〜に（destination）: both upstream entries count
        self.assertEqual(self.grammar[0]["merge_key"], "に#ni-time")
        self.assertEqual(self.grammar[1]["merge_key"], "ではありません")  # unique: no suffix

    def test_examples_keep_ruby_and_get_zh(self):
        e = [x for x in self.examples if x["grammar_key"] == "ni-time"]
        self.assertEqual([x["ord"] for x in e], [1, 2, 3])
        self.assertEqual(e[0]["ruby"], "{毎朝|まいあさ}7{時|じ}に{起|お}きます。")
        self.assertEqual(e[0]["zh"], "我每天早上七點起床。")

    def test_connection_tokens(self):
        self.assertEqual(openjlpt.connection("Verb-dict / Verb-nai + ことにしている"),
                         "動詞辭書形／動詞ない形＋ことにしている")
        self.assertEqual(openjlpt.connection("Verb-nai stem + ずに"), "動詞ない形（去ない）＋ずに")
        self.assertIsNone(openjlpt.connection("Verb-dict + same verb"))  # free text: needs a translation entry

    def test_stale_or_partial_translation_fails_loudly(self):
        with tempfile.TemporaryDirectory() as d:
            bad = Path(d) / "zh.tsv"
            text = (FIX / "grammar_zh.tsv").read_text(encoding="utf-8")
            bad.write_text(text.replace("is not; am not; are not", "is not"), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "de-wa-arimasen-ja-nai"):
                openjlpt.parse(sorted(FIX.glob("n*.json")), bad)
            bad.write_text("\n".join(l for l in text.splitlines() if "ni-time\tex3" not in l), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "ni-time"):
                openjlpt.parse(sorted(FIX.glob("n*.json")), bad)

    def test_translation_for_unknown_entry_fails_loudly(self):  # upstream renamed or removed an entry
        with tempfile.TemporaryDirectory() as d:
            bad = Path(d) / "zh.tsv"
            bad.write_text((FIX / "grammar_zh.tsv").read_text(encoding="utf-8") + "gone\tmeaning\tx\ty\n", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "gone"):
                openjlpt.parse(sorted(FIX.glob("n*.json")), bad)


if __name__ == "__main__":
    unittest.main()
