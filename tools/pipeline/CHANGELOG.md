# 公開內容包變更紀錄

版本規則：MAJOR＝schema_version；MINOR＝新增內容或來源；PATCH＝修正。改內容的 PR 要同時改 `sources.toml` 的 `[pack].version` 並在這裡加一節，CI 會把該節放進 Release notes。

## 1.0.0

- 第一版公開內容包（格式 schema v1）。
- 單字 10,654 筆與例句／關聯詞／反義詞 18,215 筆：egg rolls《JLPT N1–N5 一万词》繁中欄位（CC BY-NC 4.0），不含音檔。
- 漢字 13,108 字：KANJIDIC2（CC BY-SA 4.0）。
- 筆順 6,703 字：KanjiVG r20260714（CC BY-SA 3.0）。
- 資料修正：外來語語源移至 `origin`、表記中的 Anki 振假名還原、例句多餘空白清除。
