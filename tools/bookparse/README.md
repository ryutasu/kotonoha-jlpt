# bookparse：把自己的參考書轉成個人內容包

在**自己的電腦**上把市售參考書（PDF）解析成 `personal-books.kpack`（格式見 `docs/content-pack.md`），複製到手機，在言の葉 APP 裡「匯入內容包」即可。書的內容只在你的電腦與手機上，**不要 commit 任何輸出**。

## 用法

```
pip install pdfplumber
python tools/bookparse/build_kpack.py --books "I:/言の葉/參考資料" --out "I:/言の葉/個人內容包"
```

需要 Python 3.11 以上。約 5 分鐘，完成時會自動做格式檢查，通過才會覆蓋舊的內容包。更新工具時在倉庫資料夾執行 `git pull`，再跑一次同樣的指令即可。

輸出：`personal-books.kpack` 與 `intermediate/*.json`（每本書的中間資料，可人工檢查）。之後只想改打包方式時加 `--cache 輸出/intermediate`，不用重讀 PDF。

## 支援的書

| 書 | 抽出內容 |
|---|---|
| JLPT N2 / N1 この一冊で合格する | 單字（表記＋讀音、詞性分區）、文法條目（意味・接続・例句）、文字語彙與文法練習題、讀解練習（含各選項解說）、聽解練習（腳本與選項）、模擬試驗兩回的文字語彙・文法・讀解，全部附正解 |
| おいしいかんじ N1 | 漢字：部件、記憶法、音訓、例詞（含振假名） |

尚未支援：模擬試驗的聽解（解答已讀取，腳本版面待處理）、掃描版 PDF（需 OCR）。聽力音檔不在 PDF 內，題目記有音檔編號（例如 `00-02`），之後可對應你自己下載的音檔。

## 原理

- `extract.py`：用字級分開本文與振假名（振假名可丟掉或保留成 `{漢字|かな}`），用細橫線偵測題目畫線字並標成 `【】`。
- `ichisatsu.py`：依書中標題自動切出單字表、練習題、文法區，不寫死頁碼。
- `oishii.py`：依每個漢字框的版面位置（大字、部件、記憶法、讀音欄、例詞欄）解析。
- `build_kpack.py`：用 `tools/pipeline` 的 kpack 模組建表與檢查，格式只維護一份。

測試只用自造的短字串：`python -m pytest tools/bookparse/tests`
