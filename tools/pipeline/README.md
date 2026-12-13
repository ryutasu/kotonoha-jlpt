# 公開內容包資料管線

把公開授權的資料轉成 [內容包 `.kpack`](../../docs/content-pack.md)。只用 Python 3.12 標準函式庫，不需安裝套件。

```bash
cd tools/pipeline
python -m unittest discover -s tests          # 測試
python -m kpack build --out dist              # 下載 sources.toml 固定版本的來源並建置
python -m kpack validate dist/kotonoha-public.kpack   # 驗證任何 .kpack（公開或個人包）
```

產出（`dist/`，不進 git）：

| 檔案 | 說明 |
|---|---|
| `kotonoha-public.kpack` | 內容包（SQLite） |
| `pack-manifest.json` | 版本、sha256、筆數，給 APP 檢查更新 |
| `LICENSES.md` | 各來源授權與署名 |
| `report.md` | 自動檢查與抽樣驗證報告 |

## 發佈

`.github/workflows/content-pack.yml`：PR 上只建置與測試（產物在 Actions artifact）；合併到 `main` 後，若 `sources.toml` 的 `[pack].version` 還沒有對應 Release 就發佈：

- 版本化：`pack-vX.Y.Z`（MAJOR＝schema_version；MINOR＝新增內容或來源；PATCH＝修正），Release 說明＝[CHANGELOG.md](CHANGELOG.md) 該版一節＋內容筆數、下載方式、授權（`build.release_notes`）；驗證報告只當附件 `report.md`
- 版本號沒變的 push 只建置驗證，不發佈
- 固定網址（APP 用，永遠等於最新版）：`https://github.com/ryutasu/kotonoha-jlpt/releases/download/pack-latest/kotonoha-public.kpack`

更新來源或修正資料：改 `sources.toml`（含 `[pack].version`）並在 CHANGELOG.md 加一節，開 PR，看 CI 報告沒問題再合併。KANJIDIC2 由 EDRDG 每日更新、沒有固定版本，管線把它的 `database_version` 寫進 `source.version`。

## 個人內容包

個人包（市售書、真題）用同一個模組寫，不經過 GitHub：

```python
from kpack import pack
with pack.create("my.kpack", pack_id="personal-books", pack_version="1.0.0", kind="personal",
                 title="我的書庫", sources=[dict(source_id="book-x", title="…", author="…", url=None, version=None,
                 license="proprietary", license_url=None, attribution="個人使用", redistributable=0)]) as db:
    pack.insert(db, "vocab", rows)
```

完成後跑 `python -m kpack validate my.kpack`。

## 音檔包

1. Actions → `audio-build` → Run workflow：10 個 job 分別合成單字與各級例句（VOICEVOX:四国めたん），逾時中斷的 job 重跑時從快取續跑；`assemble` 產出 artifact `audio-packs` 與每包報告。
2. 報告中「缺 0 段」且驗證通過後，Actions → `audio-publish` → 填入該次 `audio-build` 的執行 ID → Run workflow，建立 Release `audio-v<[audio].version>`，並更新滾動標籤 `audio-latest`（APP 內下載用）。版本已發佈時只更新 `audio-latest`。

## 繁中用語修正

- `fixes/zh_tw.tsv`：人工確認過的台灣用語修正（指定列、原文片段→改為）。原文片段在來源更新後對不上時建置會失敗，避免誤改。
- `fixes/mainland_terms.txt`：大陸用語檢查清單，命中次數列在驗證報告，確認後寫進修正表。

## 不收錄

- Anki 牌組的單字音檔（NHK）與例句音檔（VOICEPEAK）：授權未確認，APP 用手機 TTS。
- 簡體中文欄位。
