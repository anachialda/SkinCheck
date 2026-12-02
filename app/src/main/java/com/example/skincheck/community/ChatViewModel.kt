package com.example.skincheck.community

import android.app.Application
import android.database.sqlite.SQLiteException
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.skincheck.data.ChatRepository
import com.example.skincheck.data.Conversation
import com.example.skincheck.data.Session
import java.util.concurrent.Executors

data class ChatState(
    val conversation: Conversation? = null,
    val busy: Boolean = true,
    val loadFailed: Boolean = false,
    val sentText: String? = null,
    val sendFailed: Boolean = false
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val userId = Session.userId(application)
    private val repository = ChatRepository(application)
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val currentState = MutableLiveData(ChatState())
    val state: LiveData<ChatState> = currentState
    private var loading = false

    fun load(otherId: Long) {
        if (loading || currentState.value?.busy == true && currentState.value?.conversation != null) return
        loading = true
        executor.execute {
            val chat = read(otherId)
            main.post {
                loading = false
                currentState.value = ChatState(chat, busy = false, loadFailed = chat == null)
            }
        }
    }

    fun send(otherId: Long, text: String) {
        val sender = userId ?: return
        val current = currentState.value ?: return
        if (current.busy || current.conversation == null || text.isBlank()) return
        currentState.value = current.copy(busy = true)
        executor.execute {
            val sent = try {
                repository.send(sender, otherId, text)
            } catch (_: SQLiteException) {
                false
            }
            val chat = read(otherId)
            main.post {
                currentState.value = ChatState(
                    chat, busy = false, loadFailed = chat == null,
                    sentText = text.takeIf { sent }, sendFailed = !sent
                )
            }
        }
    }

    fun consumeSendResult() {
        currentState.value = currentState.value?.copy(sentText = null, sendFailed = false)
    }

    private fun read(otherId: Long): Conversation? = try {
        userId?.let { repository.conversation(it, otherId) }
    } catch (_: SQLiteException) {
        null
    }

    override fun onCleared() {
        executor.execute { repository.close() }
        executor.shutdown()
    }
}
