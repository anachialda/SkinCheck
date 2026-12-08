-- SkinCheck knowledge base: the same concepts as the ontology (ontology/schema.ttl), as tables.
-- Filled by: npm run db:import-knowledge   (reads app/src/main/assets/ingredients.json + the CosIng tables)

-- Dry, oily, combination, normal, sensitive (ontology class SkinType)
CREATE TABLE IF NOT EXISTS skin_types (
  code  TEXT PRIMARY KEY,
  label TEXT NOT NULL
);

-- Where a rule comes from, e.g. the EU regulation or a dermatology source (class Source)
CREATE TABLE IF NOT EXISTS knowledge_sources (
  code     TEXT PRIMARY KEY,
  citation TEXT NOT NULL
);

-- The annexes of Regulation (EC) 1223/2009 (class Annex), e.g. II = prohibited
CREATE TABLE IF NOT EXISTS eu_annexes (
  code    TEXT PRIMARY KEY,
  meaning TEXT NOT NULL
);

-- Which annex an ingredient is listed in (property listedInAnnex), read from ingredients.restriction
CREATE TABLE IF NOT EXISTS ingredient_annexes (
  cosing_ref INTEGER REFERENCES ingredients (cosing_ref) ON DELETE CASCADE,
  annex_code TEXT REFERENCES eu_annexes (code),
  entry      TEXT NOT NULL,           -- the entry number inside the annex, e.g. '29'
  PRIMARY KEY (cosing_ref, annex_code, entry)
);

-- Our 52 groups with skin advice, e.g. 'Parabens', 'Ceramides' (class IngredientGroup)
CREATE TABLE IF NOT EXISTS ingredient_groups (
  id          SERIAL PRIMARY KEY,
  name        TEXT NOT NULL UNIQUE,
  role        TEXT,
  why         TEXT,
  source_code TEXT REFERENCES knowledge_sources (code)   -- property basedOn
);

-- Which label names belong to a group (property memberOf); cosing_ref is empty if CosIng does not list it
CREATE TABLE IF NOT EXISTS ingredient_group_members (
  group_id   INTEGER REFERENCES ingredient_groups (id) ON DELETE CASCADE,
  alias      TEXT NOT NULL,
  cosing_ref INTEGER REFERENCES ingredients (cosing_ref),
  PRIMARY KEY (group_id, alias)
);

-- How a group affects each skin type (properties goodFor / cautionFor / avoidFor)
CREATE TABLE IF NOT EXISTS group_skin_effects (
  group_id  INTEGER REFERENCES ingredient_groups (id) ON DELETE CASCADE,
  skin_type TEXT REFERENCES skin_types (code),
  effect    TEXT NOT NULL CHECK (effect IN ('good', 'caution', 'avoid')),
  PRIMARY KEY (group_id, skin_type)
);