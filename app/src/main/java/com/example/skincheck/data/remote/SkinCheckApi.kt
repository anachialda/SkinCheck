package com.example.skincheck.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT

// Every request the app can make to our server. Retrofit writes the code behind it.
// Ana and Andre add their requests (friends, chat, reviews, barcode) here, below these.
interface SkinCheckApi {

    @POST("auth/register")
    suspend fun register(@Body body: RegisterRequest): Response<AuthResponse>

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): Response<AuthResponse>

    @GET("auth/me")
    suspend fun me(): Response<UserDto>

    @PUT("auth/me/skin-type")
    suspend fun updateSkinType(@Body body: SkinTypeRequest): Response<UserDto>
}