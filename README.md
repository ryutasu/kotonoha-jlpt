# 言の葉 Kotonoha

自用的 JLPT N5–N1 日語學習 Android APP，繁體中文介面。

## 安裝

1. 到 [Releases](https://github.com/ryutasu/kotonoha-jlpt/releases/latest) 下載最新的 `kotonoha-vX.Y.Z.apk`。
2. 在 Android 手機（Android 8.0 以上）開啟檔案安裝；第一次安裝時依提示允許「安裝不明來源的應用程式」。
3. 更新時下載新版 APK 直接安裝即可，學習紀錄會保留。

## 開始使用

1. 開啟 APP，到「書庫」點「下載公開包」，取得 N5–N1 約一萬個單字。
2. 到「我的」選擇要學的級數、目標級數與每日新單字數。
3. 回到「今日」點「開始今天的學習」。先在心裡想讀音和意思，點卡片顯示答案，再依記得的程度選「忘記／困難／記得／簡單」，APP 會安排下次複習的時間。
4. 發音使用手機內建的日語語音。若沒有聲音，到系統設定的「文字轉語音」安裝日文語音。
5. 換手機或重裝前，到「我的」點「匯出備份」；在新手機用「從備份還原」。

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
