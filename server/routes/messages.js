const express = require('express');
const db = require('../db');
const { requireAuth } = require('../auth');
const { positiveId, productKey } = require('./social-input');
const router = express.Router();
router.use(requireAuth);

router.get('/:id', async (req, res) => {
  const other = positiveId(req.params.id);
  const after = req.query.after === undefined ? 0 : positiveId(req.query.after);
  if (!other || other === req.userId || after === null) {
    return res.status(400).json({ error: 'invalid_conversation' });
  }
  const a = Math.min(req.userId, other);
  const b = Math.max(req.userId, other);
  const { rows } = await db.query(
    `SELECT u.username, m.id, m.body, m.sent_at, m.sender_id, m.product_key, m.product_name, m.product_brand
     FROM friendships f JOIN users u ON u.id = $1
     LEFT JOIN LATERAL (
       SELECT * FROM messages
       WHERE LEAST(sender_id, receiver_id) = f.user_a AND GREATEST(sender_id, receiver_id) = f.user_b
         AND id > $4
       ORDER BY id ASC LIMIT 100
     ) m ON TRUE
     WHERE f.user_a = $2 AND f.user_b = $3 AND f.accepted ORDER BY m.id`, [other, a, b, after]
  );
  if (!rows.length) return res.status(404).json({ error: 'conversation_unavailable' });
  res.json({
    username: rows[0].username,
    messages: rows.filter(row => row.id !== null).map(row => ({
      id: row.id, text: row.body, timestamp: row.sent_at.getTime(),
      sentByMe: row.sender_id === req.userId,
      product: row.product_key ? { key: row.product_key, name: row.product_name ?? row.body, brand: row.product_brand ?? '' } : null
    }))
  });
});

router.post('/:id', async (req, res) => {
  const other = positiveId(req.params.id);
  if (!other || other === req.userId) return res.status(400).json({ error: 'invalid_conversation' });
  const { text, product } = req.body ?? {};
  const key = product == null ? null : productKey(product.key);
  const name = typeof product?.name === 'string' ? product.name.trim() : '';
  const brand = typeof product?.brand === 'string' ? product.brand.trim() : '';
  const body = product == null && typeof text === 'string' ? text.trim() : name;
  if (!body || body.length > 1000 || (product != null && (!key || name.length > 300 || brand.length > 200))) {
    return res.status(400).json({ error: 'invalid_message' });
  }
  const { rowCount } = await db.query(
    `WITH conversation AS MATERIALIZED (
       SELECT 1 FROM friendships
       WHERE user_a = LEAST($1::int, $2::int) AND user_b = GREATEST($1::int, $2::int) AND accepted
       FOR UPDATE
     )
     INSERT INTO messages(sender_id, receiver_id, body, product_key, product_name, product_brand)
     SELECT $1, $2, $3, $4, $5, $6 FROM conversation`, [req.userId, other, body, key, key ? name : null, key ? brand : null]
  );
  return rowCount ? res.sendStatus(204) : res.status(404).json({ error: 'conversation_unavailable' });
});

module.exports = router;
