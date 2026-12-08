const express = require('express');
const db = require('../db');
const { requireAuth } = require('../auth');
const { positiveId } = require('./social-input');
const router = express.Router();
router.use(requireAuth);

router.get('/', async (req, res) => {
  const query = typeof req.query.q === 'string' ? req.query.q.trim().slice(0, 100) : '';
  const { rows } = await db.query(
    `WITH connections AS (
       SELECT CASE WHEN user_a = $1 THEN user_b ELSE user_a END AS id,
              CASE WHEN accepted THEN 'FRIEND' WHEN requested_by = $1 THEN 'OUTGOING'
                   ELSE 'INCOMING' END AS status
       FROM friendships WHERE user_a = $1 OR user_b = $1
     ), people AS (
       SELECT users.id, username, status FROM connections JOIN users USING (id)
       UNION ALL
       (SELECT id, username, 'NONE' FROM users
        WHERE id <> $1 AND strpos(lower(username), lower($2)) > 0
          AND NOT EXISTS (SELECT 1 FROM connections WHERE connections.id = users.id)
        ORDER BY lower(username), id LIMIT 40)
     )
     SELECT * FROM people ORDER BY lower(username), id`,
    [req.userId, query]
  );
  res.json(rows);
});

router.post('/:id/actions', async (req, res) => {
  const other = positiveId(req.params.id);
  if (!other || other === req.userId) return res.status(400).json({ error: 'invalid_friend' });
  const a = Math.min(req.userId, other);
  const b = Math.max(req.userId, other);
  const pending = 'WHERE user_a = $1 AND user_b = $2 AND NOT accepted AND requested_by = $3';
  const actions = {
    SEND: [`INSERT INTO friendships(user_a, user_b, requested_by)
            SELECT $1, $2, $3 FROM users WHERE id = $4 ON CONFLICT DO NOTHING`, [a, b, req.userId, other]],
    ACCEPT: [`UPDATE friendships SET accepted = TRUE ${pending}`, [a, b, other]],
    DECLINE: [`DELETE FROM friendships ${pending}`, [a, b, other]],
    CANCEL: [`DELETE FROM friendships ${pending}`, [a, b, req.userId]],
    REMOVE: ['DELETE FROM friendships WHERE user_a = $1 AND user_b = $2 AND accepted', [a, b]]
  };
  const action = req.body?.action;
  if (typeof action !== 'string' || !Object.hasOwn(actions, action)) {
    return res.status(400).json({ error: 'invalid_action' });
  }
  const { rowCount } = await db.query(...actions[action]);
  return rowCount ? res.sendStatus(204) : res.status(409).json({ error: 'friendship_changed' });
});

module.exports = router;
