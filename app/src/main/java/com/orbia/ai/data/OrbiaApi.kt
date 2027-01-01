package com.orbia.ai.data

import com.orbia.ai.BuildConfig
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST

data class HistoryItem(val role: String, val text: String)
data class ChatRequest(val message: String, val history: List<HistoryItem>)
data class ChatResponse(val reply: String)

interface OrbiaApi {
    @POST("functions/v1/orbia-chat")
    suspend fun sendMessage(@Body request: ChatRequest): ChatResponse
}

object OrbiaApiClient {
    val service: OrbiaApi by lazy {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                .header("Content-Type", "application/json")
                .build()
            chain.proceed(request)
        }.build()
        Retrofit.Builder()
            .baseUrl(BuildConfig.ORBIA_API_BASE_URL.trimEnd('/') + "/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OrbiaApi::class.java)
    }
}
