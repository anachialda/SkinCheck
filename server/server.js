// SkinCheck server: a small REST API that the Android app talks to
// (course V06: GET/POST requests, Retrofit; V11: Node.js server)
require('dotenv').config();
const express = require('express');
const db = require('./db');

const app = express();
app.use(express.json()); // read the JSON that the app sends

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

// Each part of the API lives in its own file in routes/ (one person per file).
// Remove the // in front of a line when that file exists:
app.use('/auth', require('./routes/auth'));          // Ina
app.use('/ingredients', require('./routes/ingredients')); // Ina
// app.use('/friends', require('./routes/friends'));    // Ana
// app.use('/messages', require('./routes/messages'));  // Ana
// app.use('/reviews', require('./routes/reviews'));    // Ana
// app.use('/barcode', require('./routes/barcode'));    // Andre

// If a route crashes, answer with a short JSON error instead of an HTML page
app.use((error, req, res, next) => {
  console.error(error);
  res.status(500).json({ error: 'server_error' });
});

// 0.0.0.0 = accept requests from other devices too (emulators, phones on the same Wi-Fi)
const port = Number(process.env.PORT) || 3000;
app.listen(port, '0.0.0.0', () => {
  console.log(`SkinCheck server running on http://localhost:${port}`);
});