package com.orbia.ai.data

import com.orbia.ai.BuildConfig
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*

data class HistoryItem(val role: String, val text: String)
data class ChatRequest(val message: String, val history: List<HistoryItem>, val provider: String = "gemini", val imageBase64: String? = null, val imageMimeType: String? = null)
data class ChatResponse(val reply: String, val provider: String? = null, val model: String? = null)
data class AuthCredentials(val email: String, val password: String)
data class AuthSignupRequest(val email: String, val password: String, val data: Map<String, String>)
data class OrbiaProfile(val id: String, val display_name: String, val nickname: String, val nationality: String, val interests: List<String>, val bio: String)
data class OrbiaPreferences(val user_id: String, val favorite_topics: List<String>, val response_style: String, val answer_length: String, val learning_goal: String, val onboarding_completed: Boolean)
data class VerifyRequest(val email: String, val token: String, val type: String = "signup")
data class VerifyLinkRequest(val token_hash: String, val type: String = "recovery")
data class AuthResponse(
    val access_token: String? = null,
    val refresh_token: String? = null,
    val expires_in: Long? = null,
    val user: AuthUser? = null
)
data class AuthUser(val id: String? = null, val email: String? = null)
data class RefreshRequest(val refresh_token: String)
data class PasswordUpdate(val password: String)
data class ConversationDto(
    val id: String? = null,
    val user_id: String,
    val title: String,
    val created_at: String? = null,
    val updated_at: String? = null
)
data class MessageDto(
    val id: String? = null,
    val conversation_id: String,
    val user_id: String,
    val role: String,
    val content: String,
    val created_at: String? = null
)

interface OrbiaApi {
    @POST("auth/v1/signup") suspend fun signUp(@Body body: AuthSignupRequest): AuthResponse
    @GET("rest/v1/profiles") suspend fun getProfile(@Header("Authorization") bearer: String, @Query("id") idFilter: String, @Query("select") select: String = "id,display_name,nickname,nationality,interests,bio"): List<OrbiaProfile>\n    @PATCH("rest/v1/profiles") suspend fun updateProfile(@Header("Authorization") bearer: String, @Query("id") idFilter: String, @Header("Prefer") prefer: String = "return=minimal", @Body body: Map<String, Any>)\n    @POST("rest/v1/profiles") suspend fun saveProfile(@Header("Authorization") bearer: String, @Header("Prefer") prefer: String = "resolution=merge-duplicates,return=minimal", @Body body: OrbiaProfile)
    @GET("rest/v1/user_preferences") suspend fun getPreferences(@Header("Authorization") bearer: String, @Query("user_id") idFilter: String, @Query("select") select: String = "user_id,favorite_topics,response_style,answer_length,learning_goal,onboarding_completed"): List<OrbiaPreferences>\n    @PATCH("rest/v1/user_preferences") suspend fun updatePreferences(@Header("Authorization") bearer: String, @Query("user_id") idFilter: String, @Header("Prefer") prefer: String = "return=minimal", @Body body: Map<String, Any>)\n    @POST("rest/v1/user_preferences") suspend fun savePreferences(@Header("Authorization") bearer: String, @Header("Prefer") prefer: String = "resolution=merge-duplicates,return=minimal", @Body body: OrbiaPreferences)
    @POST("auth/v1/token?grant_type=password") suspend fun signIn(@Body body: AuthCredentials): AuthResponse
    @POST("auth/v1/token?grant_type=refresh_token") suspend fun refresh(@Body body: RefreshRequest): AuthResponse
    @POST("auth/v1/verify") suspend fun verify(@Body body: VerifyRequest): AuthResponse
    @POST("auth/v1/verify") suspend fun verifyLink(@Body body: VerifyLinkRequest): AuthResponse
    @POST("auth/v1/recover") suspend fun recover(@Query("redirect_to") redirectTo: String, @Body body: Map<String, String>)
    @PUT("auth/v1/user") suspend fun updatePassword(@Header("Authorization") bearer: String, @Body body: PasswordUpdate): AuthUser
    @POST("auth/v1/logout") suspend fun signOut(@Header("Authorization") bearer: String)

    @POST("rest/v1/conversations")
    suspend fun createConversation(
        @Header("Authorization") bearer: String,
        @Header("Prefer") prefer: String = "return=representation",
        @Body body: ConversationDto
    ): List<ConversationDto>

    @GET("rest/v1/conversations")
    suspend fun getConversations(
        @Header("Authorization") bearer: String,
        @Query("select") select: String = "id,user_id,title,created_at,updated_at",
        @Query("order") order: String = "updated_at.desc",
        @Query("limit") limit: Int = 50
    ): List<ConversationDto>

    @PATCH("rest/v1/conversations")
    suspend fun updateConversation(
        @Header("Authorization") bearer: String,
        @Query("id") idFilter: String,
        @Header("Prefer") prefer: String = "return=minimal",
        @Body body: Map<String, String>
    )

    @POST("rest/v1/messages")
    suspend fun insertMessages(
        @Header("Authorization") bearer: String,
        @Header("Prefer") prefer: String = "return=minimal",
        @Body body: List<MessageDto>
    )

    @GET("rest/v1/messages")
    suspend fun getMessages(
        @Header("Authorization") bearer: String,
        @Query("select") select: String = "id,conversation_id,user_id,role,content,created_at",
        @Query("conversation_id") conversationFilter: String,
        @Query("order") order: String = "created_at.asc"
    ): List<MessageDto>

    @DELETE("rest/v1/conversations")
    suspend fun deleteConversation(
        @Header("Authorization") bearer: String,
        @Query("id") idFilter: String,
        @Header("Prefer") prefer: String = "return=minimal"
    )

    @POST("functions/v1/orbia-chat")
    suspend fun sendMessage(@Header("Authorization") bearer: String, @Body request: ChatRequest): ChatResponse
}

object OrbiaApiClient {
    val service: OrbiaApi by lazy {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder()
                .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                .header("Content-Type", "application/json")
                .build())
        }.build()
        Retrofit.Builder().baseUrl(BuildConfig.ORBIA_API_BASE_URL.trimEnd('/') + "/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build().create(OrbiaApi::class.java)
    }
}
