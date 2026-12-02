package com.example.skincheck.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase

enum class FriendStatus { NONE, INCOMING, OUTGOING, FRIEND }

data class CommunityPerson(val id: Long, val username: String, val status: FriendStatus)

enum class FriendAction { SEND, ACCEPT, DECLINE, CANCEL, REMOVE }

class FriendRepository(context: Context) {
    private val database = SkinCheckDatabase(context.applicationContext)

    fun people(userId: Long): List<CommunityPerson> {
        val user = userId.toString()
        return database.readableDatabase.rawQuery(
            """
            SELECT u.id, u.username, f.requested_by, f.accepted
            FROM users AS u
            LEFT JOIN friendships AS f ON
                f.first_user = MIN(u.id, CAST(? AS INTEGER)) AND
                f.second_user = MAX(u.id, CAST(? AS INTEGER))
            WHERE u.id != ?
            ORDER BY u.username COLLATE NOCASE, u.id
            """.trimIndent(),
            arrayOf(user, user, user)
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val status = when {
                        cursor.isNull(2) -> FriendStatus.NONE
                        cursor.getInt(3) == 1 -> FriendStatus.FRIEND
                        cursor.getLong(2) == userId -> FriendStatus.OUTGOING
                        else -> FriendStatus.INCOMING
                    }
                    add(CommunityPerson(cursor.getLong(0), cursor.getString(1), status))
                }
            }
        }
    }

    fun apply(userId: Long, otherId: Long, action: FriendAction): Boolean {
        if (userId == otherId) return false

        val db = database.writableDatabase
        val first = minOf(userId, otherId)
        val second = maxOf(userId, otherId)
        val pair = "first_user = ? AND second_user = ?"
        val pairArgs = arrayOf(first.toString(), second.toString())
        val pending = "$pair AND accepted = 0 AND requested_by = ?"
        val incomingArgs = pairArgs + otherId.toString()

        return when (action) {
            FriendAction.SEND -> {
                val values = ContentValues().apply {
                    put("first_user", first)
                    put("second_user", second)
                    put("requested_by", userId)
                }
                db.insertWithOnConflict("friendships", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
            }
            FriendAction.ACCEPT -> {
                val values = ContentValues().apply { put("accepted", 1) }
                db.update("friendships", values, pending, incomingArgs) == 1
            }
            FriendAction.DECLINE -> db.delete("friendships", pending, incomingArgs) == 1
            FriendAction.CANCEL -> db.delete("friendships", pending, pairArgs + userId.toString()) == 1
            FriendAction.REMOVE -> db.delete("friendships", "$pair AND accepted = 1", pairArgs) == 1
        }
    }
    fun close() = database.close()
}
