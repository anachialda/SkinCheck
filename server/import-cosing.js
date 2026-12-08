// Loads the EU ingredient inventory (CosIng) from data/cosing-inventory.csv into PostgreSQL.
// Safe to run again: existing ingredients are updated, nothing is duplicated.
// Run with: npm run db:import-cosing   (after npm run db:setup)
const fs = require('fs');
const path = require('path');
const { parse } = require('csv-parse/sync');
const db = require('./db');

const FILE = path.join(__dirname, 'data', 'cosing-inventory.csv');

// " GLYCERIN  " -> "GLYCERIN"; "-" or "" -> null
function clean(value) {
  const text = String(value || '').replace(/\s+/g, ' ').trim();
  return text === '' || text === '-' ? null : text;
}

// "24/01/2011" -> "2011-01-24"
function toDate(value) {
  const match = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(String(value || '').trim());
  return match ? `${match[3]}-${match[2]}-${match[1]}` : null;
}

// Normal rows have 10 columns. In ~30 rows an ingredient has several CAS/EC numbers
// split into extra columns, so we read those from both ends and find the numbers by their shape.
function readRow(row) {
  const n = row.length;
  if (n === 10) {
    return {
      ref: row[0], inci: row[1], inn: row[2], phEur: row[3], cas: row[4], ec: row[5],
      description: row[6], restriction: row[7], functions: row[8], date: row[9],
    };
  }
  const middle = row.slice(4, n - 4).join(' ');
  return {
    ref: row[0], inci: row[1], inn: row[2], phEur: row[3],
    cas: (middle.match(/\b\d{2,7}-\d{2}-\d\b/g) || []).join(', '),
    ec: (middle.match(/\b\d{3}-\d{3}-\d\b/g) || []).join(', '),
    description: row[n - 4], restriction: row[n - 3], functions: row[n - 2], date: row[n - 1],
  };
}

async function main() {
  // The file starts with a few title lines; the table begins at the header line
  let text = fs.readFileSync(FILE, 'utf8');
  text = text.slice(text.indexOf('COSING Ref No,'));
  const rows = parse(text, { relax_column_count: true, relax_quotes: true, skip_empty_lines: true });

  const client = await db.connect();
  let imported = 0;
  let skipped = 0;
  try {
    await client.query('BEGIN'); // all or nothing: a crash halfway leaves the old data untouched
    for (const row of rows) {
      // Skip the header and broken lines
      if (row.length < 10 || !/^\d+$/.test(row[0].trim())) {
        skipped++;
        continue;
      }
      const r = readRow(row);
      const ref = Number(r.ref);
      const inci = clean(r.inci);
      if (!inci) {
        skipped++;
        continue;
      }

      await client.query(
        `INSERT INTO ingredients
           (cosing_ref, inci_name, inn_name, ph_eur_name, cas_no, ec_no, description, restriction, updated_on)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
         ON CONFLICT (cosing_ref) DO UPDATE SET
           inci_name = EXCLUDED.inci_name, inn_name = EXCLUDED.inn_name,
           ph_eur_name = EXCLUDED.ph_eur_name, cas_no = EXCLUDED.cas_no, ec_no = EXCLUDED.ec_no,
           description = EXCLUDED.description, restriction = EXCLUDED.restriction,
           updated_on = EXCLUDED.updated_on`,
        [ref, inci, clean(r.inn), clean(r.phEur), clean(r.cas), clean(r.ec),
          clean(r.description), clean(String(r.restriction || '').replace(/\s+/g, ', ')), toDate(r.date)]
      );

      // "HUMECTANT, SKIN CONDITIONING" -> two links
      const functions = String(r.functions || '').split(',').map(clean).filter(Boolean);
      for (const name of functions) {
        await client.query(
          'INSERT INTO ingredient_functions (name) VALUES ($1) ON CONFLICT DO NOTHING', [name]
        );
        await client.query(
          'INSERT INTO ingredient_has_function (cosing_ref, function_name) VALUES ($1, $2) ON CONFLICT DO NOTHING',
          [ref, name]
        );
      }

      imported++;
      if (imported % 2000 === 0) console.log(`... ${imported} ingredients`);
    }
    await client.query('COMMIT');
    console.log(`done: ${imported} ingredients imported, ${skipped} lines skipped (headers / broken)`);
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