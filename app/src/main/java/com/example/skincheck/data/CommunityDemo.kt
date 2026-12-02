package com.example.skincheck.data

import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.database.sqlite.SQLiteDatabase
import com.example.skincheck.R

internal object CommunityDemo {
    fun isEnabled(context: Context): Boolean =
        context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    fun seed(context: Context, userId: Long) {
        check(isEnabled(context))
        val contacts = listOf(
            "Mara" to listOf(R.string.chat_demo_mara_first, R.string.chat_demo_mara_reply),
            "Sofia" to listOf(R.string.chat_demo_sofia_first, R.string.chat_demo_sofia_reply),
            "Ioana" to listOf(R.string.chat_demo_ioana_first)
        )
        SkinCheckDatabase(context).use { helper ->
            val db = helper.writableDatabase
            db.beginTransaction()
            try {
                contacts.forEachIndexed { index, (name, messages) ->
                    val contactId = demoAccount(db, name)
                    val first = minOf(userId, contactId)
                    val second = maxOf(userId, contactId)
                    val pair = ContentValues().apply {
                        put("first_user", first)
                        put("second_user", second)
                        put("requested_by", userId)
                        put("accepted", 1)
                    }
                    val inserted = db.insertWithOnConflict(
                        "friendships", null, pair, SQLiteDatabase.CONFLICT_IGNORE
                    )
                    if (inserted != -1L) {
                        val start = System.currentTimeMillis() - (30L + index * 15) * 60_000
                        messages.forEachIndexed { position, message ->
                            db.insertOrThrow("friend_messages", null, ContentValues().apply {
                                put("first_user", first)
                                put("second_user", second)
                                put("sender_id", if (position == 0) contactId else userId)
                                put("body", context.getString(message))
                                put("sent_at", start + position * 60_000)
                            })
                        }
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    private fun demoAccount(db: SQLiteDatabase, name: String): Long {
        // This identifier cannot pass the registration screen's email validation.
        val email = "skincheck-demo:${name.lowercase()}"
        db.rawQuery("SELECT id FROM users WHERE email = ?", arrayOf(email)).use {
            if (it.moveToFirst()) return it.getLong(0)
        }

        val values = ContentValues().apply {
            put("email", email)
            put("password_hash", "")
            put("salt", "")
            put("created_at", System.currentTimeMillis())
        }
        var suffix = 1
        while (true) {
            values.put("username", if (suffix == 1) "$name · Demo" else "$name · Demo $suffix")
            val id = db.insertWithOnConflict("users", null, values, SQLiteDatabase.CONFLICT_IGNORE)
            if (id != -1L) return id
            suffix++
        }
    }
}
