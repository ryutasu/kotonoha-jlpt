# 言の葉 Kotonoha

自用的 JLPT N5–N1 日語學習 Android APP，繁體中文介面。

## 內容包

學習資料不放在 APP 程式裡，而是放在「內容包」（`.kpack`，單一 SQLite 檔）。格式見 [docs/content-pack.md](docs/content-pack.md)。

- **公開內容包**：由 [tools/pipeline](tools/pipeline) 從公開授權資料建置，CI 發佈在 Releases：
  `https://github.com/ryutasu/kotonoha-jlpt/releases/download/pack-latest/kotonoha-public.kpack`
- **個人內容包**：使用者在自己電腦上用自己的書與題目產生，直接複製到手機匯入，不經過 GitHub。

## 授權

**程式碼**（本倉庫所有原始碼與文件）以 [Apache License 2.0](LICENSE) 釋出。

**資料**不適用 Apache 2.0，各依原授權。公開內容包是下列來源的彙編，各來源分表保存、互不混合：

| 資料 | 來源 | 授權 |
|---|---|---|
| 單字、繁中釋義、例句 | egg rolls《JLPT N1–N5 一万词》<https://github.com/5mdld/anki-jlpt-decks> | [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/)（禁止商業使用） |
| 漢字字典 | KANJIDIC2，Electronic Dictionary Research and Development Group | [CC BY-SA 4.0](https://www.edrdg.org/edrdg/licence.html) |
| 筆順 | KanjiVG，Ulrich Apel | [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) |

每次發佈的內容包都附 `LICENSES.md`，列出來源版本與完整署名；APP 的授權頁也從內容包的 `source` 表讀取。`tools/pipeline/tests/fixtures/` 內的測試資料節錄自上述來源，授權同上。

**不收錄於本倉庫或公開內容包**：市售書籍內容、JLPT 歷年真題（版權屬主辦單位）、NHK 與 VOICEPEAK 音檔。這些只能由使用者在自己的裝置上做成個人內容包。
