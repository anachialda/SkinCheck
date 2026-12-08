package com.example.skincheck.community

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.example.skincheck.data.ChatRepository
import com.example.skincheck.data.Conversation
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.IOException

data class ChatState(
    val conversation: Conversation? = null,
    val busy: Boolean = false,
    val loadFailed: Boolean = false,
    val sentText: String? = null,
    val sendFailed: Boolean = false
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ChatRepository(application)
    private val updates = Mutex()
    val state = MutableLiveData(ChatState())

    suspend fun poll(otherId: Long) = updates.withLock {
        try {
            var prior = state.value?.conversation?.messages.orEmpty()
            do {
                val page = repository.conversation(otherId, prior.lastOrNull()?.id)
                if (page == null) {
                    update { it.copy(conversation = null, loadFailed = true) }
                    return@withLock
                }
                prior = prior + page.messages
                update { it.copy(conversation = Conversation(page.username, prior), loadFailed = false) }
            } while (page.messages.size == ChatRepository.PAGE_SIZE)
        } catch (_: IOException) {
            update { it.copy(loadFailed = it.conversation == null) }
        } catch (_: HttpException) {
            update { it.copy(loadFailed = it.conversation == null) }
        }
    }

    fun send(otherId: Long, text: String) {
        val clean = text.trim()
        val current = state.value ?: return
        if (current.busy || current.conversation == null || clean.isEmpty() || clean.length > ChatRepository.MAX_MESSAGE_LENGTH) return
        update { it.copy(busy = true) }
        viewModelScope.launch {
            val sent = try {
                repository.send(otherId, clean)
            } catch (_: IOException) {
                false
            }
            update { it.copy(busy = false, sentText = text.takeIf { sent }, sendFailed = !sent) }
            poll(otherId)
        }
    }

    fun consumeSendResult() {
        update { it.copy(sentText = null, sendFailed = false) }
    }

    private fun update(change: (ChatState) -> ChatState) {
        state.value = change(state.value ?: ChatState())
    }
}
