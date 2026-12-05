-- Sentences and facts are indexed even when the embedding model is unavailable (facts and keyword search still work);
-- missing vectors are filled in later.
ALTER TABLE regulation_sentence ALTER COLUMN embedding DROP NOT NULL;
