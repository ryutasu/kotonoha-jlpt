import unittest

from kpack import voice


class VoiceTextTest(unittest.TestCase):
    def test_same_reading_ignores_long_vowel_spelling(self):
        self.assertTrue(voice.same_reading("コーコー", "こうこう"))
        self.assertTrue(voice.same_reading("セーカツ", "せいかつ"))
        self.assertTrue(voice.same_reading("カメラ", "カメラ"))
        self.assertFalse(voice.same_reading("マ", "かん"))
        self.assertTrue(voice.same_reading("ギタア", "ギター"))  # VOICEVOX mora text spells ー as the vowel
        self.assertTrue(voice.same_reading("オカアサン", "おかあさん"))

    def test_accent_from_deck_pitch(self):
        # VOICEVOX has no accent 0: heiban is written as accent = number of morae
        self.assertEqual(voice.accent("0", 4), 4)
        self.assertEqual(voice.accent("2,0", 3), 2)  # first listed pitch is the main one
        self.assertIsNone(voice.accent(None, 3))
        self.assertIsNone(voice.accent("5", 3))  # out of range -> let the engine decide

    def test_kana_for_word(self):
        self.assertEqual(voice.kana("せっかく", 4), "セッカク'")
        self.assertEqual(voice.kana("だいたい", 1), "ダ'イタイ")
        self.assertEqual(voice.kana("きゃく", 1), "キャ'ク")  # small kana belong to the previous mora
        self.assertEqual(voice.kana("ギター", 1), "ギ'タア")  # VOICEVOX kana has no ー
        self.assertEqual(voice.kana("ニュース", 1), "ニュ'ウス")

    def test_mora_count(self):
        self.assertEqual(voice.mora_count("きゃっかん"), 4)

    def test_ruby_reading_text(self):
        self.assertEqual(voice.ruby_reading("{妹|いもうと}は<b>{高校|こうこう}</b>に"), "いもうとはこうこうに")


if __name__ == "__main__":
    unittest.main()
