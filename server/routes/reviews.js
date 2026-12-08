const express = require('express');
const db = require('../db');
const { requireAuth } = require('../auth');
const { productKey } = require('./social-input');
const router = express.Router();
router.use(requireAuth);

router.get('/', async (req, res) => {
  const key = productKey(req.query.productKey);
  if (!key) return res.status(400).json({ error: 'invalid_product' });
  const { rows } = await db.query(
    `SELECT r.user_id, u.username, r.rating, r.usage, r.body
     FROM reviews r JOIN users u ON u.id = r.user_id
     WHERE r.product_key = $2 AND (r.user_id = $1 OR EXISTS (
       SELECT 1 FROM friendships WHERE accepted AND
         user_a = LEAST($1::int, r.user_id) AND user_b = GREATEST($1::int, r.user_id)
     )) ORDER BY r.updated_at DESC, r.user_id`, [req.userId, key]
  );
  const view = ({ username, rating, usage, body }) => ({ username, rating, usage, text: body ?? '' });
  const own = rows.find(row => row.user_id === req.userId);
  res.json({ own: own ? view(own) : null, friends: rows.filter(row => row.user_id !== req.userId).map(view) });
});

router.put('/', async (req, res) => {
  const { productKey: value, rating, usage, text = '' } = req.body ?? {};
  const key = productKey(value);
  if (!key || !Number.isInteger(rating) || rating < 1 || rating > 5 ||
      !['using', 'used'].includes(usage) || typeof text !== 'string' || text.trim().length > 1000) {
    return res.status(400).json({ error: 'invalid_review' });
  }
  await db.query(
    `INSERT INTO reviews(user_id, product_key, rating, usage, body) VALUES ($1, $2, $3, $4, $5)
     ON CONFLICT (user_id, product_key) DO UPDATE SET rating = EXCLUDED.rating, usage = EXCLUDED.usage,
       body = EXCLUDED.body, updated_at = now()`, [req.userId, key, rating, usage, text.trim()]
  );
  res.sendStatus(204);
});

module.exports = router;
