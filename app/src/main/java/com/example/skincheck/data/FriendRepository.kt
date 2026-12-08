package com.example.skincheck.data

import android.content.Context
import com.example.skincheck.data.remote.ApiClient
import com.example.skincheck.data.remote.FriendActionRequest
import retrofit2.HttpException

enum class FriendStatus { NONE, INCOMING, OUTGOING, FRIEND }

data class CommunityPerson(val id: Long, val username: String, val status: FriendStatus)

enum class FriendAction { SEND, ACCEPT, DECLINE, CANCEL, REMOVE }

class FriendRepository(context: Context) {
    private val api = ApiClient.api(context)

    suspend fun people(query: String = ""): List<CommunityPerson> {
        val response = api.people(query)
        return response.body() ?: throw HttpException(response)
    }

    suspend fun apply(otherId: Long, action: FriendAction): Boolean =
        api.friendAction(otherId, FriendActionRequest(action.name)).isSuccessful
}
