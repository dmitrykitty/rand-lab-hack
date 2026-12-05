CREATE EXTENSION IF NOT EXISTS vector;

-- One sentence of a client's regulation: where it is in the document and its embedding (bge-m3, 1024 dimensions).
CREATE TABLE regulation_sentence (
    id          serial PRIMARY KEY,
    client_id   integer      NOT NULL REFERENCES klienci ON DELETE CASCADE,
    paragraph   text         NOT NULL,  -- e.g. "§ 3. Reklamacje"
    point       integer      NOT NULL,  -- number of the point inside the paragraph (0 = text outside points)
    char_offset integer      NOT NULL,  -- 1-based position of the sentence in klienci.regulamin
    content     text         NOT NULL,
    embedding   vector(1024) NOT NULL
);
CREATE INDEX regulation_sentence_client_idx ON regulation_sentence (client_id);
CREATE INDEX regulation_sentence_content_idx ON regulation_sentence (md5(content));

-- Numeric contract parameters found in regulations, one row per occurrence (a regulation may state several values).
CREATE TABLE contract_fact (
    id          serial  PRIMARY KEY,
    client_id   integer NOT NULL REFERENCES klienci ON DELETE CASCADE,
    parameter   text    NOT NULL,
    value       integer NOT NULL,
    sentence_id integer NOT NULL REFERENCES regulation_sentence ON DELETE CASCADE
);
CREATE INDEX contract_fact_client_idx ON contract_fact (client_id, parameter);

-- Hash of the regulation text that is indexed, so unchanged regulations are not indexed again.
CREATE TABLE regulation_index_state (
    client_id  integer     PRIMARY KEY REFERENCES klienci ON DELETE CASCADE,
    text_hash  char(64)    NOT NULL,
    indexed_at timestamptz NOT NULL
);
