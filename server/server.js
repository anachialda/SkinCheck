// SkinCheck server: a small REST API that the Android app talks to
// (course V06: GET/POST requests, Retrofit; V11: Node.js server)
require('dotenv').config();
const express = require('express');
const { Pool } = require('pg');

const app = express();
app.use(express.json()); // read the JSON that the app sends

// A pool = a few ready connections to PostgreSQL, reused for every request.
// The settings come from .env, so no password is written in the code.
const db = new Pool({
  host: process.env.DB_HOST,
  port: Number(process.env.DB_PORT),
  database: process.env.DB_NAME,
  user: process.env.DB_USER,
  password: process.env.DB_PASSWORD,
});

// GET /health -> is the server running, and can it reach the database?
app.get('/health', async (req, res) => {
  try {
    const result = await db.query('SELECT NOW() AS time');
    res.json({ status: 'ok', database: 'connected', time: result.rows[0].time });
  } catch (error) {
    console.error(error);
    res.status(500).json({ status: 'error', database: 'not connected' });
  }
});

// 0.0.0.0 = accept requests from other devices too (emulators, phones on the same Wi-Fi)
const port = Number(process.env.PORT) || 3000;
app.listen(port, '0.0.0.0', () => {
  console.log(`SkinCheck server running on http://localhost:${port}`);
});