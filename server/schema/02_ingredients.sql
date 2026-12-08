-- EU inventory of cosmetic ingredients (CosIng, European Commission).
-- Filled by: npm run db:import-cosing   (reads data/cosing-inventory.csv)

-- One row per ingredient, e.g. GLYCERIN, NIACINAMIDE, PHENOXYETHANOL
CREATE TABLE IF NOT EXISTS ingredients (
  cosing_ref   INTEGER PRIMARY KEY,   -- the ingredient's number in CosIng
  inci_name    TEXT NOT NULL,         -- the name printed on product labels
  inn_name     TEXT,                  -- international medicine name, if any
  ph_eur_name  TEXT,                  -- European Pharmacopoeia name, if any
  cas_no       TEXT,                  -- chemical identifiers (can be several)
  ec_no        TEXT,
  description  TEXT,                  -- chemical name or a short description
  restriction  TEXT,                  -- EU annex entries, e.g. 'V/29' (allowed preservative no. 29)
  updated_on   DATE
);

-- Search by label name without caring about upper/lower case
CREATE INDEX IF NOT EXISTS ingredients_inci_upper ON ingredients (UPPER(inci_name));

-- The roles an ingredient can have, e.g. HUMECTANT, PRESERVATIVE, UV FILTER
CREATE TABLE IF NOT EXISTS ingredient_functions (
  name TEXT PRIMARY KEY
);

-- Which ingredient has which roles (many-to-many)
CREATE TABLE IF NOT EXISTS ingredient_has_function (
  cosing_ref    INTEGER REFERENCES ingredients (cosing_ref) ON DELETE CASCADE,
  function_name TEXT REFERENCES ingredient_functions (name),
  PRIMARY KEY (cosing_ref, function_name)
);