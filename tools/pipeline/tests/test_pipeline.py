import io
import json
import sqlite3
import tempfile
import unittest
from pathlib import Path

from kpack import eggrolls, kanjidic2, kanjivg, markup, pack

FIX = Path(__file__).parent / "fixtures"


class MarkupTest(unittest.TestCase):
    def test_anki_ruby_becomes_braces(self):
        self.assertEqual(
            markup.anki_to_ruby("妹[いもうと]は<b> 高校[こうこう]</b>に 通[かよ]っています"),
            "{妹|いもうと}は<b>{高校|こうこう}</b>に{通|かよ}っています",
        )

    def test_strip_ruby_gives_plain_text(self):
        self.assertEqual(markup.plain("{妹|いもうと}は<b>{高校|こうこう}</b>"), "妹は高校")

    def test_clean_removes_other_html_and_entities(self):
        self.assertEqual(markup.clean("CO<sub>2</sub>&nbsp;は<i>x</i><b>y</b>"), "CO2 はx<b>y</b>")

    def test_pitch_circled_digits(self):
        self.assertEqual(markup.pitch("⓪③"), "0,3")
        self.assertEqual(markup.pitch("①"), "1")
        self.assertIsNone(markup.pitch(""))

    def test_grammar_merge_key(self):
        cases = {
            "～ことになる（～ことにはならない）": ("ことになる", []),  # brackets go with their content
            "〜ないでは（ずには）おかない": ("ないではおかない", []),
            "〜(よ)うが〜まいが": ("うが〜まいが", []),  # inner wave dash kept
            "〜こと（instruction）": ("こと", []),
            "〜たら最後 / 〜が最後": ("たら最後", ["が最後"]),
            "〜くらい / 〜ぐらい（extent）": ("くらい", ["ぐらい"]),
            "お～願う／ご~願う": ("お〜願う", ["ご〜願う"]),  # ～ and ~ become 〜
            "～ ことにしている": ("ことにしている", []),
        }
        for pattern, want in cases.items():
            self.assertEqual(markup.grammar_merge_key(pattern), want, pattern)

    def test_bad_markup_detected(self):
        self.assertEqual(markup.problems("{a|b}<b>c</b>"), [])
        self.assertTrue(markup.problems("<i>c</i>"))
        self.assertTrue(markup.problems("<b>c"))
        self.assertTrue(markup.problems("a[b]"))


class EggrollsTest(unittest.TestCase):
    def setUp(self):
        self.vocab, self.examples = eggrolls.parse(FIX / "notes.csv")
        self.by_head = {}
        for v in self.vocab:
            self.by_head.setdefault(v["headword"], []).append(v)

    def test_reads_all_rows(self):
        self.assertEqual(len(self.vocab), 9)

    def test_vocab_fields(self):
        v = self.by_head["高校"][0]
        self.assertEqual(v["vocab_key"], "469b5ba2-a0bb-11ef-9eca-75d1f1bae144")
        self.assertEqual(v["merge_key"], "高校|こうこう")
        self.assertEqual(v["level"], 5)
        self.assertIsNone(v["freq_band"])
        self.assertEqual(v["pitch"], "0")
        self.assertEqual(v["meaning_zh"], "高中")
        self.assertEqual(v["note_ja"], "「高等学校」の略")
        self.assertEqual(json.loads(v["tags"]), [])
        self.assertIsNone(v["audio_media_key"])

    def test_freq_band_and_level_for_n3(self):
        v = self.by_head["なす"][0]
        self.assertEqual((v["level"], v["freq_band"]), (3, "low"))

    def test_examples_kind_and_ruby(self):
        ex = [e for e in self.examples if e["vocab_key"] == "469b5ba2-a0bb-11ef-9eca-75d1f1bae144"]
        self.assertEqual([e["kind"] for e in ex], ["example", "related"])
        self.assertEqual(ex[0]["ja"], "妹は高校に通っています")
        self.assertEqual(ex[0]["ruby"], "{妹|いもうと}は<b>{高校|こうこう}</b>に{通|かよ}っています")
        self.assertEqual(ex[0]["zh"], "妹妹在上高中")
        self.assertEqual(ex[1]["ord"], 2)

    def test_html_cleaned(self):
        v = self.by_head["二酸化炭素"][0]
        self.assertNotIn("<sub>", v["meaning_zh"])
        self.assertNotIn("&nbsp;", self.by_head["仕方ない"][0]["note_ja"])

    def test_headword_ruby_stripped(self):
        v = self.by_head["石鹸"][0]
        self.assertEqual((v["reading"], v["merge_key"]), ("せっけん", "石鹸|せっけん"))

    def test_loanword_origin_moved_out_of_reading(self):
        v = self.by_head["カメラ"][0]
        self.assertEqual((v["reading"], v["origin"], v["merge_key"]), ("カメラ", "camera", "カメラ|カメラ"))
        self.assertIsNone(self.by_head["高校"][0]["origin"])

    def test_homographs_share_merge_key(self):
        self.assertEqual(len({v["merge_key"] for v in self.by_head["まく"]}), 1)
        self.assertEqual(len({v["vocab_key"] for v in self.by_head["まく"]}), 2)

    def test_wrong_column_count_fails_loudly(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "bad.csv"
            p.write_text("#separator:Tab\na\tb\n", encoding="utf-8")
            with self.assertRaises(ValueError):
                eggrolls.parse(p)


class KanjidicTest(unittest.TestCase):
    def test_parse(self):
        rows, version = kanjidic2.parse(FIX / "kanjidic2.xml")
        self.assertEqual(version, "2026-345 (2026-12-10)")
        k = rows[0]
        self.assertEqual(k["literal"], "字")
        self.assertEqual((k["grade"], k["stroke_count"], k["freq_rank"], k["jlpt_old"], k["radical"]), (1, 6, 485, 3, 39))
        self.assertEqual(json.loads(k["on_readings"]), ["ジ"])
        self.assertEqual(json.loads(k["kun_readings"]), ["あざ", "あざな"])
        self.assertEqual(json.loads(k["nanori"]), ["な"])
        self.assertEqual(json.loads(k["meanings_en"]), ["character", "letter"])

    def test_sparse_entry_uses_first_stroke_count(self):
        rows, _ = kanjidic2.parse(FIX / "kanjidic2.xml")
        k = rows[1]
        self.assertEqual((k["stroke_count"], k["grade"], json.loads(k["meanings_en"])), (2, None, []))


class KanjidicJsonTest(unittest.TestCase):
    def test_json_mirror_gives_same_rows_as_xml(self):
        xml_rows, xml_version = kanjidic2.parse(FIX / "kanjidic2.xml")
        json_rows, json_version = kanjidic2.parse(FIX / "kanjidic2-en.json.zip")
        self.assertEqual(json_rows, xml_rows)
        self.assertEqual(json_version, xml_version)


class KanjiVGTest(unittest.TestCase):
    def test_parse_main_files_only(self):
        rows = {r["literal"]: r for r in kanjivg.parse(FIX / "kanjivg" / "kanji")}
        self.assertEqual(set(rows), {"字", "あ"})
        strokes = json.loads(rows["字"]["strokes"])
        self.assertEqual(len(strokes), 6)
        self.assertEqual(strokes[0]["type"], "㇑a")
        self.assertTrue(strokes[0]["d"].startswith("M52.73,9.5"))
        self.assertEqual(rows["字"]["viewbox"], "0 0 109 109")


SOURCES = [
    dict(source_id="s1", title="t", author="a", url=None, version="1", license="CC-BY-4.0",
         license_url=None, attribution="a", redistributable=1),
]


class PackTest(unittest.TestCase):
    def make(self, d, kind="public", redistributable=1):
        p = Path(d) / "t.kpack"
        src = [dict(SOURCES[0], redistributable=redistributable)]
        with pack.create(p, pack_id="t", pack_version="1.0.0", kind=kind, title="測試", sources=src) as db:
            pack.insert(db, "vocab", [dict(vocab_key="k", merge_key="字|じ", source_id="s1", level=5, freq_band=None,
                                           sort_key=1.0, headword="字", reading="じ", origin=None, pitch=None, pos=None,
                                           meaning_zh="字", note_ja=None, tags="[]", audio_media_key=None)])
            pack.insert(db, "vocab_example", [dict(vocab_key="k", ord=1, kind="example", ja="字だ",
                                                   ruby="<b>{字|じ}</b>だ", zh=None, source_id="s1", audio_media_key=None)])
        return p

    def test_valid_pack_has_no_errors(self):
        with tempfile.TemporaryDirectory() as d:
            p = self.make(d)
            self.assertEqual(pack.validate(p), [])
            db = sqlite3.connect(p)
            self.assertEqual(db.execute("PRAGMA user_version").fetchone()[0], pack.SCHEMA_VERSION)
            meta = dict(db.execute("SELECT key, value FROM pack_meta"))
            self.assertEqual(meta["format"], "kotonoha-pack")
            self.assertEqual(meta["kind"], "public")
            db.close()

    def test_public_pack_rejects_non_redistributable_source(self):
        with tempfile.TemporaryDirectory() as d:
            p = self.make(d, redistributable=0)
            self.assertTrue(any("redistributable" in e for e in pack.validate(p)))

    def test_personal_pack_allows_non_redistributable_source(self):
        with tempfile.TemporaryDirectory() as d:
            self.assertEqual(pack.validate(self.make(d, kind="personal", redistributable=0)), [])

    def test_validate_catches_bad_rows(self):
        with tempfile.TemporaryDirectory() as d:
            p = self.make(d)
            db = sqlite3.connect(p)
            db.execute("UPDATE vocab_example SET ruby='{字|じ}だよ'")
            db.execute("UPDATE vocab SET level=9, source_id='nope', tags='x'")
            db.execute("INSERT INTO vocab_example VALUES ('ghost',1,'example','a','a',NULL,'s1',NULL)")
            db.commit()
            db.close()
            errors = "\n".join(pack.validate(p))
            for word in ("ruby", "level", "source_id", "tags", "ghost"):
                self.assertIn(word, errors)

    def test_pack_version_must_be_semver(self):
        with tempfile.TemporaryDirectory() as d:
            p = self.make(d)
            db = sqlite3.connect(p)
            db.execute("UPDATE pack_meta SET value='20261212-abc' WHERE key='pack_version'")
            db.commit()
            db.close()
            self.assertTrue(any("pack_version" in e for e in pack.validate(p)))

    def test_pack_version_major_must_equal_schema_version(self):
        with tempfile.TemporaryDirectory() as d:
            p = self.make(d)
            db = sqlite3.connect(p)
            db.execute("UPDATE pack_meta SET value='2.0.0' WHERE key='pack_version'")
            db.commit()
            db.close()
            self.assertTrue(any("MAJOR" in e for e in pack.validate(p)))

    def test_default_pack_version_comes_from_sources_toml(self):
        from kpack import build
        self.assertRegex(build.configured_version(), r"^\d+\.\d+\.\d+$")

    def test_validate_requires_a_synonym_explanation(self):
        with tempfile.TemporaryDirectory() as d:
            p = self.make(d)
            db = sqlite3.connect(p)
            db.execute("INSERT INTO synonym_note (note_key, source_id, title, members) VALUES ('n','s1','a／b','[]')")
            db.commit()
            db.close()
            self.assertTrue(any("synonym_note" in e for e in pack.validate(p)))

    def test_validate_catches_bad_answer_index(self):
        with tempfile.TemporaryDirectory() as d:
            p = self.make(d)
            db = sqlite3.connect(p)
            db.execute("INSERT INTO question (question_key, source_id, section, stem, choices, answer) "
                       "VALUES ('q','s1','vocab','x','[\"a\",\"b\"]',2)")
            db.commit()
            db.close()
            self.assertTrue(any("answer" in e for e in pack.validate(p)))


if __name__ == "__main__":
    unittest.main()


class BuildTest(unittest.TestCase):
    def test_build_with_translated_grammar(self):
        from kpack import build
        with tempfile.TemporaryDirectory() as d:
            out = Path(d)
            g = FIX / "openjlpt"
            inputs = build.Inputs(notes=FIX / "notes.csv", notes_version="abc", kanjidic2=FIX / "kanjidic2.xml",
                                  kanjivg_dir=FIX / "kanjivg" / "kanji", kanjivg_version="r1", zh_fixes=FIX / "zh_tw.tsv",
                                  grammar=sorted(g.glob("n*.json")), grammar_version="c1", grammar_zh=g / "grammar_zh.tsv")
            manifest = build.build(inputs, out, pack_version="1.2.3")
            self.assertEqual((manifest["counts"]["grammar"], manifest["counts"]["grammar_example"]), (2, 6))
            self.assertIn("openjlpt-grammar", (out / "LICENSES.md").read_text(encoding="utf-8"))
            self.assertIn("文法抽樣", (out / "report.md").read_text(encoding="utf-8"))

    def test_build_from_local_inputs(self):
        from kpack import build
        with tempfile.TemporaryDirectory() as d:
            out = Path(d)
            inputs = build.Inputs(notes=FIX / "notes.csv", notes_version="abc",
                                  kanjidic2=FIX / "kanjidic2.xml", kanjivg_dir=FIX / "kanjivg" / "kanji",
                                  kanjivg_version="r1", zh_fixes=FIX / "zh_tw.tsv")
            manifest = build.build(inputs, out, pack_version="1.2.3", build_id="b1")
            kpack_file = out / "kotonoha-public.kpack"
            self.assertEqual(pack.validate(kpack_file), [])
            self.assertEqual(manifest["counts"], {"vocab": 9, "vocab_example": 14, "kanji": 2, "kanji_strokes": 2})
            self.assertEqual(json.loads((out / "pack-manifest.json").read_text())["sha256"], manifest["sha256"])
            self.assertEqual(manifest["size"], kpack_file.stat().st_size)
            self.assertEqual(manifest["build"], "b1")
            self.assertNotIn("grammar", manifest["counts"])
            db = sqlite3.connect(kpack_file)
            self.assertEqual(dict(db.execute("SELECT key, value FROM pack_meta"))["build"], "b1")
            db.close()
            report = (out / "report.md").read_text(encoding="utf-8")
            self.assertIn("高校", report)
            self.assertIn("驗證：通過", report)
            notes = build.release_notes(manifest, "## 1.2.3\n\n- 修正\n\n## 1.0.0\n\n- 舊\n")
            self.assertIn("- 修正", notes)
            self.assertNotIn("- 舊", notes)
            self.assertIn("pack-latest/kotonoha-public.kpack", notes)
            self.assertNotIn("抽樣", notes)
            with self.assertRaises(SystemExit):
                build.release_notes(manifest, "## 9.9.9\n")
            licenses = (out / "LICENSES.md").read_text(encoding="utf-8")
            for s in ("CC-BY-NC-4.0", "CC-BY-SA-4.0", "CC-BY-SA-3.0", "egg rolls"):
                self.assertIn(s, licenses)
            db = sqlite3.connect(kpack_file)
            versions = dict(db.execute("SELECT source_id, version FROM source"))
            self.assertEqual(versions, {"eggrolls-jlpt10k": "abc", "kanjidic2": "2026-345 (2026-12-10)", "kanjivg": "r1"})
            db.close()


class StraySpaceTest(unittest.TestCase):
    def test_stray_separator_space_removed_when_plain_has_none(self):
        with tempfile.TemporaryDirectory() as d:
            src = (FIX / "notes.csv").read_text(encoding="utf-8")
            p = Path(d) / "n.csv"
            p.write_text(src.replace("通[かよ]っています", "通[かよ]って います"), encoding="utf-8")
            _, ex = eggrolls.parse(p)
            ruby = next(e["ruby"] for e in ex if e["ja"] == "妹は高校に通っています")
            self.assertEqual(markup.plain(ruby), "妹は高校に通っています")


class DownloadRetryTest(unittest.TestCase):
    def test_retries_transient_network_errors(self):
        import urllib.error
        from unittest import mock
        from kpack import build
        calls = []

        class Resp(io.BytesIO):
            def __enter__(self):
                return self

            def __exit__(self, *a):
                return False

        def flaky(req, timeout):
            calls.append(req.full_url)
            if len(calls) < 3:
                raise urllib.error.URLError("timed out")
            return Resp(b"data")

        with tempfile.TemporaryDirectory() as d, mock.patch("urllib.request.urlopen", flaky), \
                mock.patch("time.sleep"):
            dest = build._download("https://example.invalid/x", Path(d) / "x")
            self.assertEqual(dest.read_bytes(), b"data")
        self.assertEqual(len(calls), 3)


class FixesTest(unittest.TestCase):
    def rows(self):
        vocab = [dict(vocab_key="k", meaning_zh="資料；數據")]
        examples = [dict(vocab_key="k", ord=1, zh="提取數據")]
        return vocab, examples

    def write(self, d, text):
        p = Path(d) / "zh_tw.tsv"
        p.write_text("# comment\n" + text, encoding="utf-8")
        return p

    def test_applies_substring_fix_to_the_named_row_only(self):
        from kpack import fixes
        vocab, examples = self.rows()
        with tempfile.TemporaryDirectory() as d:
            n = fixes.apply(vocab, examples, self.write(d, "vocab_example\tk\t1\tzh\t數據\t資料\n"))
        self.assertEqual((n, examples[0]["zh"], vocab[0]["meaning_zh"]), (1, "提取資料", "資料；數據"))

    def test_stale_fix_fails_loudly(self):
        from kpack import fixes
        vocab, examples = self.rows()
        with tempfile.TemporaryDirectory() as d, self.assertRaises(ValueError):
            fixes.apply(vocab, examples, self.write(d, "vocab\tk\t\tmeaning_zh\t視頻\t影片\n"))

    def test_term_hits_counts_mainland_terms(self):
        from kpack import fixes
        vocab, examples = self.rows()
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / "t.txt"
            p.write_text("# c\n數據\t資料\n視頻\t影片\n", encoding="utf-8")
            self.assertEqual(fixes.term_hits(vocab, examples, p), {"數據": 2})


class SchemaMinor1Test(unittest.TestCase):
    def make(self, d):
        return PackTest.make(self, d, kind="personal", redistributable=0)

    def test_minor_1_tables_and_nullable_meaning(self):
        with tempfile.TemporaryDirectory() as d:
            p = self.make(d)
            db = sqlite3.connect(p)
            self.assertEqual(dict(db.execute("SELECT key, value FROM pack_meta"))["schema_minor"], str(pack.SCHEMA_MINOR))
            db.execute("UPDATE vocab SET meaning_zh = NULL")
            db.execute("INSERT INTO grammar (grammar_key, merge_key, source_id, pattern, meaning_zh, meaning_ja, forms, chapter)"
                       " VALUES ('g','ばかり','s1','〜ばかり',NULL,'…だけ','[\"ばかりだ\"]','第1章')")
            db.execute("INSERT INTO question (question_key, source_id, section, stem, choices, answer, explanation_ja)"
                       " VALUES ('q','s1','vocab','<u>字</u>','[\"a\",\"b\"]',0,'説明')")
            db.execute("INSERT INTO passage (passage_key, source_id, ruby) VALUES ('p','s1','<u>{字|じ}</u>を読む')")
            db.execute("INSERT INTO kanji_mnemonic VALUES ('字','s1',1,'[\"宀\",\"子\"]','家の中の子','[\"ジ\"]','[]','[\"もじ\"]','子',1)")
            db.execute("INSERT INTO kanji_example VALUES ('字','s1',1,'文字','{文字|もじ}','もじ')")
            db.commit()
            db.close()
            self.assertEqual(pack.validate(p), [])

    def test_minor_1_bad_rows_caught(self):
        with tempfile.TemporaryDirectory() as d:
            p = self.make(d)
            db = sqlite3.connect(p)
            db.execute("INSERT INTO kanji_mnemonic VALUES ('字','s1',9,'x',NULL,'[]','[]','[]',NULL,1)")
            db.execute("INSERT INTO kanji_example VALUES ('字','s1',1,'文字','{文字|もじ}です','もじ')")
            db.execute("INSERT INTO grammar (grammar_key, merge_key, source_id, pattern, forms) VALUES ('g','a','s1','a','x')")
            db.commit()
            db.close()
            errors = "\n".join(pack.validate(p))
            for word in ("kanji_mnemonic.level", "kanji_mnemonic.components", "kanji_example.ruby", "grammar.forms"):
                self.assertIn(word, errors)

    def test_grammar_merge_key_must_be_normalized(self):
        with tempfile.TemporaryDirectory() as d:
            p = self.make(d)
            db = sqlite3.connect(p)
            db.execute("INSERT INTO grammar (grammar_key, merge_key, source_id, pattern) VALUES ('g1','ことにする','s1','〜ことにする')")
            db.execute("INSERT INTO grammar (grammar_key, merge_key, source_id, pattern) VALUES ('g2','〜ことになる','s1','〜ことになる')")
            db.commit()
            db.close()
            errors = "\n".join(pack.validate(p))
            self.assertIn("grammar.merge_key", errors)
            self.assertIn("〜ことになる", errors)
            self.assertNotIn("'ことにする'", errors)
            self.assertEqual(markup.grammar_merge_key("に#ni-time"), ("に#ni-time", []))  # §4.8.1 sense suffix passes

    def test_minor_0_pack_without_new_tables_still_validates(self):
        with tempfile.TemporaryDirectory() as d:
            p = self.make(d)
            db = sqlite3.connect(p)
            db.execute("DROP TABLE kanji_mnemonic")
            db.execute("DROP TABLE kanji_example")
            db.execute("UPDATE pack_meta SET value='0' WHERE key='schema_minor'")
            db.commit()
            db.close()
            self.assertEqual(pack.validate(p), [])
