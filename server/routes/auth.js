// Accounts: register, login, "who am I?" and the skin type.
// Passwords are stored only as bcrypt hashes; the app gets a token after register / login.
const express = require('express');
const bcrypt = require('bcryptjs');
const db = require('../db');
const { signToken, requireAuth } = require('../auth');

const router = express.Router();

const SKIN_TYPES = ['dry', 'oily', 'combination', 'normal'];

// What the app gets back about a user (never the password hash)
function publicUser(row) {
  return { id: row.id, username: row.username, email: row.email, skinType: row.skin_type };
}

// POST /auth/register  { username, email, password }  ->  { token, user }
router.post('/register', async (req, res) => {
  const username = String(req.body.username || '').trim();
  const email = String(req.body.email || '').trim().toLowerCase();
  const password = String(req.body.password || '');

  if (username.length < 3 || username.length > 30) return res.status(400).json({ error: 'short_username' });
  if (!/^\S+@\S+\.\S+$/.test(email)) return res.status(400).json({ error: 'invalid_email' });
  if (password.length < 6) return res.status(400).json({ error: 'short_password' });

  const hash = await bcrypt.hash(password, 10);
  try {
    const result = await db.query(
      'INSERT INTO users (username, email, password_hash) VALUES ($1, $2, $3) RETURNING *',
      [username, email, hash]
    );
    const user = result.rows[0];
    res.status(201).json({ token: signToken(user.id), user: publicUser(user) });
  } catch (error) {
    // 23505 = UNIQUE was broken: that username or email already exists
    if (error.code === '23505') {
      const taken = error.constraint === 'users_email_key' ? 'email_taken' : 'username_taken';
      return res.status(409).json({ error: taken });
    }
    throw error;
  }
});

// POST /auth/login  { email, password }  ->  { token, user }
router.post('/login', async (req, res) => {
  const email = String(req.body.email || '').trim().toLowerCase();
  const password = String(req.body.password || '');

  const result = await db.query('SELECT * FROM users WHERE email = $1', [email]);
  const user = result.rows[0];
  // Same answer for "no such email" and "wrong password", so nobody can test which emails exist
  if (!user || !(await bcrypt.compare(password, user.password_hash))) {
    return res.status(401).json({ error: 'wrong_credentials' });
  }
  res.json({ token: signToken(user.id), user: publicUser(user) });
});

// GET /auth/me  ->  the logged-in user
router.get('/me', requireAuth, async (req, res) => {
  const result = await db.query('SELECT * FROM users WHERE id = $1', [req.userId]);
  if (!result.rows[0]) return res.status(404).json({ error: 'no_user' });
  res.json(publicUser(result.rows[0]));
});

// PUT /auth/me/skin-type  { skinType: "oily" or "oily,sensitive" }  ->  the updated user
router.put('/me/skin-type', requireAuth, async (req, res) => {
  const skinType = String(req.body.skinType || '');
  const [base, extra] = skinType.split(',');
  const valid = SKIN_TYPES.includes(base) && (extra === undefined || extra === 'sensitive');
  if (!valid) return res.status(400).json({ error: 'invalid_skin_type' });

  const result = await db.query(
    'UPDATE users SET skin_type = $1 WHERE id = $2 RETURNING *',
    [skinType, req.userId]
  );
  res.json(publicUser(result.rows[0]));
});

module.exports = router;