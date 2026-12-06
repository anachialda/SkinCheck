-- SkinCheck server database (PostgreSQL): what all users share.
-- "IF NOT EXISTS" makes it safe to run again.

-- Accounts (the password is stored only as a bcrypt hash, never as text)
CREATE TABLE IF NOT EXISTS users (
  id            SERIAL PRIMARY KEY,
  username      TEXT NOT NULL UNIQUE CHECK (length(username) BETWEEN 3 AND 30),
  email         TEXT NOT NULL UNIQUE,
  password_hash TEXT NOT NULL,
  skin_type     TEXT,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- One row per pair of people. The smaller id is always user_a,
-- so "Ina-Ana" and "Ana-Ina" are the same row and cannot be doubled.
CREATE TABLE IF NOT EXISTS friendships (
  user_a       INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  user_b       INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  requested_by INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  accepted     BOOLEAN NOT NULL DEFAULT FALSE,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_a, user_b),
  CHECK (user_a < user_b),
  CHECK (requested_by IN (user_a, user_b))
);

-- Chat messages; product_key is set when a product is sent in the chat
CREATE TABLE IF NOT EXISTS messages (
  id          SERIAL PRIMARY KEY,
  sender_id   INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  receiver_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  body        TEXT NOT NULL CHECK (length(body) BETWEEN 1 AND 1000),
  product_key TEXT,
  sent_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Reviews; product_key = the barcode, or else search_text (the same on every phone)
CREATE TABLE IF NOT EXISTS reviews (
  user_id     INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  product_key TEXT NOT NULL,
  rating      SMALLINT NOT NULL CHECK (rating BETWEEN 1 AND 5),
  usage       TEXT NOT NULL CHECK (usage IN ('using', 'used')),
  body        TEXT CHECK (length(body) <= 1000),
  updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, product_key)
);