// Creates the tables: runs every .sql file in schema/, in name order.
// Safe to run again (the files use IF NOT EXISTS). Run with: npm run db:setup
const fs = require('fs');
const path = require('path');
const db = require('./db');

async function main() {
  const dir = path.join(__dirname, 'schema');
  const files = fs.readdirSync(dir).filter((f) => f.endsWith('.sql')).sort();
  for (const file of files) {
    await db.query(fs.readFileSync(path.join(dir, file), 'utf8'));
    console.log('applied', file);
  }
  await db.end();
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});