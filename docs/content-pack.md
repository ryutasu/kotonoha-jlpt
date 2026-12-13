# 言の葉 Kotonoha 內容包格式規格（.kpack）v1.4

狀態：schema_version 1、schema_minor 4（2026-12-13）。Android 匯入、公開資料管線、個人內容包腳本三方都依此規格。
變更規則：新增欄位或新表＝小版本（`schema_minor` +1）；改名、刪除、改語意＝大版本（`schema_version` +1）。

**相容規則（APP 必須遵守）**
- `schema_version` 比 APP 支援的大 → **拒絕匯入**，提示「此內容包需要較新版的言の葉，請更新 APP」。
- `schema_version` 相同、`schema_minor` 較大 → 正常匯入，忽略不認得的表與欄位。
- `schema_version` 較小 → APP 若仍支援該版就匯入，否則提示「內容包太舊，請重新產生／下載」。

## 1. 設計原則

1. **單一檔案**：一個內容包＝一個 SQLite 3 資料庫檔，副檔名 `.kpack`。複製到手機、APP「匯入」即可，不需解壓。
2. **按來源分表，不融合授權**：每一列資料只來自一個來源，帶 `source_id`；不同授權的來源放在不同的表（例如漢字字典與筆順分兩表），任何一列都不混合兩個來源的欄位。APP 顯示時可並排呈現，但不寫回合併後的資料。
3. **授權隨資料走**：`source` 表記錄每個來源的授權、署名與是否可再散布。APP 的「關於／授權」頁直接讀這張表。
4. **穩定 ID**：每個項目有包內穩定的鍵，內容包改版時不變，學習進度不會因更新而遺失。
5. **公開包與個人包同格式**：個人包（市售書、真題、個人音檔）用同一格式，只是 `kind=personal`、來源 `redistributable=0`。個人包只存在使用者自己的電腦與手機，永遠不進 GitHub。
6. **只增不改的讀取端**：APP 把 `.kpack` 當唯讀資料庫；學習紀錄存在 APP 自己的資料庫，不寫進內容包。

## 2. 檔案與發佈

| 項目 | 規則 |
|---|---|
| 檔案 | SQLite 3，UTF-8，`PRAGMA user_version = 1`（等於 `schema_version`），`journal_mode=DELETE`，建置後 `VACUUM` |
| 公開包檔名 | `kotonoha-public.kpack` |
| 發佈位置 | GitHub Releases（內容包**不進 git**） |
| 固定下載網址 | `https://github.com/ryutasu/kotonoha-jlpt/releases/download/pack-latest/kotonoha-public.kpack` |
| 更新檢查 | 同目錄 `pack-manifest.json`（見 §6） |
| 版本化標籤 | `pack-vX.Y.Z`（語意化版本，見下），發佈後不再改動；`pack-latest` 是滾動標籤，內容永遠等於最新的 `pack-vX.Y.Z` |

不用 `releases/latest`：之後 APK 也發在同一倉庫的 Releases，latest 會被 APK 搶走。

**版本號**：`pack_version` 用語意化版本 `MAJOR.MINOR.PATCH`。MAJOR＝`schema_version`；MINOR＝新增內容或來源；PATCH＝修正。公開包的版本號寫在 `tools/pipeline/sources.toml` 的 `[pack].version`，CI 只在該版本還沒有 Release 時發佈，變更摘要取自 `tools/pipeline/CHANGELOG.md`。音檔包用同一規則，版本寫在 `[audio].version`，標籤為 `audio-vX.Y.Z`（格式見 §4.7.1）。

## 3. 文字標記

所有文字欄位只允許下列標記，其餘 HTML 一律在建置時移除：

- **振假名**：`{漢字|かな}`，例：`{妹|いもうと}は{高校|こうこう}に{通|かよ}っています`。
- **高亮（例句中的目標詞）**：`<b>…</b>`，可包住振假名，例：`<b>{高校|こうこう}</b>`。
- **底線（考題標的）**：`<u>…</u>`，只允許用在 `question.stem` 與 `passage.ruby`。
- 純文字欄位（如 `ja`）不含任何標記；`ruby` 欄位去掉標記後必須等於對應的純文字欄位（管線會驗證）。

## 4. 資料表

型別說明：`JSON` 欄位是 TEXT，內容為 JSON 陣列；`?` 表示可為 NULL。

### 4.1 `pack_meta`（必有）

`key TEXT PRIMARY KEY, value TEXT NOT NULL`

| key | 說明 | 例 |
|---|---|---|
| `format` | 固定 `kotonoha-pack` | |
| `schema_version` | 大版本，整數 | `1` |
| `schema_minor` | 小版本，整數 | `1` |
| `pack_id` | 包的全域 ID，`[a-z0-9-]+` | `kotonoha-public`、`personal-books` |
| `pack_version` | 語意化版本，MAJOR 必須等於 `schema_version` | `1.0.0` |
| `kind` | `public` 或 `personal` | |
| `title` | 顯示名稱（繁中） | `言の葉 公開內容包` |
| `created_at` | ISO 8601 UTC | |
| `generator` | 產生工具與版本 | `kotonoha-pipeline 1.0` |
| `build` | 選填：建置識別（日期＋git sha） | `20261212-ab12cd3` |

### 4.2 `source`（必有）

| 欄位 | 型別 | 說明 |
|---|---|---|
| `source_id` | TEXT PK | 例 `eggrolls-jlpt10k`、`kanjidic2`、`kanjivg` |
| `title` | TEXT | 來源名稱 |
| `author` | TEXT | 作者／權利人 |
| `url` | TEXT? | 來源網址 |
| `version` | TEXT? | 來源版本（commit、tag、檔案日期） |
| `license` | TEXT | SPDX 代碼，例 `CC-BY-NC-4.0`、`CC-BY-SA-4.0`、`CC-BY-SA-3.0`；個人包用 `proprietary` |
| `license_url` | TEXT? | |
| `attribution` | TEXT | APP 授權頁要顯示的署名文字（含是否修改） |
| `redistributable` | INTEGER | 1＝可再散布；0＝僅個人使用，APP 不得匯出或分享 |

### 4.3 `vocab` 單字

| 欄位 | 型別 | 說明 |
|---|---|---|
| `vocab_key` | TEXT PK | 包內穩定 ID（公開包＝Anki NoteID） |
| `merge_key` | TEXT NOT NULL | 跨包合併鍵＝NFKC 正規化後的 `表記\|讀音`；**學習進度綁這個鍵**；不唯一，見 §4.3.1 |
| `source_id` | TEXT NOT NULL | |
| `level` | INTEGER? | JLPT 級數 5..1（5＝N5）；不明為 NULL |
| `freq_band` | TEXT? | 真題出現頻率 `high`/`mid`/`low`（公開包只有 N3 以上有） |
| `sort_key` | REAL? | 同級內建議學習順序（小者先） |
| `headword` | TEXT | 表記（純文字，可能是假名） |
| `reading` | TEXT | 讀音（平假名或片假名） |
| `origin` | TEXT? | 外來語語源，例 `camera`、`(フ) kilomètre` |
| `pitch` | TEXT? | 音調核位置，逗號分隔整數，例 `0` 或 `0,3` |
| `pos` | TEXT? | 詞性（日文原文，例 `名・他動3`） |
| `meaning_zh` | TEXT? | 繁體中文釋義，義項以全形分號「；」分隔；來源沒有中文時為 NULL（不要用空字串）（minor 1 起可為 NULL） |
| `note_ja` | TEXT? | 日文補充（漢字表記、語源、用法） |
| `tags` | JSON | 例 `["カタカナ語","オノマトペ"]` |
| `audio_media_key` | TEXT? | 指向 `media`；公開包一律 NULL（APP 用 TTS） |

索引：`merge_key`、`(level, sort_key)`。

#### 4.3.1 同表記同讀音、不同詞義

`merge_key` 代表「詞形」而不是「詞義」，同一個包內可以有多列共用一個 `merge_key`（公開包 v1 有 12 組，例如 `本|ほん`＝書本（N5）與接頭語「本…」（N2）、`まく|まく`＝播種／撒、`ホーム|ホーム`＝home／platform）。規則：

1. 內容包**不**為了唯一而改寫 `merge_key`（不加 `#2` 之類的後綴），因為別的包無法對齊這種編號。
2. APP 把同一 `merge_key` 的所有列（不論來自哪個包）顯示成**一張卡、多個義項**，義項依來源分區、同來源內依 `sort_key` 排序。
3. 學習進度以 `merge_key` 為單位，這張卡的級數取這些列中最低的級（`level` 數字最大者，例如 N5）。
4. 若日後需要義項層級的進度，再以小版本新增 `sense_key` 欄位，不影響既有進度。

### 4.4 `vocab_example` 例句與關聯詞

| 欄位 | 型別 | 說明 |
|---|---|---|
| `vocab_key` | TEXT | FK → vocab |
| `ord` | INTEGER | 1 起算的順序 |
| `kind` | TEXT | `example` 例句、`related` 關聯詞、`antonym` 反義詞 |
| `ja` | TEXT | 純文字日文 |
| `ruby` | TEXT | 帶 §3 標記的日文 |
| `zh` | TEXT? | 繁中翻譯 |
| `source_id` | TEXT | |
| `audio_media_key` | TEXT? | |

PK `(vocab_key, ord)`。

### 4.5 `kanji` 漢字字典（KANJIDIC2）

| 欄位 | 型別 | 說明 |
|---|---|---|
| `literal` | TEXT PK | 漢字本身（也是跨包合併鍵） |
| `source_id` | TEXT | |
| `grade` | INTEGER? | 日本學年（1–6 教育漢字，8 常用，9/10 人名用） |
| `stroke_count` | INTEGER? | |
| `freq_rank` | INTEGER? | 報紙用字頻率排名（1–2500） |
| `jlpt_old` | INTEGER? | 舊制 JLPT 1–4 級（KANJIDIC2 原值；新制 N 級由 APP 依單字表推算，見 §7） |
| `radical` | INTEGER? | 康熙部首號 |
| `on_readings` | JSON | 音讀（片假名） |
| `kun_readings` | JSON | 訓讀（平假名，`.` 分隔送假名） |
| `nanori` | JSON | 名乘 |
| `meanings_en` | JSON | 英文字義（KANJIDIC2 原文） |
| `meanings_zh` | JSON? | 繁體中文字義，1–4 個義項（minor 4；公開包由言の葉依英文字義撰寫，見 `tools/pipeline/translations/kanji_zh.tsv`；NULL＝尚未翻譯，APP 顯示英文字義） |

### 4.6 `kanji_strokes` 筆順（KanjiVG）

| 欄位 | 型別 | 說明 |
|---|---|---|
| `literal` | TEXT PK | 漢字或假名 |
| `source_id` | TEXT | |
| `viewbox` | TEXT | 固定 `0 0 109 109` |
| `strokes` | JSON | 依筆順：`[{"d":"M52.73,9.5c…","type":"㇑a"}, …]`，`d` 是 SVG path |

APP 可直接用 Android `PathParser` 繪出並做筆順動畫。

### 4.7 `media` 多媒體（個人包用；公開包 v1 為空表）

`media_key TEXT PK, source_id TEXT, mime TEXT, data BLOB`。音檔建議 `audio/mpeg` 或 `audio/ogg`。

#### 4.7.1 音檔包

音檔包是只放 `media` 的 .kpack（`kind=public`），和公開包分開下載：

| 檔名 | 內容 |
|---|---|
| `kotonoha-audio-words.kpack` | 全部單字（N5–N1） |
| `kotonoha-audio-examples-n5.kpack` … `-n1.kpack` | 各級例句（`vocab_example.kind='example'`） |

- 音訊：Ogg Opus 單聲道 24 kbps，`mime='audio/ogg'`；聲音為 VOICEVOX:四国めたん，APP 須在授權頁顯示署名「VOICEVOX:四国めたん」。
- `media_key` 直接指向公開包的資料列：`vocab:<vocab_key>`、`vocab_example:<vocab_key>#<ord>`。公開包的 `audio_media_key` 維持 NULL，APP 依這個規則到已安裝的音檔包找，找不到就用 TTS。
- `pack_meta.base_pack_version`：朗讀所依據的公開包版本。公開包更新後，只有文字改了的段落需要重新生成。
- 發佈：Actions 的 `audio-build` 生成並組裝音檔包（成品為 artifact `audio-packs`），再以該次執行 ID 手動執行 `audio-publish`。任一包缺段時不發佈；`audio-vX.Y.Z` 已存在時不重發。Release 附件為各音檔包、各包的 `-LICENSES.md` 與 `audio-manifest.json`（版本、對應公開包版本，以及每個檔案的段數、大小與 SHA-256）。滾動標籤 `audio-latest` 永遠等於最新的 `audio-vX.Y.Z`（只往前、不回退），APP 從固定網址 `https://github.com/ryutasu/kotonoha-jlpt/releases/download/audio-latest/audio-manifest.json` 取得清單，再以 `…/audio-latest/<file>` 下載各包並用 SHA-256 檢查。

### 4.8 預留表（v1 先定案，公開包 v1 為空表；個人包、之後的文法與模考使用）

書庫整理師的中間結構確定後，若需調整會在這一節以小版本更新。

**`grammar`**：`grammar_key TEXT PK, merge_key TEXT（句型正規化，見 §4.8.1）, source_id, level INTEGER?, pattern TEXT（句型，可含 §3 標記）, meaning_zh TEXT?, connection TEXT?（接續）, explanation_zh TEXT?, note TEXT?, sort_key REAL?`；minor 1 新增 `meaning_ja TEXT?`（日文意思）、`forms JSON?`（變化形，例 `["ばかりだ","ばかりの"]`）、`chapter TEXT?`（所屬章節名），`meaning_zh` 改為可 NULL。

**`grammar_example`**：`grammar_key, ord, ja, ruby, zh, source_id, audio_media_key?`，PK `(grammar_key, ord)`。

#### 4.8.1 文法的 `merge_key`（minor 3）

文法的學習進度以 `merge_key` 為單位，公開包與個人包要能對齊，所以所有包都用同一個函式產生：`tools/pipeline/kpack/markup.py` 的 `grammar_merge_key(pattern)`，回傳 `(merge_key, 其他寫法)`。步驟依序為：

1. NFKC 正規化（全形括號、斜線、波浪號 `～` 會變成 `()`、`/`、`~`）。
2. 括號連同內容一起去掉。
3. 以 `/` 拆成多個寫法；每個寫法去掉所有空白，`~` 統一成 `〜`（U+301C），再去掉開頭與結尾的 `〜`（句中的保留）。
4. 第一個寫法當 `merge_key`，其餘依序放 `forms`（去重）。

括號裡若是替換寫法（例「〜ないでは（ずには）おかない」），或斜線前後共用前綴（例「お / ご〜願う」），由各來源的解析程式先展開，函式不推導。

| 句型 | `merge_key` | `forms` |
|---|---|---|
| `〜ことにしている` 與 `～ことにしている` | `ことにしている` | |
| `～ことになる（～ことにはならない）` | `ことになる` | |
| `〜(よ)うが〜まいが` | `うが〜まいが` | |
| `〜たら最後 / 〜が最後` | `たら最後` | `["が最後"]` |
| `〜くらい / 〜ぐらい（extent）` | `くらい` | `["ぐらい"]` |

**同形不同義**：同一個來源裡有多條句型正規化後相同時（例「〜に（時間）」與「〜に（目的地）」都得到 `に`），每一條的 `merge_key` 都加上義項後綴 `<正規化鍵>#<代號>`，代號用來源的穩定 id，不隨翻譯改動（例 OpenJLPT 的 `に#ni-time`、`に#ni-destination`）；只有一條時不加後綴。文法的義項各自成卡，不套用 §4.3.1 的一卡多義項，因為一張卡涵蓋多個用法無法評分。是否撞鍵以來源的全部條目計算（包含尚未翻譯、沒放進內容包的條目），所以後綴不會因為分批加入而改變；上游新增同形條目時，原本沒有後綴的條目會多出後綴，屬於來源版本更新，在該版變更摘要註明。個人包的同形句型不會與帶後綴的公開條目合併。minor 3 起，驗證會檢查 `grammar.merge_key` 已經是正規化後的結果；minor 2 以前的文法 `merge_key` 是「NFKC 句型」，公開包在 minor 3 之前沒有文法資料。

**`passage`**（讀解／聽力的文章或腳本）：`passage_key TEXT PK, source_id, level INTEGER?, title TEXT?, ruby TEXT（§3 標記）, zh TEXT?, audio_media_key?`

**`confusable`**（易混淆字詞組）：`group_key TEXT, ord INTEGER, source_id, item_type TEXT（vocab/kanji/grammar）, merge_key TEXT（指向該類項目的 merge_key 或 literal）, note_zh TEXT?（這一項與其他項的差別）`，PK `(group_key, ord)`。一組＝一個 `group_key` 下的多列。

**`synonym_note`**（近義詞辨析）：`note_key TEXT PK, source_id, level INTEGER?, title TEXT（例「〜ばかり／〜だけ」）, members JSON（成員 merge_key 陣列）, explanation_zh TEXT（§3 標記）, examples JSON?（`[{"ja","ruby","zh"}]`）`；minor 2 新增 `explanation_ja TEXT?`（日文解說，§3 標記），`explanation_zh` 改為可 NULL（兩者至少有一個）。來源沒給讀音的成員寫成 `表記|`（讀音留空），APP 以表記比對。

**`question`** 題目：

| 欄位 | 型別 | 說明 |
|---|---|---|
| `question_key` | TEXT PK | |
| `source_id` | TEXT | |
| `level` | INTEGER? | 5..1 |
| `section` | TEXT | `vocab` 文字語彙、`grammar` 文法、`reading` 讀解、`listening` 聽解 |
| `subtype` | TEXT? | 題型，日文原名，例 `漢字読み`、`言い換え類義`、`文の組み立て` |
| `exam_ref` | TEXT? | 出處，例 `2019-07` 或書名頁碼 |
| `passage_key` | TEXT? | FK → passage |
| `ord` | INTEGER? | 在同一文章／大題中的順序 |
| `stem` | TEXT | 題幹（§3 標記，底線部分用 `<u>…</u>`） |
| `choices` | JSON | 選項字串陣列 |
| `answer` | INTEGER | 正解在 `choices` 的索引，0 起算 |
| `explanation_zh` | TEXT? | 繁中解說 |
| `audio_media_key` | TEXT? | |
| `explanation_ja` | TEXT? | 日文解說（minor 1） |

`question_key` 必須跨重建穩定：APP 以 `(pack_id, question_key)` 記錄作答，同一題在重新產生內容包後若換了 key，使用者的作答紀錄就對不上。產生工具改版時不可改動既有題目的 key 規則；`passage_key` 同理。

### 4.9 漢字記憶法（minor 1，個人包用）

**`kanji_mnemonic`**：一個來源對一個漢字的記憶法與讀音整理。PK `(literal, source_id)`。

| 欄位 | 型別 | 說明 |
|---|---|---|
| `literal` | TEXT | 漢字（與 `kanji.literal` 對應，跨包合併鍵） |
| `source_id` | TEXT | |
| `level` | INTEGER? | 5..1 |
| `components` | JSON | 構成部件，例 `["宀","子"]` |
| `mnemonic_ja` | TEXT? | 日文記憶口訣 |
| `on_readings` | JSON | 該書列出的音讀 |
| `kun_readings` | JSON | 該書列出的訓讀 |
| `glosses_ja` | JSON | 日文字義 |
| `family` | TEXT? | 同族字分組名（例：同一聲符） |
| `sort_key` | REAL? | 書中順序 |

**`kanji_example`**：記憶法附帶的例詞。PK `(literal, source_id, ord)`。欄位：`literal`, `source_id`, `ord INTEGER`, `ja TEXT`（純文字）, `ruby TEXT`（§3 標記，去標記後等於 `ja`）, `reading TEXT?`（整詞讀音）。

## 5. 驗證規則（`python -m kpack validate <檔案>`）

建置與匯入前都要通過：

1. `pack_meta` 必要 key 齊全，`format=kotonoha-pack`，`schema_version` 與 `PRAGMA user_version` 相符，`pack_version` 是語意化版本且 MAJOR＝`schema_version`。
2. 每個內容表的 `source_id` 都存在於 `source`。
3. `kind=public` 的包，所有來源 `redistributable=1`。
4. JSON 欄位都能解析為陣列。
5. `ruby` 去標記後等於 `ja`；文字欄位不含 §3 以外的標記。
6. `level` 在 1..5 或 NULL；`question.answer` 是 `choices` 的有效索引。
7. 外鍵（`vocab_example.vocab_key` 等）都指得到。
8. minor 3 起：`grammar.merge_key` 已依 §4.8.1 正規化。

## 6. `pack-manifest.json`（Release 附檔，給 APP 檢查更新）

```json
{
  "format": "kotonoha-pack",
  "schema_version": 1,
  "schema_minor": 1,
  "pack_id": "kotonoha-public",
  "pack_version": "1.0.0",
  "build": "20261212-ab12cd3",
  "file": "kotonoha-public.kpack",
  "size": 31457280,
  "sha256": "…",
  "counts": {"vocab": 10654, "vocab_example": 15000, "kanji": 13108, "kanji_strokes": 6703},
  "sources": [{"source_id": "eggrolls-jlpt10k", "license": "CC-BY-NC-4.0"}]
}
```

APP 流程：讀 manifest → `schema_version` 不支援就停止並提示更新 → `pack_version` 依語意化版本比較，比本機新才下載 → 驗 `sha256` → 驗證 §5 → 原子替換舊檔。

## 7. 給 APP 的使用建議（非格式要求）

- 學習進度鍵：`(item_type, merge_key)`，`item_type` 為 `vocab`／`kanji`／`grammar`；題目用 `(pack_id, question_key)`。
- 多包同 `merge_key`：以公開包為主卡，其他包的釋義與例句以「也收錄於：〈包名〉」附在下方，依來源分區顯示，不合併文字。
- 漢字新制 N 級：`SELECT MIN` 包含該漢字的單字之 `level`（取最高級數＝最早出現的級），由 APP 端查詢，不寫入內容包，避免混合來源。
- 授權頁：列出所有已匯入包的 `source.attribution` 與 `license`。

## 8. 公開包 v1 內容與來源

| source_id | 來源 | 授權 | 進入的表 |
|---|---|---|---|
| `eggrolls-jlpt10k` | [5mdld/anki-jlpt-decks](https://github.com/5mdld/anki-jlpt-decks)（egg rolls JLPT N1–N5 一万词）`deck-source/notes.csv` 的繁中欄位 | CC BY-NC 4.0 | vocab、vocab_example |
| `kanjidic2` | [KANJIDIC2](https://www.edrdg.org/wiki/index.php/KANJIDIC_Project)，EDRDG；繁中字義由言の葉撰寫 | CC BY-SA 4.0 | kanji |
| `kanjivg` | [KanjiVG](https://kanjivg.tagaini.net/)，Ulrich Apel | CC BY-SA 3.0 | kanji_strokes |
| `openjlpt-grammar` | [evanclan/OpenJLPT](https://github.com/evanclan/OpenJLPT) `data/json/grammar/`（上游說明：解說與例句皆為專案自行撰寫）；繁中由言の葉翻譯（`tools/pipeline/translations/grammar_zh.tsv`）；分級依常見教材共識，非官方 | CC BY-SA 4.0 | grammar、grammar_example |

不收：Anki 牌組的單字音檔（NHK）與例句音檔（VOICEPEAK）——授權未確認；簡體中文欄位（介面為繁中）。
各來源各自完整保留於不同表中，整個內容包屬於「彙編（Collection）」而非改作；BY-SA 部分的改作（格式轉換）仍以原授權釋出，BY-NC 部分僅供非商業使用。
