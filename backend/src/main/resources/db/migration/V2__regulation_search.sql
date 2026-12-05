-- Fuzzy matching of client names in questions ("Hydronetu" -> "Hydronet s.c.").
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Keyword half of the hybrid search (exact words and numbers).
CREATE INDEX regulation_sentence_text_idx ON regulation_sentence USING gin (to_tsvector('simple', content));
