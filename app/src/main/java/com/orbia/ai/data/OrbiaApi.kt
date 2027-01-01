package com.orbia.ai.data
import com.orbia.ai.BuildConfig
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

data class HistoryItem(val role:String,val text:String)
data class ChatRequest(val message:String,val history:List<HistoryItem>)
data class ChatResponse(val reply:String)
data class AuthCredentials(val email:String,val password:String)
data class VerifyRequest(val email:String,val token:String,val type:String="signup")
data class AuthResponse(val access_token:String?=null,val refresh_token:String?=null)
interface OrbiaApi {
 @POST("auth/v1/signup") suspend fun signUp(@Body body:AuthCredentials):AuthResponse
 @POST("auth/v1/token?grant_type=password") suspend fun signIn(@Body body:AuthCredentials):AuthResponse
 @POST("auth/v1/verify") suspend fun verify(@Body body:VerifyRequest):AuthResponse
 @POST("auth/v1/recover") suspend fun recover(@Body body:Map<String,String>)
 @POST("functions/v1/orbia-chat") suspend fun sendMessage(@Header("Authorization") bearer:String,@Body request:ChatRequest):ChatResponse
}
object OrbiaApiClient {
 val service:OrbiaApi by lazy {
  val client=OkHttpClient.Builder().addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("apikey",BuildConfig.SUPABASE_PUBLISHABLE_KEY).header("Content-Type","application/json").build()) }.build()
  Retrofit.Builder().baseUrl(BuildConfig.ORBIA_API_BASE_URL.trimEnd('/')+"/").client(client).addConverterFactory(GsonConverterFactory.create()).build().create(OrbiaApi::class.java)
 }
}