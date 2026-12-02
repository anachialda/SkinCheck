package com.example.skincheck.data

import android.content.Context

data class SharedProduct(val id: Long, val name: String, val brand: String)

data class ChatMessage(
    val id: Long,
    val text: String,
    val timestamp: Long,
    val sentByMe: Boolean,
    val product: SharedProduct?
)
data class Conversation(val username: String, val messages: List<ChatMessage>)

class ChatRepository(context: Context) {
    private val database = SkinCheckDatabase(context.applicationContext)

    fun conversation(userId: Long, otherId: Long): Conversation? {
        val pair = arrayOf(minOf(userId, otherId).toString(), maxOf(userId, otherId).toString())
        return database.readableDatabase.rawQuery(
            """
            SELECT u.username, m.id, m.body, m.sent_at, m.sender_id, p.id, p.name, p.brand
            FROM friendships AS f
            JOIN users AS u ON u.id = ?
            LEFT JOIN friend_messages AS m USING (first_user, second_user)
            LEFT JOIN products AS p ON p.id = m.shared_product_id
            WHERE f.first_user = ? AND f.second_user = ? AND f.accepted = 1
            ORDER BY m.id
            """.trimIndent(),
            arrayOf(otherId.toString()) + pair
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val username = cursor.getString(0)
            val messages = buildList {
                do {
                    if (!cursor.isNull(1)) add(
                        ChatMessage(
                            cursor.getLong(1), cursor.getString(2), cursor.getLong(3), cursor.getLong(4) == userId,
                            if (cursor.isNull(5)) null
                            else SharedProduct(cursor.getLong(5), cursor.getString(6), cursor.getString(7))
                        )
                    )
                } while (cursor.moveToNext())
            }
            Conversation(username, messages)
        }
    }

    fun send(userId: Long, otherId: Long, text: String): Boolean {
        val body = text.trim()
        if (body.isEmpty() || body.length > MAX_MESSAGE_LENGTH) return false
        val statement = database.writableDatabase.compileStatement(
            """
            INSERT INTO friend_messages (first_user, second_user, sender_id, body, sent_at)
            SELECT first_user, second_user, ?, ?, ? FROM friendships
            WHERE first_user = ? AND second_user = ? AND accepted = 1
            """.trimIndent()
        )
        return statement.use {
            it.bindLong(1, userId)
            it.bindString(2, body)
            it.bindLong(3, System.currentTimeMillis())
            it.bindLong(4, minOf(userId, otherId))
            it.bindLong(5, maxOf(userId, otherId))
            it.executeInsert() != -1L
        }
    }

    fun sendProduct(userId: Long, otherId: Long, productId: Long): Boolean {
        val statement = database.writableDatabase.compileStatement(
            """
            INSERT INTO friend_messages (first_user, second_user, sender_id, body, sent_at, shared_product_id)
            SELECT f.first_user, f.second_user, ?1, substr(p.name, 1, 1000), ?2, p.id
            FROM friendships AS f
            JOIN products AS p ON p.id = ?3
            WHERE f.first_user = ?4 AND f.second_user = ?5 AND f.accepted = 1
                AND (p.owner_id IS NULL OR p.owner_id = ?1)
            """.trimIndent()
        )
        return statement.use {
            it.bindLong(1, userId)
            it.bindLong(2, System.currentTimeMillis())
            it.bindLong(3, productId)
            it.bindLong(4, minOf(userId, otherId))
            it.bindLong(5, maxOf(userId, otherId))
            it.executeInsert() != -1L
        }
    }

    fun close() = database.close()

    companion object {
        const val MAX_MESSAGE_LENGTH = 1000
    }
}
