package com.example.skincheck.data

import android.content.ContentValues
import android.content.Context
import com.example.skincheck.R
import com.example.skincheck.data.remote.ApiClient
import com.example.skincheck.data.remote.AuthResponse
import com.example.skincheck.data.remote.ErrorResponse
import com.example.skincheck.data.remote.LoginRequest
import com.example.skincheck.data.remote.RegisterRequest
import com.example.skincheck.data.remote.SkinTypeRequest
import com.example.skincheck.data.remote.UserDto
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.Response
import java.io.IOException

// The answer of register/login: either it worked (with the user) or an error message
sealed class AuthResult {
    data class Success(val user: User) : AuthResult()
    data class Error(val messageRes: Int) : AuthResult()
}

// Accounts live on our server (PostgreSQL); the password never stays on the phone.
// The phone keeps a copy of the logged-in user in its own "users" table, so favorites,
// history and the community keep working with the LOCAL id, exactly as before.
class UserRepository(context: Context) {

    private val appContext = context.applicationContext
    private val db = SkinCheckDatabase(appContext)
    private val api = ApiClient.api(appContext)

    suspend fun register(username: String, email: String, password: String): AuthResult =
        callServer { api.register(RegisterRequest(username, email.trim().lowercase(), password)) }

    suspend fun login(email: String, password: String): AuthResult =
        callServer { api.login(LoginRequest(email.trim().lowercase(), password)) }

    // Sends the request in the background and turns the answer into an AuthResult
    private suspend fun callServer(request: suspend () -> Response<AuthResponse>): AuthResult =
        withContext(Dispatchers.IO) {
            try {
                val response = request()
                val body = response.body()
                if (!response.isSuccessful || body == null) {
                    return@withContext AuthResult.Error(errorMessage(response))
                }
                val user = saveLocalCopy(body.user)
                    ?: return@withContext AuthResult.Error(R.string.error_generic)
                Session.saveToken(appContext, body.token)
                AuthResult.Success(user)
            } catch (e: IOException) {
                // No internet, wrong address or the server is not started
                AuthResult.Error(R.string.error_server_unreachable)
            }
        }

    // Creates or updates the phone's copy of this user (matched by email), returns it with the LOCAL id
    private fun saveLocalCopy(remote: UserDto): User? {
        val existing = findLocalByEmail(remote.email)
        val skinType = remote.skinType ?: existing?.skinType
        val values = ContentValues().apply {
            put("username", remote.username)
            put("email", remote.email)
            put("skin_type", skinType)
        }
        val id = if (existing != null) {
            db.writableDatabase.update("users", values, "id = ?", arrayOf(existing.id.toString()))
            existing.id
        } else {
            // The password is checked by the server, so the phone stores none
            values.put("password_hash", "")
            values.put("salt", "")
            values.put("created_at", System.currentTimeMillis())
            db.writableDatabase.insert("users", null, values)
        }
        return if (id == -1L) null else User(id, remote.username, remote.email, skinType)
    }

    private fun findLocalByEmail(email: String): User? {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT id, username, email, skin_type FROM users WHERE email = ?", arrayOf(email)
        )
        cursor.use {
            if (!it.moveToFirst()) return null
            return User(it.getLong(0), it.getString(1), it.getString(2), it.getString(3))
        }
    }

    // The server answers e.g. { "error": "email_taken" }: we show the matching text
    private fun errorMessage(response: Response<*>): Int {
        val code = try {
            Gson().fromJson(response.errorBody()?.string(), ErrorResponse::class.java)?.error
        } catch (e: Exception) {
            null
        }
        return when (code) {
            "email_taken" -> R.string.error_email_taken
            "username_taken" -> R.string.error_username_taken
            "wrong_credentials" -> R.string.error_wrong_credentials
            "invalid_email" -> R.string.error_invalid_email
            "short_username" -> R.string.error_short_username
            "short_password" -> R.string.error_short_password
            else -> R.string.error_generic
        }
    }

    fun getUser(id: Long): User? {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT id, username, email, skin_type FROM users WHERE id = ?",
            arrayOf(id.toString())
        )
        cursor.use {
            if (!it.moveToFirst()) return null
            return User(it.getLong(0), it.getString(1), it.getString(2), it.getString(3))
        }
    }

    fun updateSkinType(userId: Long, skinType: String) {
        // 1. On the phone, right away (Profile reads it as soon as the quiz closes)
        val values = ContentValues().apply { put("skin_type", skinType) }
        db.writableDatabase.update("users", values, "id = ?", arrayOf(userId.toString()))

        // 2. On the server, in the background. The quiz screen closes at once,
        //    so this must not be stopped together with it.
        backgroundScope.launch {
            try {
                api.updateSkinType(SkinTypeRequest(skinType))
            } catch (e: IOException) {
                // Server not reachable: the phone copy is kept, the quiz can be saved again later
            }
        }
    }

    companion object {
        private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}