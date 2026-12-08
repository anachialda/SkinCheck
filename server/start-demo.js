const { execFile } = require('node:child_process');
const path = require('node:path');
const { promisify } = require('node:util');
const db = require('./db');

const run = promisify(execFile);

async function runScript(filename) {
  const { stdout } = await run(process.execPath, [path.join(__dirname, filename)], {
    cwd: __dirname
  });
  process.stdout.write(stdout);
}

async function start() {
  const migration = await db.connect();
  try {
    await migration.query('SELECT pg_advisory_lock(504321087)');
    await runScript('setup-db.js');
    const { rows: [state] } = await migration.query(
      'SELECT EXISTS (SELECT 1 FROM ingredients) AS cosing, ' +
      'EXISTS (SELECT 1 FROM ingredient_groups) AS knowledge'
    );
    if (!state.cosing) await runScript('import-cosing.js');
    if (!state.knowledge) await runScript('import-knowledge.js');
  } finally {
    try {
      await migration.query('SELECT pg_advisory_unlock(504321087)');
    } finally {
      migration.release();
    }
  }
  require('./server');
}

start().catch(async error => {
  console.error(error.message);
  await db.end();
  process.exitCode = 1;
});
