-- docs/content-pack.md §4, schema_version 1, schema_minor 2
CREATE TABLE pack_meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);

CREATE TABLE source (
  source_id TEXT PRIMARY KEY, title TEXT NOT NULL, author TEXT NOT NULL, url TEXT, version TEXT,
  license TEXT NOT NULL, license_url TEXT, attribution TEXT NOT NULL, redistributable INTEGER NOT NULL
);

CREATE TABLE vocab (
  vocab_key TEXT PRIMARY KEY, merge_key TEXT NOT NULL, source_id TEXT NOT NULL, level INTEGER,
  freq_band TEXT, sort_key REAL, headword TEXT NOT NULL, reading TEXT NOT NULL, origin TEXT, pitch TEXT, pos TEXT,
  meaning_zh TEXT, note_ja TEXT, tags TEXT NOT NULL DEFAULT '[]', audio_media_key TEXT
);
CREATE INDEX vocab_merge ON vocab(merge_key);
CREATE INDEX vocab_level ON vocab(level, sort_key);

CREATE TABLE vocab_example (
  vocab_key TEXT NOT NULL, ord INTEGER NOT NULL, kind TEXT NOT NULL, ja TEXT NOT NULL, ruby TEXT NOT NULL,
  zh TEXT, source_id TEXT NOT NULL, audio_media_key TEXT, PRIMARY KEY (vocab_key, ord)
);

CREATE TABLE kanji (
  literal TEXT PRIMARY KEY, source_id TEXT NOT NULL, grade INTEGER, stroke_count INTEGER, freq_rank INTEGER,
  jlpt_old INTEGER, radical INTEGER, on_readings TEXT NOT NULL DEFAULT '[]', kun_readings TEXT NOT NULL DEFAULT '[]',
  nanori TEXT NOT NULL DEFAULT '[]', meanings_en TEXT NOT NULL DEFAULT '[]', meanings_zh TEXT
);

CREATE TABLE kanji_strokes (
  literal TEXT PRIMARY KEY, source_id TEXT NOT NULL, viewbox TEXT NOT NULL, strokes TEXT NOT NULL
);

CREATE TABLE media (media_key TEXT PRIMARY KEY, source_id TEXT NOT NULL, mime TEXT NOT NULL, data BLOB NOT NULL);

CREATE TABLE grammar (
  grammar_key TEXT PRIMARY KEY, merge_key TEXT NOT NULL, source_id TEXT NOT NULL, level INTEGER,
  pattern TEXT NOT NULL, meaning_zh TEXT, connection TEXT, explanation_zh TEXT, note TEXT, sort_key REAL,
  meaning_ja TEXT, forms TEXT, chapter TEXT
);
CREATE INDEX grammar_merge ON grammar(merge_key);

CREATE TABLE grammar_example (
  grammar_key TEXT NOT NULL, ord INTEGER NOT NULL, ja TEXT NOT NULL, ruby TEXT NOT NULL, zh TEXT,
  source_id TEXT NOT NULL, audio_media_key TEXT, PRIMARY KEY (grammar_key, ord)
);

CREATE TABLE passage (
  passage_key TEXT PRIMARY KEY, source_id TEXT NOT NULL, level INTEGER, title TEXT, ruby TEXT NOT NULL,
  zh TEXT, audio_media_key TEXT
);

CREATE TABLE question (
  question_key TEXT PRIMARY KEY, source_id TEXT NOT NULL, level INTEGER, section TEXT NOT NULL, subtype TEXT,
  exam_ref TEXT, passage_key TEXT, ord INTEGER, stem TEXT NOT NULL, choices TEXT NOT NULL, answer INTEGER NOT NULL,
  explanation_zh TEXT, audio_media_key TEXT, explanation_ja TEXT
);

CREATE TABLE confusable (
  group_key TEXT NOT NULL, ord INTEGER NOT NULL, source_id TEXT NOT NULL, item_type TEXT NOT NULL,
  merge_key TEXT NOT NULL, note_zh TEXT, PRIMARY KEY (group_key, ord)
);

CREATE TABLE synonym_note (
  note_key TEXT PRIMARY KEY, source_id TEXT NOT NULL, level INTEGER, title TEXT NOT NULL,
  members TEXT NOT NULL, explanation_zh TEXT, examples TEXT, explanation_ja TEXT
);

-- schema_minor 1
CREATE TABLE kanji_mnemonic (
  literal TEXT NOT NULL, source_id TEXT NOT NULL, level INTEGER, components TEXT NOT NULL DEFAULT '[]',
  mnemonic_ja TEXT, on_readings TEXT NOT NULL DEFAULT '[]', kun_readings TEXT NOT NULL DEFAULT '[]',
  glosses_ja TEXT NOT NULL DEFAULT '[]', family TEXT, sort_key REAL, PRIMARY KEY (literal, source_id)
);

CREATE TABLE kanji_example (
  literal TEXT NOT NULL, source_id TEXT NOT NULL, ord INTEGER NOT NULL, ja TEXT NOT NULL, ruby TEXT NOT NULL,
  reading TEXT, PRIMARY KEY (literal, source_id, ord)
);
