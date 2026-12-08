package com.example.skincheck.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import com.example.skincheck.data.CommunityPerson
import com.example.skincheck.data.Conversation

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

    @GET("friends")
    suspend fun people(@Query("q") query: String): Response<List<CommunityPerson>>

    @POST("friends/{id}/actions")
    suspend fun friendAction(@Path("id") id: Long, @Body body: FriendActionRequest): Response<Unit>

    @GET("messages/{id}")
    suspend fun conversation(@Path("id") id: Long, @Query("after") after: Long?): Response<Conversation>

    @POST("messages/{id}")
    suspend fun message(@Path("id") id: Long, @Body body: MessageRequest): Response<Unit>

    @GET("reviews")
    suspend fun reviews(@Query("productKey") productKey: String): Response<ProductReviews>

    @PUT("reviews")
    suspend fun writeReview(@Body body: ReviewRequest): Response<Unit>
}
