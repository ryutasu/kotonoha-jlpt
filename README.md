# 言の葉 Kotonoha

自用的 JLPT N5–N1 日語學習 Android APP，繁體中文介面。

## 內容包

APP 的學習資料放在「內容包」（副檔名 `.kpack`）裡，和 APP 分開更新。

- **公開內容包**：收錄 N5–N1 約一萬個單字（繁中釋義與例句）、一萬三千多個漢字與筆順。在 APP 中選擇「下載公開內容包」即可取得最新版；也可以到 [Releases](https://github.com/ryutasu/kotonoha-jlpt/releases/tag/pack-latest) 下載 `kotonoha-public.kpack`，再於 APP 中選擇「匯入內容包」。
- **個人內容包**：用自己的書或題目製作的內容包，只在自己的電腦和手機上使用，匯入方式相同。

內容包格式見 [docs/content-pack.md](docs/content-pack.md)，製作工具見 [tools/pipeline](tools/pipeline)。

## 授權

程式碼以 [Apache License 2.0](LICENSE) 釋出。

公開內容包的資料不適用 Apache 2.0，各依原授權：

| 資料 | 來源 | 授權 |
|---|---|---|
| 單字、繁中釋義、例句 | egg rolls《JLPT N1–N5 一万词》<https://github.com/5mdld/anki-jlpt-decks> | [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/)（禁止商業使用） |
| 漢字字典 | KANJIDIC2，Electronic Dictionary Research and Development Group | [CC BY-SA 4.0](https://www.edrdg.org/edrdg/licence.html) |
| 筆順 | KanjiVG，Ulrich Apel | [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) |

每個版本都附 `LICENSES.md`，列出完整署名。市售書籍、JLPT 歷年試題與第三方音檔不收錄在本倉庫或公開內容包中。
