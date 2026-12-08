package com.example.skincheck.data.remote

import android.content.Context
import com.example.skincheck.BuildConfig
import com.example.skincheck.data.Session
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

// The single connection to our server, shared by the whole app.
object ApiClient {

    @Volatile
    private var instance: SkinCheckApi? = null

    fun api(context: Context): SkinCheckApi =
        instance ?: synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }

    private fun build(appContext: Context): SkinCheckApi {
        val client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(if (BuildConfig.SKINCHECK_API_URL.startsWith("https://")) 90 else 10, TimeUnit.SECONDS)
            // Adds "Authorization: Bearer <token>" to every request when someone is logged in
            .addInterceptor { chain ->
                val token = Session.token(appContext)
                val request = if (token == null) chain.request()
                else chain.request().newBuilder()
                    .header("Authorization", "Bearer $token")
                    .build()
                chain.proceed(request)
            }
            .build()

        return Retrofit.Builder()
            .baseUrl(BuildConfig.SKINCHECK_API_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(SkinCheckApi::class.java)
    }
}