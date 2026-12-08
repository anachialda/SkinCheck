// The EU ingredient inventory (CosIng): what an ingredient does and whether the EU regulates it.
// Public reference data, so no login is needed.
const express = require('express');
const db = require('../db');

const router = express.Router();

// What each annex of Regulation (EC) 1223/2009 means
const ANNEXES = {
  II: 'prohibited substances (the ingredient itself or a substance it may contain)',
  III: 'allowed only with restrictions',
  IV: 'allowed colorant',
  V: 'allowed preservative',
  VI: 'allowed UV filter',
};

const SELECT_INGREDIENT = `
  SELECT i.*, COALESCE(array_agg(f.function_name ORDER BY f.function_name)
                       FILTER (WHERE f.function_name IS NOT NULL), '{}') AS functions
  FROM ingredients i
  LEFT JOIN ingredient_has_function f ON f.cosing_ref = i.cosing_ref`;

// "III/98, V/3" -> [{ annex: 'III', entry: '98', meaning: ... }, { annex: 'V', ... }]
function readAnnexes(restriction) {
  return String(restriction || '')
    .split(',')
    .map((part) => /^(II|III|IV|V|VI)\/(\S+)$/.exec(part.trim()))
    .filter(Boolean)
    .map((m) => ({ annex: m[1], entry: m[2], meaning: ANNEXES[m[1]] }));
}

// What the app gets back about one ingredient
function publicIngredient(row) {
  return {
    cosingRef: row.cosing_ref,
    inci: row.inci_name,
    inn: row.inn_name,
    cas: row.cas_no,
    ec: row.ec_no,
    description: row.description,
    functions: row.functions,
    restriction: row.restriction,
    annexes: readAnnexes(row.restriction),
  };
}

// US labels use English names where the EU list uses the INCI one
const ALIASES = { WATER: 'AQUA', FRAGRANCE: 'PARFUM' };

// Labels write names in many ways: "Water/Aqua/Eau", "Water\Aqua", "Aqua (Water)",
// "Olive Oil*", "Octisalate 5%". We try the name as written, then cleaned versions of it.
function candidates(name) {
  const spaces = (text) => text.replace(/\s+/g, ' ').trim();
  const upper = spaces(String(name || '').toUpperCase());
  const cleaned = spaces(upper.replace(/\d+(\.\d+)?\s*%/g, ' ').replace(/[*†‡™®]/g, ' ').replace(/\.$/, ''));
  const noBrackets = spaces(cleaned.replace(/\(.*?\)/g, ' '));
  const bracketed = (cleaned.match(/\((.*?)\)/g) || []).map((b) => spaces(b.slice(1, -1)));
  const parts = noBrackets.split(/[/\\]/).map(spaces);
  const all = [upper, cleaned, noBrackets, ...bracketed, ...parts];
  const withAliases = all.flatMap((p) => (ALIASES[p] ? [p, ALIASES[p]] : [p]));
  return [...new Set(withAliases.filter(Boolean))];
}

// Finds many label names at once. Answer: { "Glycerin": {...}, "Unknown thing": null }
async function findMany(names) {
  const tries = names.map((name) => ({ name, keys: candidates(name) }));
  const allKeys = [...new Set(tries.flatMap((t) => t.keys))];
  const result = await db.query(
    `${SELECT_INGREDIENT}
     WHERE UPPER(i.inci_name) = ANY($1) OR UPPER(i.inn_name) = ANY($1) OR UPPER(i.ph_eur_name) = ANY($1)
     GROUP BY i.cosing_ref`,
    [allKeys]
  );
  // Index the found rows by every name they can be found under
  const byName = new Map();
  for (const row of result.rows) {
    for (const n of [row.inci_name, row.inn_name, row.ph_eur_name]) {
      if (n && !byName.has(n.toUpperCase())) byName.set(n.toUpperCase(), publicIngredient(row));
    }
  }
  const answer = {};
  for (const t of tries) {
    const key = t.keys.find((k) => byName.has(k));
    answer[t.name] = key ? byName.get(key) : null;
  }
  return answer;
}

// GET /ingredients/search?q=niacin  ->  up to 20 ingredients whose name contains the text
router.get('/search', async (req, res) => {
  const q = String(req.query.q || '').trim();
  if (q.length < 2) return res.status(400).json({ error: 'query_too_short' });
  const result = await db.query(
    `${SELECT_INGREDIENT}
     WHERE i.inci_name ILIKE $1
     GROUP BY i.cosing_ref
     ORDER BY (i.inci_name ILIKE $2) DESC, LENGTH(i.inci_name)
     LIMIT 20`,
    [`%${q}%`, `${q}%`] // names that START with the text come first
  );
  res.json(result.rows.map(publicIngredient));
});

// POST /ingredients/lookup  { names: ["Water", "Glycerin", ...] }  ->  { "Water": {...}, ... }
// Used for a whole product's ingredient list in one request.
router.post('/lookup', async (req, res) => {
  const names = req.body.names;
  if (!Array.isArray(names) || names.length === 0 || names.length > 150) {
    return res.status(400).json({ error: 'names_required' });
  }
  res.json(await findMany(names.map(String)));
});

// GET /ingredients/Salicylic%20Acid  ->  one ingredient, or 404
router.get('/:name', async (req, res) => {
  const found = (await findMany([req.params.name]))[req.params.name];
  if (!found) return res.status(404).json({ error: 'not_found' });
  res.json(found);
});

module.exports = router;

// Also used by export-ontology.js to match product ingredient lists
module.exports.findMany = findMany;