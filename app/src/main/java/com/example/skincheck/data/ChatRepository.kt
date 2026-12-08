package com.example.skincheck.data

import android.content.Context
import com.example.skincheck.data.remote.ApiClient
import com.example.skincheck.data.remote.MessageRequest
import retrofit2.HttpException

data class SharedProduct(val key: String, val name: String, val brand: String)

data class ChatMessage(
    val id: Long,
    val text: String,
    val timestamp: Long,
    val sentByMe: Boolean,
    val product: SharedProduct?
)

data class Conversation(val username: String, val messages: List<ChatMessage>)

class ChatRepository(context: Context) {
    private val api = ApiClient.api(context)

    suspend fun conversation(otherId: Long, after: Long?): Conversation? {
        val response = api.conversation(otherId, after)
        if (response.code() == 404) return null
        return response.body() ?: throw HttpException(response)
    }

    suspend fun send(otherId: Long, text: String): Boolean =
        api.message(otherId, MessageRequest(text = text)).isSuccessful

    suspend fun sendProduct(otherId: Long, product: SharedProduct): Boolean =
        api.message(otherId, MessageRequest(product = product)).isSuccessful

    companion object {
        const val MAX_MESSAGE_LENGTH = 1000
        const val PAGE_SIZE = 100
    }
}
