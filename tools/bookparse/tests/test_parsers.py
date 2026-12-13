"""Synthetic samples only: no book text may live in this public repo."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import ichisatsu  # noqa: E402
import kiso_jiten  # noqa: E402
import oishii  # noqa: E402
import scanned  # noqa: E402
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


def _chars(text, x, top, size, step=None):
    step = step or size
    return [{"text": t, "x0": x + i * step, "x1": x + (i + 1) * step, "top": top, "bottom": top + size, "size": size}
            for i, t in enumerate(text)]


def test_oishii_block_from_synthetic_layout():
    head = _chars("棟", 65, 141, 72)[0]
    chars = (_chars("木", 180, 152, 14) + _chars("+", 218, 150, 14) + _chars("東", 238, 152, 14)  # components
             + _chars("東（東）に木（木）の家。", 308, 160, 11)                                     # mnemonic
             + _chars("訓", 54, 217, 8) + _chars("むね", 69, 215, 12)                              # kun reading
             + _chars("棟上", 166, 224, 13) + _chars("げ", 192, 224, 13) + _chars("むねあ", 166, 216, 7, 5)
             + _chars("音", 54, 248, 8) + _chars("トウ", 69, 248, 12))                             # on reading
    e = oishii.parse_block(chars, head)
    assert e["kanji"] == "棟" and e["components"] == ["木", "東"]
    assert e["mnemonic"] == "東（東）に木（木）の家。"
    assert e["kun"] == ["むね"] and e["on"] == ["トウ"]
    assert e["examples"] == [{"text": "棟上げ", "ruby": "{棟上|むねあ}げ", "reading": "むねあげ"}]


def test_cloze_blank_is_placed_inline():
    import extract
    line = _chars("絵を", 100, 100, 10) + _chars("　　　", 120, 100, 10) + _chars("。", 150, 100, 10)
    num = _chars("16", 130, 105, 8, 4)
    extract.inline_blank_numbers(line + num)
    assert "".join(c["text"] for c in sorted(line + num, key=lambda c: c["x0"])) == "絵を［16］。"


def test_answer_key_page():
    text = "\n".join(["模擬試験 第2回 正答表", "言語知識（文字・語彙）", "問題1 1 ③ 2 ①", "言語知識（文法）",
                      "問題8 ［3］   ④（3241） 4 ②", "読解", "問題10［5］    ①", "聴解", "問題5 1 ② 3(1)④"])
    k = ichisatsu.parse_answer_key(text)
    assert k["exam"] == 2 and k["lang"] == {1: (3, None), 2: (1, None), 3: (4, "3241"), 4: (2, None), 5: (1, None)}
    assert k["section"] == {1: "vocab", 8: "grammar", 10: "reading"}
    assert k["listen"] == {(5, "1"): 2, (5, "3(1)"): 4}


def test_listening_script_block():
    page = "\n".join(["問題1", "音声 01-02", "男と女が話しています。男はこのあと何をしますか。", "男：例の会話。",
                      "男はこのあと何をしますか。", "1 あ", "2 い", "3 う", "4 え", "正答 2"])
    (q,) = ichisatsu.parse_listening([(1, page)])
    assert (q["track"], q["stem"], q["options"], q["answer"]) == ("01-02", "男はこのあと何をしますか。", ["あ", "い", "う", "え"], 2)
    assert q["script"].endswith("男：例の会話。")


def test_mock_script_headers_and_grouped_answers():
    text = "\n".join(["問題1", "【例 01-01 正答 ③】", "例の会話。", "1 a", "2 b", "3 c",
                      "【1番", "01-02 正答 ④】", "会話。", "何をしますか。", "1 あ", "2 い", "3 う", "4 え",
                      "【2番 正答】", "会話二。", "どうしますか。", "1 か", "2 き", "3 く", "4 け"])
    qs = ichisatsu.parse_mock_scripts([text], 1, {"1:1-2": 3})
    assert [(q["no"], q["track"], q["answer"], q["stem"]) for q in qs] == [
        (1, "01-02", 4, "何をしますか。"), (2, None, 3, "どうしますか。")]
    page = "\n".join(["問題4", "1番", "音声 00-20", "男：文。", "女：1 あ", "2 い", "3 う",
                      "2番", "音声 00-21", "女：文二。", "男：1 か", "2 き", "3 く", "正答 (1番) 3 (2番) 1"])
    assert [(q["no"], q["answer"], q["options"][0]) for q in ichisatsu.parse_listening([(1, page)])] == [(1, 3, "あ"), (2, 1, "か")]


def test_dictionary_entry_layout():
    preface = '<p>前書き</p>'
    page = ('<p>序</p><p class="font-1em20" id="t">あおい　〔青い　蒼い〕<span class="gfont font-0em85">形容詞</span></p>'
            '<p><br/></p><p>　空の<ruby>色<rt>いろ</rt></ruby>。<span class="em-sesame">強</span>調'
            '<img class="gaiji" src="x.jpeg" alt="しかく１"/></p>'
            '<p><span class="gfont font-0em90">【分析】</span>「空が青い」「海が青い」</p>'
            '<p><span class="gfont font-0em90">［関連語］</span><span class="font-1em10">あおあお　‐っぽい</span></p>'
            '<p>説明 1 &lt; 2。</p>')
    (e,) = kiso_jiten.parse_pages([preface, page])
    assert (e["kana"], e["kanji"], e["pos"], e["related"]) == ("あおい", "青い", "形容詞", ["あおあお", "‐っぽい"])
    assert e["paragraphs"][0] == "空の{色|いろ}。<b>強</b>調❶"
    assert e["paragraphs"][-1] == "説明 1 ＜ 2。"
    assert e["examples"] == ["空が青い", "海が青い"]


def test_integrated_listening_two_questions_and_wrapped_option():
    text = "\n".join(["問題5", "【3番 01-37 正答 1 ④ 2 ③】", "話の本文。", "男：会話。",
                      "質問1 男の人はどれにしますか。", "1 あ", "2 い", "3 う", "4 え",
                      "この1冊で合格する(模擬試験）",
                      "質問2 女の人はどれにしますか。", "1 か", "2 き", "3 く",
                      "4 とても長い選択肢でございますので次の行に続いてしまう", "企画", "2021年12月22日 初版発行"])
    q1, q2 = ichisatsu.parse_mock_scripts([text], 1)
    assert (q1["sub"], q1["answer"], q1["stem"], q1["options"]) == (1, 4, "男の人はどれにしますか。", ["あ", "い", "う", "え"])
    assert (q2["sub"], q2["answer"], q2["options"][3]) == (2, 3, "とても長い選択肢でございますので次の行に続いてしまう企画")
    assert q1["script"] == q2["script"] == "話の本文。\n男：会話。"


def test_scanned_pages_to_pack(tmp_path):
    import json
    import sqlite3
    from build_kpack import add_scanned, kpack
    page = {"pdf_page": 7, "printed_page": "006", "entries": [
        {"id": "006-01", "word": "見る", "reading": "みる", "alt_words": ["観る"], "alt_readings": [],
         "meaning_zh": "看", "pos": "動II他", "pitch": "1", "example_ruby": "{空|そら}を 1 <b>{見|み}</b>る。",
         "example_zh": "看天空。", "forms": {"て": "見て"}, "note": None, "uncertain": [],
         "related": [{"type": "相反字", "word": "隠す", "reading": "かくす", "meaning_zh": "藏", "text": None},
                     {"type": "相似字", "word": None, "reading": None, "meaning_zh": None, "text": "{壊|こわ"},
                     {"type": "易混淆字", "word": "観る", "alt_words": ["視る"], "reading": "みる", "pos": "動II他",
                      "pitch": "1", "meaning_zh": "觀看", "text": None, "example_ruby": "<b>{観|み}</b>る。",
                      "example_zh": "觀看。"}]}],
        "extras": [{"type": "擬聲擬態語", "word": "わくわく", "reading": "わくわく", "meaning_zh": "興奮"}]}
    (tmp_path / "ocr").mkdir()
    (tmp_path / "ocr" / "p007.json").write_text(json.dumps(page, ensure_ascii=False), encoding="utf-8")
    entries = scanned.load(tmp_path / "ocr")
    src = [dict(source_id="s", title="t", author="a", url=None, version=None, license="proprietary",
                license_url=None, attribution="t", redistributable=0)]
    pack = tmp_path / "p.kpack"
    with kpack.create(pack, pack_id="p", pack_version="1.0.0", kind="personal", title="t", sources=src) as db:
        add_scanned(db, entries, "s", 1)
    assert kpack.validate(pack) == []
    db = sqlite3.connect(pack)
    assert db.execute("SELECT headword, note_ja, tags FROM vocab ORDER BY sort_key").fetchall() == [
        ("見る", "別寫：観る／活用：て 見て", "[]"), ("観る", "別寫：視る", '["易混淆字"]'),
        ("わくわく", None, '["擬聲擬態語"]')]
    assert db.execute("SELECT kind, ja, ruby FROM vocab_example WHERE vocab_key = 's:v:見る|みる' ORDER BY ord"
                      ).fetchall() == [("example", "空を1見る。", "{空|そら}を1<b>{見|み}</b>る。"),
                                       ("antonym", "隠す", "{隠す|かくす}"), ("related", "観る", "{観る|みる}")]


def test_grammar_shorthand_expands_to_merge_key_and_forms():
    from build_kpack import markup
    cases = {"〜ないでは（ずには）おかない": ("ないではおかない", ["ずにはおかない"]),
             "お / ご〜願う": ("お〜願う", ["ご〜願う"]),
             "～からには / ～以上": ("からには", ["以上"]),
             "～ことになる（～ことにはならない）": ("ことになる", []),
             "〜ばかりか": ("ばかりか", [])}
    for pattern, want in cases.items():
        assert markup.grammar_merge_key(ichisatsu.expand_variants(pattern)) == want, pattern
