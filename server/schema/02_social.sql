ALTER TABLE messages ADD COLUMN IF NOT EXISTS product_name TEXT;
ALTER TABLE messages ADD COLUMN IF NOT EXISTS product_brand TEXT;

CREATE INDEX IF NOT EXISTS friendships_user_b_idx ON friendships(user_b);
CREATE INDEX IF NOT EXISTS messages_conversation_idx
  ON messages(LEAST(sender_id, receiver_id), GREATEST(sender_id, receiver_id), id);
CREATE INDEX IF NOT EXISTS reviews_product_idx ON reviews(product_key, updated_at DESC);
