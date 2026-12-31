-- One set of tables for both databases: SQLite on your computer and PostgreSQL in Azure. They only disagree about numbers that count up
-- by themselves, so that type is a placeholder. Its two values are in application.yaml and application-postgresql.yaml.

CREATE TABLE profile (
  id         TEXT PRIMARY KEY,
  name       TEXT NOT NULL,
  color      TEXT NOT NULL,
  age_group  TEXT NOT NULL,
  position   INTEGER NOT NULL
);
INSERT INTO profile (id, name, color, age_group, position) VALUES ('everybody', 'Alle zusammen', 'NIGHT', 'SMALL_KID', 0);

CREATE TABLE talk (
  id         TEXT PRIMARY KEY,
  profile_id TEXT NOT NULL REFERENCES profile(id) ON DELETE CASCADE,
  title      TEXT NOT NULL,
  summary    TEXT NOT NULL DEFAULT '',
  shape_id   TEXT,
  created_at TIMESTAMP WITH TIME ZONE NOT NULL,
  updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX talk_by_profile ON talk(profile_id, updated_at DESC);

CREATE TABLE picture (
  id         TEXT PRIMARY KEY,
  talk_id    TEXT NOT NULL REFERENCES talk(id) ON DELETE CASCADE,
  kind       TEXT NOT NULL CHECK (kind IN ('PAINTED', 'PHOTO')),
  title      TEXT NOT NULL,
  created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX picture_by_talk ON picture(talk_id);

-- Apart from the picture, so that a list of pictures does not load all of their files.
CREATE TABLE picture_file (
  picture_id TEXT PRIMARY KEY REFERENCES picture(id) ON DELETE CASCADE,
  content    BYTEA NOT NULL
);

CREATE TABLE message (
  id         ${counter},
  talk_id    TEXT NOT NULL REFERENCES talk(id) ON DELETE CASCADE,
  speaker    TEXT NOT NULL CHECK (speaker IN ('PERSON', 'ASSISTANT')),
  text       TEXT NOT NULL,
  picture_id TEXT REFERENCES picture(id) ON DELETE SET NULL,
  created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX message_by_talk ON message(talk_id, id);

CREATE TABLE parent_note (
  id         ${counter},
  profile_id TEXT NOT NULL REFERENCES profile(id) ON DELETE CASCADE,
  concern    TEXT NOT NULL,
  detail     TEXT NOT NULL,
  created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE setting (
  name  TEXT PRIMARY KEY,
  value TEXT NOT NULL
);

-- What the paid services have cost, one row for each day and purpose. The day is the one on the kitchen clock, for example 2026-12-24.
CREATE TABLE daily_expense (
  day      TEXT NOT NULL,
  purpose  TEXT NOT NULL,
  cents    DOUBLE PRECISION NOT NULL,
  PRIMARY KEY (day, purpose)
);

-- Sculptures that were made for this family. The others come with the app.
CREATE TABLE learned_shape (
  id      TEXT PRIMARY KEY,
  look    TEXT NOT NULL,
  picture BYTEA NOT NULL
);
