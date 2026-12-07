package com.example.skincheck.data.remote

// What the app sends to the server and what it gets back, as Kotlin objects.
// The names match the JSON fields of server/routes/auth.js exactly.

data class RegisterRequest(val username: String, val email: String, val password: String)

data class LoginRequest(val email: String, val password: String)

data class SkinTypeRequest(val skinType: String)

// A user as the server describes it (never with the password)
data class UserDto(val id: Long, val username: String, val email: String, val skinType: String?)

// Answer of register / login
data class AuthResponse(val token: String, val user: UserDto)

// Answer when something went wrong, e.g. { "error": "email_taken" }
data class ErrorResponse(val error: String?)