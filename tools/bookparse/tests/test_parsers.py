"""Synthetic samples only: no book text may live in this public repo."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import ichisatsu  # noqa: E402
import oishii  # noqa: E402
from build_kpack import u, b, strip_marks  # noqa: E402


def test_vocab_line_word_reading_style():
    got = ichisatsu.parse_vocab_line("□ 学校 がっこう □ 勉強 べんきょう（する）", "名詞", "core", 1)
    assert [(v["word"], v["reading"], v["suru"]) for v in got] == [("学校", "がっこう", False), ("勉強", "べんきょう", True)]


def test_vocab_line_furigana_style_and_alternatives():
    got = ichisatsu.parse_vocab_line("□ {汚|よご/けが}す □ {食|た}べる", None, None, 1)
    assert (got[0]["word"], got[0]["reading"], got[0]["alt_readings"]) == ("汚す", "よごす", ["けがす"])
    assert got[1]["reading"] == "たべる"


def test_split_options():
    assert ichisatsu.split_options("1 あか 2 あお 3 き 4 しろ") == {1: "あか", 2: "あお", 3: "き", 4: "しろ"}
    assert ichisatsu.split_options("今日は 1 日") is None


def test_questions_with_answers_and_wrapped_stem():
    page = "\n".join([
        "問題1 【　 　】の言葉の読み方として最もよいものを、1・2・3・4から一つ選びなさい。",
        "【学校】へ行く。", "1", "1 がっこう 2 がこう 3 かっこう 4 がっこ",
        "長い文の途中で", "2", "切れた。", "1 あ 2 い", "3 う 4 え",
        "正答 ① 1 ② 4",
    ])
    qs, passages = ichisatsu.parse_questions([(10, page)], "vocabulary")
    assert [(q["no"], q["answer"]) for q in qs] == [(1, 1), (2, 4)]
    assert qs[1]["stem"] == "長い文の途中で切れた。" and qs[1]["options"] == ["あ", "い", "う", "え"]
    assert passages == []


def test_grammar_entry():
    page = "\n".join(["「例」シリーズ", "1", "01", "～ものだ", "意味 当然だ", "接続 Vる＋ものだ",
                      "するものだ / 行くものだ", "1 人は【失敗する】ものだ。", "2 例文二。", "3", "例文三。"])
    (g,) = ichisatsu.parse_grammar([(5, page)], ["「例」シリーズ"])
    assert (g["no"], g["pattern"], g["meaning"], g["connection"]) == (1, "～ものだ", "当然だ", "Vる＋ものだ")
    assert g["forms"] == ["するものだ", "行くものだ"] and len(g["examples"]) == 3 and g["chapter"] == "「例」シリーズ"


def test_markup_conversion():
    assert u("【学校】へ") == "<u>学校</u>へ" and b("【もの】だ") == "<b>もの</b>だ"
    assert strip_marks("<b>もの</b>だ") == "ものだ"


def test_oishii_segments_split_on_gap():
    c = lambda t, x: {"text": t, "x0": x, "x1": x + 10, "top": 100}
    assert [s[2] for s in oishii.segments([c("訓", 0), c("あ", 20), c("い", 30)])] == ["訓", "あい"]
