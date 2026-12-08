package com.example.skincheck.community

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.example.skincheck.data.CommunityPerson
import com.example.skincheck.data.FriendAction
import com.example.skincheck.data.FriendRepository
import com.example.skincheck.data.FriendStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException

enum class CommunitySection { FRIENDS, REQUESTS, DISCOVER }

data class CommunityState(
    val section: CommunitySection,
    val people: List<CommunityPerson>?,
    val friends: Int,
    val incoming: Int,
    val hasQuery: Boolean,
    val loadFailed: Boolean
)

class CommunityViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = FriendRepository(application)
    val state = MutableLiveData<CommunityState>()
    val result = MutableLiveData<Pair<FriendAction, Boolean>?>()
    private var accounts: List<CommunityPerson>? = null
    private var loadFailed = false
    private var section = CommunitySection.FRIENDS
    private var query = ""
    private var load: Job? = null
    private var actionPending = false

    fun refresh(waitMs: Long = 0) {
        load?.cancel()
        loadFailed = false
        publish()
        load = viewModelScope.launch {
            if (waitMs > 0) delay(waitMs)
            try {
                accounts = repository.people(query)
            } catch (_: IOException) {
                loadFailed = true
            } catch (_: HttpException) {
                loadFailed = true
            }
            publish()
        }
    }

    fun select(section: CommunitySection) {
        this.section = section
        refresh()
    }

    fun search(query: String) {
        this.query = query.trim()
        refresh(waitMs = 250)
    }

    private fun publish() {
        val visible = accounts?.filter { person ->
            when (section) {
                CommunitySection.FRIENDS -> person.status == FriendStatus.FRIEND
                CommunitySection.REQUESTS -> person.status == FriendStatus.INCOMING || person.status == FriendStatus.OUTGOING
                CommunitySection.DISCOVER -> person.status != FriendStatus.FRIEND &&
                    person.username.contains(query, ignoreCase = true)
            }
        }
        state.value = CommunityState(
            section, visible, accounts?.count { it.status == FriendStatus.FRIEND } ?: 0,
            accounts?.count { it.status == FriendStatus.INCOMING } ?: 0, query.isNotEmpty(), loadFailed
        )
    }

    fun apply(person: CommunityPerson, action: FriendAction) {
        if (actionPending) return
        actionPending = true
        viewModelScope.launch {
            val changed = try {
                repository.apply(person.id, action)
            } catch (_: IOException) {
                false
            }
            actionPending = false
            result.value = action to changed
            refresh()
        }
    }

    fun consumeResult() {
        result.value = null
    }
}
