package com.example.skincheck.community

import android.app.Application
import android.database.sqlite.SQLiteException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import com.example.skincheck.data.CommunityDemo
import com.example.skincheck.data.CommunityPerson
import com.example.skincheck.data.FriendAction
import com.example.skincheck.data.FriendRepository
import com.example.skincheck.data.FriendStatus
import com.example.skincheck.data.SearchText
import com.example.skincheck.data.Session
import java.util.concurrent.Executors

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
    private val userId = Session.userId(application)
    private val repository = FriendRepository(application)
    private val executor = Executors.newSingleThreadExecutor()

    private val accounts = MutableLiveData<Result<List<CommunityPerson>>>()
    private val currentState = MediatorLiveData<CommunityState>().apply {
        addSource(accounts) { publish() }
    }
    val state: LiveData<CommunityState> = currentState
    private val actionResult = MutableLiveData<Pair<FriendAction, Boolean>?>()
    val result: LiveData<Pair<FriendAction, Boolean>?> = actionResult

    val demoAvailable = CommunityDemo.isEnabled(application)
    private val demoStatus = MutableLiveData<Boolean?>()
    val demoResult: LiveData<Boolean?> = demoStatus

    fun addDemoFriends() {
        val user = userId ?: return
        if (!demoAvailable) return
        executor.execute {
            val added = try {
                CommunityDemo.seed(getApplication(), user)
                true
            } catch (_: SQLiteException) {
                false
            }
            accounts.postValue(loadAccounts())
            demoStatus.postValue(added)
        }
    }

    fun consumeDemoResult() {
        demoStatus.value = null
    }

    private var section = CommunitySection.FRIENDS
    private var query = ""

    fun refresh() {
        publish()
        executor.execute { accounts.postValue(loadAccounts()) }
    }

    fun select(section: CommunitySection) {
        this.section = section
        publish()
    }

    fun search(query: String) {
        this.query = query.trim()
        publish()
    }

    private fun publish() {
        val loaded = accounts.value
        val people = loaded?.getOrNull()
        val key = SearchText.normalize(query)
        val visible = people?.filter { person ->
            when (section) {
                CommunitySection.FRIENDS -> person.status == FriendStatus.FRIEND
                CommunitySection.REQUESTS -> person.status == FriendStatus.INCOMING || person.status == FriendStatus.OUTGOING
                CommunitySection.DISCOVER -> person.status != FriendStatus.FRIEND &&
                    (person.username.contains(query, ignoreCase = true) ||
                        key.isNotEmpty() && SearchText.normalize(person.username).contains(key))
            }
        }
        currentState.value = CommunityState(
            section,
            visible,
            people?.count { it.status == FriendStatus.FRIEND } ?: 0,
            people?.count { it.status == FriendStatus.INCOMING } ?: 0,
            query.isNotEmpty(),
            loaded?.isFailure == true
        )
    }

    fun apply(person: CommunityPerson, action: FriendAction) {
        executor.execute {
            val changed = try {
                userId != null && repository.apply(userId, person.id, action)
            } catch (_: SQLiteException) {
                false
            }
            accounts.postValue(loadAccounts())
            actionResult.postValue(action to changed)
        }
    }

    fun consumeResult() {
        actionResult.value = null
    }

    private fun loadAccounts(): Result<List<CommunityPerson>> = try {
        Result.success(repository.people(checkNotNull(userId)))
    } catch (error: SQLiteException) {
        Result.failure(error)
    } catch (error: IllegalStateException) {
        Result.failure(error)
    }

    override fun onCleared() {
        executor.shutdown()
    }
}
