package com.example.skincheck.data

import android.content.Context
import com.example.skincheck.data.remote.ApiClient
import com.example.skincheck.data.remote.ProductReviews
import com.example.skincheck.data.remote.ReviewRequest
import retrofit2.HttpException

class ReviewRepository(context: Context) {
    private val api = ApiClient.api(context)

    suspend fun get(key: String): ProductReviews {
        val response = api.reviews(key)
        return response.body() ?: throw HttpException(response)
    }

    suspend fun save(review: ReviewRequest): Boolean = api.writeReview(review).isSuccessful
}
