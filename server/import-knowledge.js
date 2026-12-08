// Loads the SkinCheck knowledge base into PostgreSQL:
//  - skin types, EU annexes and sources
//  - our 52 ingredient groups from the app (app/src/main/assets/ingredients.json), linked to CosIng
//  - which annex each CosIng ingredient is listed in
// Safe to run again. Run with: npm run db:import-knowledge   (after npm run db:import-cosing)
const fs = require('fs');
const path = require('path');
const db = require('./db');

// The app's knowledge file stays the single source: the server reads the same file
const KNOWLEDGE_FILE = path.join(__dirname, '..', 'app', 'src', 'main', 'assets', 'ingredients.json');

const SKIN_TYPES = { dry: 'Dry', oily: 'Oily', combination: 'Combination', normal: 'Normal', sensitive: 'Sensitive' };

const ANNEXES = {
  II: 'prohibited substances (the ingredient itself or a substance it may contain)',
  III: 'allowed only with restrictions',
  IV: 'allowed colorant',
  V: 'allowed preservative',
  VI: 'allowed UV filter',
};

async function main() {
  const knowledge = JSON.parse(fs.readFileSync(KNOWLEDGE_FILE, 'utf8'));
  const client = await db.connect();
  try {
    await client.query('BEGIN');

    for (const [code, label] of Object.entries(SKIN_TYPES)) {
      await client.query(
        'INSERT INTO skin_types (code, label) VALUES ($1, $2) ON CONFLICT (code) DO UPDATE SET label = EXCLUDED.label',
        [code, label]
      );
    }
    for (const [code, meaning] of Object.entries(ANNEXES)) {
      await client.query(
        'INSERT INTO eu_annexes (code, meaning) VALUES ($1, $2) ON CONFLICT (code) DO UPDATE SET meaning = EXCLUDED.meaning',
        [code, meaning]
      );
    }
    for (const [code, citation] of Object.entries(knowledge.sources)) {
      await client.query(
        `INSERT INTO knowledge_sources (code, citation) VALUES ($1, $2)
         ON CONFLICT (code) DO UPDATE SET citation = EXCLUDED.citation`,
        [code, citation]
      );
    }

    // "III/98, V/3" in ingredients.restriction -> two rows in ingredient_annexes
    const restricted = await client.query('SELECT cosing_ref, restriction FROM ingredients WHERE restriction IS NOT NULL');
    let annexLinks = 0;
    for (const row of restricted.rows) {
      for (const part of row.restriction.split(',')) {
        const match = /^(II|III|IV|V|VI)\/(\S+)$/.exec(part.trim());
        if (!match) continue; // e.g. 'R1' or other notes
        await client.query(
          'INSERT INTO ingredient_annexes (cosing_ref, annex_code, entry) VALUES ($1, $2, $3) ON CONFLICT DO NOTHING',
          [row.cosing_ref, match[1], match[2]]
        );
        annexLinks++;
      }
    }

    // Our groups, their skin effects and their members (matched to CosIng by name)
    let members = 0;
    let matched = 0;
    for (const group of knowledge.ingredients) {
      const result = await client.query(
        `INSERT INTO ingredient_groups (name, role, why, source_code) VALUES ($1, $2, $3, $4)
         ON CONFLICT (name) DO UPDATE SET role = EXCLUDED.role, why = EXCLUDED.why, source_code = EXCLUDED.source_code
         RETURNING id`,
        [group.name, group.role, group.why, group.source]
      );
      const groupId = result.rows[0].id;

      for (const skinType of Object.keys(SKIN_TYPES)) {
        if (!group[skinType]) continue; // no advice for this skin type
        await client.query(
          `INSERT INTO group_skin_effects (group_id, skin_type, effect) VALUES ($1, $2, $3)
           ON CONFLICT (group_id, skin_type) DO UPDATE SET effect = EXCLUDED.effect`,
          [groupId, skinType, group[skinType]]
        );
      }

      for (const alias of group.aliases) {
        const found = await client.query(
          // "alcohol denat" is written "ALCOHOL DENAT." in CosIng, so we also try it with a dot
          `SELECT cosing_ref FROM ingredients WHERE UPPER(inci_name) IN (UPPER($1), UPPER($1) || '.')
           ORDER BY cosing_ref LIMIT 1`,
          [alias]
        );
        const cosingRef = found.rows.length ? found.rows[0].cosing_ref : null;
        await client.query(
          `INSERT INTO ingredient_group_members (group_id, alias, cosing_ref) VALUES ($1, $2, $3)
           ON CONFLICT (group_id, alias) DO UPDATE SET cosing_ref = EXCLUDED.cosing_ref`,
          [groupId, alias, cosingRef]
        );
        members++;
        if (cosingRef) matched++;
      }
    }

    await client.query('COMMIT');
    console.log(`done: ${knowledge.ingredients.length} groups, ${members} member names (${matched} found in CosIng), ${annexLinks} annex links`);
  } catch (error) {
    await client.query('ROLLBACK');
    throw error;
  } finally {
    client.release();
    await db.end();
  }
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});