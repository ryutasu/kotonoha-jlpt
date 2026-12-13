# 言の葉 Kotonoha

自用的 JLPT N5–N1 日語學習 Android APP，繁體中文介面。

## 安裝

1. 到 [Releases](https://github.com/ryutasu/kotonoha-jlpt/releases/latest) 下載最新的 `kotonoha-vX.Y.Z.apk`。
2. 在 Android 手機（Android 8.0 以上）開啟檔案安裝；第一次安裝時依提示允許「安裝不明來源的應用程式」。
3. 若出現 Play 安全防護「無法辨識開發人員」之類的提示，點「更多詳細資料」→「仍要安裝」即可。言の葉不經 Google Play 發行，所以會出現這個提示。
4. 更新時下載新版 APK 直接安裝即可，學習紀錄會保留。

**聽不到發音？** 言の葉用手機內建的文字轉語音朗讀日文。若複習時喇叭鈕換成「安裝日語語音以播放發音」，點它或到系統設定搜尋「文字轉語音」，把偏好的引擎設為「Google 語音服務」，再於該引擎的「安裝語音資料」中下載「日本語」。

## 開始使用

1. 開啟 APP，到「書庫」點「下載公開內容包」，取得 N5–N1 的單字、漢字與文法。
2. 到「我的」選擇要學的級數、目標級數、每日新單字數與每日新文法數（設為 0 即不學文法）。
3. 回到「今日」點「開始今天的學習」。先在心裡想讀音和意思，點卡片顯示答案，再依記得的程度選「忘記／困難／記得／簡單」，APP 會安排下次複習的時間。
4. 單字卡答案面列出單字裡的漢字，點一下可看該字的讀音、筆順動畫與含這個字的單字；今日頁的「漢字一覽」依級數列出所有漢字。
5. 今日頁的「文法」一列點「開始」學句型。新句型先讀說明卡（意思、接續、例句、解說），再選記得的程度；複習時先回想句型的意思，例句有標出句型時改為選擇題，答完顯示完整例句與中譯，評分可自行調整。「文法一覽」依級數列出所有句型。
6. 匯入含題目的個人內容包後，今日頁會出現「題目練習」：選一個題型開始作答，答完立即看到正解與解說；聽解沒有音檔時，可點「朗讀腳本」用手機語音聽，或點「顯示腳本」閱讀。清單上的「只看答錯」可重做答錯的題目。
7. 換手機或重裝前，到「我的」點「匯出備份」；在新手機用「從備份還原」。

## 內容包

APP 的學習資料放在「內容包」（副檔名 `.kpack`）裡，和 APP 分開更新。

- **公開內容包**：收錄 N5–N1 約一萬個單字（繁中釋義與例句）、一萬三千多個漢字與筆順（常用漢字附繁體中文字義）。在 APP 中選擇「下載公開內容包」即可取得最新版；也可以到 [Releases](https://github.com/ryutasu/kotonoha-jlpt/releases/tag/pack-latest) 下載 `kotonoha-public.kpack`，再於 APP 中選擇「匯入內容包」。
- **個人內容包**：用自己的書或題目製作的內容包，只在自己的電腦和手機上使用，匯入方式相同。

內容包格式見 [docs/content-pack.md](docs/content-pack.md)，製作工具見 [tools/pipeline](tools/pipeline)。

## 授權

程式碼以 [Apache License 2.0](LICENSE) 釋出。

公開內容包的資料不適用 Apache 2.0，各依原授權：

| 資料 | 來源 | 授權 |
|---|---|---|
| 單字、繁中釋義、例句 | egg rolls《JLPT N1–N5 一万词》<https://github.com/5mdld/anki-jlpt-decks> | [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/)（禁止商業使用） |
| 漢字字典 | KANJIDIC2，Electronic Dictionary Research and Development Group；繁體中文字義由言の葉撰寫（改作） | [CC BY-SA 4.0](https://www.edrdg.org/edrdg/licence.html) |
| 筆順 | KanjiVG，Ulrich Apel | [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) |
| 文法句型、解說、例句 | OpenJLPT <https://github.com/evanclan/OpenJLPT>；繁體中文由言の葉翻譯（改作） | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) |

每個版本都附 `LICENSES.md`，列出完整署名。市售書籍、JLPT 歷年試題與第三方音檔不收錄在本倉庫或公開內容包中。
