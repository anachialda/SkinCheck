package com.example.skincheck.auth

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.example.skincheck.data.AuthResult
import com.example.skincheck.data.UserRepository
import kotlinx.coroutines.launch

// The "brain" behind the Login and Register screens (MVVM):
// the screen asks the ViewModel, the ViewModel asks the Repository.
class AuthViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = UserRepository(application)

    // The screen "watches" this value and reacts when it changes
    val result = MutableLiveData<AuthResult?>()

    // True while we wait for the server, so a second tap does not send a second request
    private var busy = false

    fun login(email: String, password: String) {
        if (busy) return
        busy = true
        // The server answer takes a moment: wait for it in the background, the screen stays responsive
        viewModelScope.launch {
            result.value = repository.login(email, password)
            busy = false
        }
    }

    fun register(username: String, email: String, password: String) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            result.value = repository.register(username, email, password)
            busy = false
        }
    }

    // Called after the screen has shown the result, so it is not shown twice
    fun consume() {
        result.value = null
    }
}