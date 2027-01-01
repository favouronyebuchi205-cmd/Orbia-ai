package com.orbia.ai

import android.Manifest
import android.content.SharedPreferences
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.orbia.ai.data.*
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.launch
import java.util.Locale

private val Red = Color(0xFFD71928)
private val Ink = Color(0xFF171717)
private val Muted = Color(0xFF858585)
private data class ChatLine(val user: Boolean, val text: String)
private data class SavedChat(val title: String, val lines: List<ChatLine>, val id: String? = null)
private data class OnboardingDraft(val fullName: String = "", val nickname: String = "", val nationality: String = "", val interests: List<String> = emptyList(), val learningGoal: String = "", val responseStyle: String = "friendly", val answerLength: String = "balanced", val bio: String = "")
private fun loadRecentChats(store: SharedPreferences): List<SavedChat> = try {
    val json = store.getString("recent_chats", "[]") ?: "[]"
    val type = object : TypeToken<List<SavedChat>>() {}.type
    Gson().fromJson<List<SavedChat>>(json, type) ?: emptyList()
} catch (_: Exception) { emptyList() }

class MainActivity : ComponentActivity() {
    private var pendingAuthLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingAuthLink = intent?.dataString
        val key = MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        val store = EncryptedSharedPreferences.create(
            this, "orbia_session", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        setContent {
            OrbiaRoot(
                initial = store.getString("access", null),
                store = store,
                saveSession = { response ->
                    store.edit().putString("access", response.access_token)
                        .putString("refresh", response.refresh_token)
                        .putLong("expires_at", System.currentTimeMillis() + (response.expires_in ?: 3600L) * 1000L)
                        .putString("email", response.user?.email ?: store.getString("email", ""))
                        .putString("user_id", response.user?.id ?: store.getString("user_id", "")).apply()
                },
                clearSession = { store.edit().remove("access").remove("refresh").remove("expires_at").remove("email").remove("user_id").apply() },
                deepLink = pendingAuthLink,
                clearDeepLink = { pendingAuthLink = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingAuthLink = intent.dataString
    }
}

@Composable
private fun OrbiaRoot(initial: String?, store: SharedPreferences, saveSession: (AuthResponse) -> Unit, clearSession: () -> Unit, deepLink: String?, clearDeepLink: () -> Unit) {
    var token by remember { mutableStateOf(initial) }
    var email by remember { mutableStateOf(store.getString("email", "") ?: "") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("signin") }
    var showWelcome by remember { mutableStateOf(true) }\n    var onboardingVisible by remember { mutableStateOf(false) }
    var onboardingDraft by remember { mutableStateOf(OnboardingDraft()) }
    var verify by remember { mutableStateOf(false) }
    var recovery by remember { mutableStateOf(false) }
    var newPassword by remember { mutableStateOf("") }
    var recoveryAccessToken by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()


    LaunchedEffect(deepLink) {
        val incoming = deepLink
        if (!incoming.isNullOrBlank()) {
            try {
                val uri = Uri.parse(incoming)
                val fragmentParams = Uri.parse("https://orbia.invalid/?${uri.fragment.orEmpty()}")
                val access = fragmentParams.getQueryParameter("access_token")
                    ?: uri.getQueryParameter("access_token")
                val tokenHash = uri.getQueryParameter("token_hash")
                    ?: fragmentParams.getQueryParameter("token_hash")
                val linkType = fragmentParams.getQueryParameter("type")
                    ?: uri.getQueryParameter("type")
                val errorDescription = fragmentParams.getQueryParameter("error_description")
                    ?: uri.getQueryParameter("error_description")
                if (!errorDescription.isNullOrBlank()) {
                    message = errorDescription.replace('+', ' ')
                } else if (linkType == "recovery" && !access.isNullOrBlank()) {
                    recoveryAccessToken = access
                    token = null
                    newPassword = ""
                    message = "Email verified. Choose a new password."
                } else if (linkType == "recovery" && !tokenHash.isNullOrBlank()) {
                    val verified = OrbiaApiClient.service.verifyLink(VerifyLinkRequest(tokenHash))
                    val verifiedAccess = verified.access_token
                        ?: error("Supabase verified the link but did not return a recovery session.")
                    recoveryAccessToken = verifiedAccess
                    token = null
                    newPassword = ""
                    message = "Email verified. Choose a new password."
                } else {
                    message = "This password-reset link is invalid or has expired. Request a new one."
                }
            } catch (_: Exception) {
                message = "Could not open the password-reset link. Request a new one."
            } finally {
                clearDeepLink()
            }
        }
    }

    LaunchedEffect(Unit) {
        val refresh = store.getString("refresh", null)
        val expiry = store.getLong("expires_at", 0L)
        if (!token.isNullOrBlank() && !refresh.isNullOrBlank() && expiry <= System.currentTimeMillis() + 300000L) {
            try {
                val renewed = OrbiaApiClient.service.refresh(RefreshRequest(refresh))
                token = renewed.access_token ?: token
                saveSession(renewed.copy(refresh_token = renewed.refresh_token ?: refresh))
            } catch (_: Exception) {
                token = null
                clearSession()
                message = "Your session expired. Please sign in again."
            }
        }
    }

    if (!recoveryAccessToken.isNullOrBlank()) {
        Column(
            Modifier.fillMaxSize().background(Color(0xFFF8F8F8)).padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Box(Modifier.size(52.dp).background(Red, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                Text("✳", color = Color.White, fontSize = 30.sp)
            }
            Spacer(Modifier.height(24.dp))
            Text("Create a new password", fontSize = 29.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("Your email has been verified. Choose a new password for Orbia AI.", color = Muted)
            Spacer(Modifier.height(22.dp))
            OutlinedTextField(newPassword, { newPassword = it }, Modifier.fillMaxWidth(), label = { Text("New password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
            if (message.isNotBlank()) { Spacer(Modifier.height(8.dp)); Text(message, color = Red, fontSize = 12.sp) }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { scope.launch {
                    busy = true
                    message = ""
                    try {
                        val resetBearer = "Bearer ${recoveryAccessToken!!}"
                        OrbiaApiClient.service.updatePassword(resetBearer, PasswordUpdate(newPassword))
                        try { OrbiaApiClient.service.signOut(resetBearer) } catch (_: Exception) { }
                        recoveryAccessToken = null
                        newPassword = ""
                        clearSession()
                        token = null
                        message = "Your password has been changed. Sign in with your new password."
                    } catch (e: Exception) {
                        message = e.message?.take(180) ?: "Unable to update password. Request a new reset link."
                    } finally { busy = false }
                } },
                Modifier.fillMaxWidth().height(50.dp),
                enabled = !busy && newPassword.length >= 6,
                colors = ButtonDefaults.buttonColors(containerColor = Red)
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White)
                else Text("Save new password")
            }
        }
    } else if (token.isNullOrBlank()) {
        Column(
            Modifier.fillMaxSize().background(Color(0xFFF8F8F8)).padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Box(Modifier.size(52.dp).background(Red, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                Text("✳", color = Color.White, fontSize = 30.sp)
            }
            Spacer(Modifier.height(24.dp))
            Text(if (verify) "Verify your email" else if (mode == "signup") "Create your account" else "Welcome back", fontSize = 29.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text(if (verify) "Enter the code sent to $email" else "Sign in to continue to Orbia AI.", color = Muted)
            Spacer(Modifier.height(22.dp))
            if (!verify) {
                OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text("Email address") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
            } else {
                OutlinedTextField(code, { code = it }, Modifier.fillMaxWidth(), label = { Text("Verification code") }, singleLine = true)
                if (recovery) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(newPassword, { newPassword = it }, Modifier.fillMaxWidth(), label = { Text("New password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                }
            }
            if (message.isNotBlank()) { Spacer(Modifier.height(8.dp)); Text(message, color = Red, fontSize = 12.sp) }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { scope.launch {
                    busy = true; message = ""
                    try {
                        if (verify) {
                            val response = OrbiaApiClient.service.verify(VerifyRequest(email.trim(), code.trim(), if (recovery) "recovery" else "signup"))
                            if (recovery) {
                                val resetToken = response.access_token ?: error("Recovery verification did not create a session.")
                                if (newPassword.length < 6) error("New password must contain at least 6 characters.")
                                OrbiaApiClient.service.updatePassword("Bearer $resetToken", PasswordUpdate(newPassword))
                                token = null
                                clearSession()
                                verify = false
                                recovery = false
                                mode = "signin"
                                message = "Password updated. Sign in with your new password."
                            } else {
                                val verifiedToken = response.access_token ?: error("Email verified but no session was returned. Please sign in.")
                                val userId = response.user?.id ?: error("Email verified but the account ID was missing.")
                                OrbiaApiClient.service.saveProfile("Bearer $verifiedToken", body = OrbiaProfile(
                                    id = userId, display_name = onboardingDraft.fullName.trim(),
                                    nickname = onboardingDraft.nickname.trim(), nationality = onboardingDraft.nationality.trim(),
                                    interests = onboardingDraft.interests, bio = onboardingDraft.bio.trim()
                                ))
                                OrbiaApiClient.service.savePreferences("Bearer $verifiedToken", body = OrbiaPreferences(
                                    user_id = userId, favorite_topics = onboardingDraft.interests,
                                    response_style = onboardingDraft.responseStyle, answer_length = onboardingDraft.answerLength,
                                    learning_goal = onboardingDraft.learningGoal, onboarding_completed = true
                                ))
                                token = verifiedToken
                                saveSession(response)
                            }
                        } else if (mode == "signup") {
                            OrbiaApiClient.service.signUp(AuthSignupRequest(email.trim(), password, mapOf("display_name" to onboardingDraft.fullName.trim(), "nickname" to onboardingDraft.nickname.trim(), "nationality" to onboardingDraft.nationality.trim())))
                            verify = true
                            message = "Check your email for the verification code."
                        } else {
                            val response = OrbiaApiClient.service.signIn(AuthCredentials(email.trim(), password))
                            token = response.access_token ?: error("No session returned.")
                            saveSession(response)
                        }
                    } catch (e: Exception) {
                        message = e.message?.take(180) ?: "Please check your details and try again."
                    } finally { busy = false }
                } },
                Modifier.fillMaxWidth().height(50.dp),
                enabled = !busy && (if (verify) code.isNotBlank() && (!recovery || newPassword.length >= 6) else email.contains("@") && password.length >= 6),
                colors = ButtonDefaults.buttonColors(containerColor = Red)
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White)
                else Text(if (verify) if (recovery) "Verify & update password" else "Verify email" else if (mode == "signup") "Create account" else "Sign in")
            }
            if (!verify) {
                TextButton(onClick = { if (mode == "signup") { mode = "signin"; showWelcome = false } else { onboardingDraft = OnboardingDraft(); mode = "signup"; onboardingVisible = true }; message = "" }) {
                    Text(if (mode == "signup") "Already registered? Sign in" else "New to Orbia? Create an account", color = Red)
                }
                TextButton(onClick = {
                    scope.launch {
                        busy = true
                        try {
                            OrbiaApiClient.service.recover("orbiaai://auth/reset", mapOf("email" to email.trim()))
                            verify = false
                            recovery = false
                            message = "Password-reset link sent. Open the email and tap Reset password to return here."
                        } catch (_: Exception) { message = "Unable to request reset." }
                        finally { busy = false }
                    }
                }) { Text("Forgot password?", color = Muted) }
            }
        }
    } else {
        OrbiaChat(token!!, email, store, onSignOut = {
            val active = token!!
            scope.launch {
                try { OrbiaApiClient.service.signOut("Bearer $active") } catch (_: Exception) { }
                token = null
                clearSession()
            }
        })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OrbiaChat(token: String, accountEmail: String, store: SharedPreferences, onSignOut: () -> Unit) {
    val context = LocalContext.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }
    var lines by remember { mutableStateOf(listOf<ChatLine>()) }
    var recent by remember { mutableStateOf(loadRecentChats(store)) }
    var settings by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var provider by remember { mutableStateOf(store.getString("ai_provider", "gemini") ?: "gemini") }
    var cloudConversationId by remember { mutableStateOf<String?>(null) }
    val userId = store.getString("user_id", null)
    var attachedImageBase64 by remember { mutableStateOf<String?>(null) }
    var attachedImageMime by remember { mutableStateOf<String?>(null) }
    var listening by remember { mutableStateOf(false) }
    val speakerInitReady = remember { mutableStateOf(false) }
    val speaker = remember { TextToSpeech(context) { status -> speakerInitReady.value = status == TextToSpeech.SUCCESS } }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Unable to read selected image.")
                if (bytes.size > 6 * 1024 * 1024) error("Choose an image smaller than 6 MB.")
                attachedImageBase64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                attachedImageMime = context.contentResolver.getType(uri) ?: "image/jpeg"
                error = ""
            } catch (e: Exception) { error = e.message ?: "Could not attach this image." }
        }
    }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            try {
                val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { listening = true }
                    override fun onBeginningOfSpeech() { listening = true }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { listening = false }
                    override fun onError(errorCode: Int) { listening = false; error = "Voice input stopped. Please try again."; recognizer.destroy() }
                    override fun onResults(results: Bundle?) {
                        listening = false
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!spoken.isNullOrBlank()) prompt = (prompt + " " + spoken).trim()
                        recognizer.destroy()
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                })
            } catch (_: Exception) { listening = false; error = "Speech recognition is unavailable on this device." }
        } else error = "Allow microphone access to use voice input."
    }
    DisposableEffect(Unit) { onDispose { speaker.stop(); speaker.shutdown() } }

    LaunchedEffect(token) {
        try {
            val rows = OrbiaApiClient.service.getConversations("Bearer $token")
            recent = rows.mapNotNull { conversation ->
                val id = conversation.id ?: return@mapNotNull null
                val messages = OrbiaApiClient.service.getMessages("Bearer $token", conversationFilter = "eq.$id")
                SavedChat(conversation.title, messages.map { ChatLine(it.role == "user", it.content) }, id)
            }
            store.edit().putString("recent_chats", Gson().toJson(recent)).apply()
        } catch (_: Exception) {
            error = "Could not sync your conversations. Pull down or reopen the app to retry."
        }
    }

    fun closeDrawer() { scope.launch { drawerState.close() } }
    fun newChat() {
        cloudConversationId = null
        if (lines.isNotEmpty()) {
            val title = (lines.firstOrNull { it.user }?.text ?: "Conversation").take(48)
            recent = (listOf(SavedChat(title, lines)) + recent.filterNot { it.title == title }).take(30)
            store.edit().putString("recent_chats", Gson().toJson(recent)).apply()
        }
        lines = emptyList()
        prompt = ""
        attachedImageBase64 = null
        attachedImageMime = null
        error = ""
        settings = false
        closeDrawer()
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(Modifier.width(310.dp), drawerContainerColor = Color.White) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(35.dp).background(Red, CircleShape), contentAlignment = Alignment.Center) { Text("✳", color = Color.White) }
                    Spacer(Modifier.width(10.dp))
                    Text("Orbia AI", fontWeight = FontWeight.Bold, fontSize = 19.sp, color = Ink)
                }
                NavigationDrawerItem(
                    label = { Text("New chat") }, selected = false,
                    onClick = { newChat() }, icon = { Icon(Icons.Outlined.AddComment, null) },
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
                Text("RECENT CHATS", Modifier.padding(start = 25.dp, top = 24.dp, bottom = 8.dp), fontSize = 11.sp, color = Muted, fontWeight = FontWeight.Bold)
                if (recent.isEmpty()) Text("Your recent chats appear here.", Modifier.padding(20.dp), color = Muted, fontSize = 13.sp)
                recent.forEach { item ->
                    NavigationDrawerItem(
                        label = { Text(item.title, maxLines = 1) }, selected = false,
                        onClick = { lines = item.lines; cloudConversationId = item.id; settings = false; error = ""; closeDrawer() },
                        icon = { Icon(Icons.Outlined.ChatBubbleOutline, null) },
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                NavigationDrawerItem(
                    label = { Text("Settings") }, selected = settings,
                    onClick = { settings = true; closeDrawer() },
                    icon = { Icon(Icons.Outlined.Settings, null) },
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
                NavigationDrawerItem(
                    label = { Text("Sign out") }, selected = false,
                    onClick = onSignOut, icon = { Icon(Icons.Outlined.Logout, null) },
                    modifier = Modifier.padding(horizontal = 10.dp)
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    ) {
        Scaffold(
            containerColor = Color(0xFFF7F7F7),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(if (settings) "Settings" else "Orbia AI", fontWeight = FontWeight.SemiBold, color = Ink)
                            Text(if (settings) "Personalise your experience" else "Your everyday AI assistant", fontSize = 11.sp, color = Muted)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) { Icon(Icons.Outlined.Menu, contentDescription = "Open navigation") }
                    },
                    actions = {
                        if (settings) IconButton(onClick = { settings = false }) { Icon(Icons.Outlined.Close, contentDescription = "Close settings") }
                        else IconButton(onClick = { newChat() }) { Icon(Icons.Outlined.Add, contentDescription = "New chat") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFFFFE8E9))
                )
            },
            bottomBar = {
                if (!settings) Column(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("gemini" to "Gemini", "groq" to "Groq", "openrouter" to "OpenRouter").forEach { (id, label) ->
                            FilterChip(
                                selected = provider == id,
                                onClick = { provider = id; store.edit().putString("ai_provider", id).apply() },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }
                    if (attachedImageBase64 != null) {
                        Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Image attached · ready for your question", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { attachedImageBase64 = null; attachedImageMime = null }) { Text("Remove", color = Red) }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(22.dp)).padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                    IconButton(onClick = { imagePicker.launch("image/*") }, enabled = !busy) {
                        Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = "Attach image", tint = Red)
                    }
                    IconButton(onClick = { microphonePermission.launch(Manifest.permission.RECORD_AUDIO) }, enabled = !busy) {
                        Icon(if (listening) Icons.Outlined.Stop else Icons.Outlined.Mic, contentDescription = "Speak to Orbia", tint = if (listening) Red else Muted)
                    }
                    OutlinedTextField(prompt, { prompt = it }, Modifier.weight(1f), placeholder = { Text("Ask Orbia…") }, maxLines = 4)
                    IconButton(
                        enabled = prompt.isNotBlank() && !busy,
                        onClick = {
                            val question = prompt.trim()
                            val old = lines
                            lines = old + ChatLine(true, question)
                            prompt = ""; busy = true; error = ""
                            scope.launch {
                                try {
                                    if (cloudConversationId == null && !userId.isNullOrBlank()) {
                                        val created = OrbiaApiClient.service.createConversation(
                                            "Bearer $token",
                                            body = ConversationDto(user_id = userId, title = question.take(80))
                                        )
                                        cloudConversationId = created.firstOrNull()?.id
                                    }
                                    val activeConversation = cloudConversationId
                                    if (activeConversation != null && !userId.isNullOrBlank()) {
                                        OrbiaApiClient.service.insertMessages("Bearer $token", body = listOf(
                                            MessageDto(conversation_id = activeConversation, user_id = userId, role = "user", content = question)
                                        ))
                                    }
                                    val response = OrbiaApiClient.service.sendMessage(
                                        "Bearer $token",
                                        ChatRequest(question, old.map { HistoryItem(if (it.user) "user" else "assistant", it.text) }, provider, attachedImageBase64, attachedImageMime)
                                    )
                                    lines = lines + ChatLine(false, response.reply)
                                    if (speakerInitReady.value) speaker.speak(response.reply, TextToSpeech.QUEUE_FLUSH, null, "orbia-answer")
                                    attachedImageBase64 = null; attachedImageMime = null
                                    if (activeConversation != null && !userId.isNullOrBlank()) {
                                        OrbiaApiClient.service.insertMessages("Bearer $token", body = listOf(
                                            MessageDto(conversation_id = activeConversation, user_id = userId, role = "assistant", content = response.reply)
                                        ))
                                        OrbiaApiClient.service.updateConversation("Bearer $token", "eq.$activeConversation", body = mapOf("updated_at" to java.time.Instant.now().toString()))
                                    }
                                } catch (_: Exception) { error = "Unable to reach Orbia. Check your connection and API setup." }
                                finally { busy = false }
                            }
                        },
                        modifier = Modifier.size(45.dp).background(Red, CircleShape)
                    ) { Icon(Icons.Outlined.Send, null, tint = Color.White) }
                    }
                }
            }
        ) { padding ->
            if (settings) {
                SettingsScreen(
                    email = accountEmail,
                    store = store,
                    modifier = Modifier.fillMaxSize().padding(padding),
                    onSignOut = onSignOut
                )
            } else if (lines.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(padding).padding(24.dp), verticalArrangement = Arrangement.Center) {
                    Text("Hi there,", color = Ink)
                    Text("What would you like to explore today?", fontSize = 29.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Spacer(Modifier.height(22.dp))
                    Text("Ask by typing, speaking, or sharing an image.", color = Muted)
                    Spacer(Modifier.height(16.dp))
                    listOf("Explain something to me", "Help me with homework", "Write a professional message").forEach {
                        AssistChip(onClick = { prompt = it }, label = { Text(it) })
                    }
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding).padding(horizontal = 15.dp),
                    contentPadding = PaddingValues(vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(lines) { item ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (item.user) Arrangement.End else Arrangement.Start) {
                            Surface(color = if (item.user) Color(0xFFFFE5E7) else Color.White, shape = RoundedCornerShape(17.dp)) {
                                Text(item.text, Modifier.padding(14.dp), color = Ink)
                            }
                        }
                    }
                    if (busy) item { Text("Orbia is thinking…", color = Muted) }
                    if (error.isNotBlank()) item { Text(error, color = Red) }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(email: String, store: SharedPreferences, modifier: Modifier = Modifier, onSignOut: () -> Unit) {
    var notifications by remember { mutableStateOf(store.getBoolean("setting_notifications", true)) }
    var sound by remember { mutableStateOf(store.getBoolean("setting_sound", true)) }
    var haptics by remember { mutableStateOf(store.getBoolean("setting_haptics", true)) }
    var compact by remember { mutableStateOf(store.getBoolean("setting_compact", false)) }
    var answerLength by remember { mutableStateOf(store.getString("setting_answer_length", "Balanced") ?: "Balanced") }
    var theme by remember { mutableStateOf(store.getString("setting_theme", "System") ?: "System") }

    fun saveBoolean(key: String, value: Boolean) { store.edit().putBoolean(key, value).apply() }
    LazyColumn(modifier.padding(horizontal = 18.dp), contentPadding = PaddingValues(top = 18.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Account", fontSize = 13.sp, color = Muted, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Surface(color = Color.White, shape = RoundedCornerShape(18.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).background(Color(0xFFFFE5E7), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Person, null, tint = Red, modifier = Modifier.size(25.dp))
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Your Orbia account", fontWeight = FontWeight.SemiBold, color = Ink)
                        Text(email.ifBlank { "Signed-in account" }, color = Muted, fontSize = 12.sp)
                    }
                    Icon(Icons.Outlined.ChevronRight, null, tint = Muted)
                }
            }
        }
        item { SettingsHeader("Personalisation") }
        item {
            SettingsCard {
                SettingsRow(Icons.Outlined.Tune, "Default answer length", "Choose how detailed answers should be") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Brief", "Balanced", "Detailed").forEach { choice ->
                            FilterChip(selected = answerLength == choice, onClick = {
                                answerLength = choice
                                store.edit().putString("setting_answer_length", choice).apply()
                            }, label = { Text(choice, fontSize = 11.sp) })
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFFF0F0F0))
                SettingsRow(Icons.Outlined.Palette, "Appearance", "Theme preference") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Light", "Dark", "System").forEach { choice ->
                            FilterChip(selected = theme == choice, onClick = {
                                theme = choice
                                store.edit().putString("setting_theme", choice).apply()
                            }, label = { Text(choice, fontSize = 11.sp) })
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFFF0F0F0))
                SettingsToggle(Icons.Outlined.ViewCompact, "Compact chat", "Use a more compact conversation layout", compact) {
                    compact = it; saveBoolean("setting_compact", it)
                }
            }
        }
        item { SettingsHeader("App preferences") }
        item {
            SettingsCard {
                SettingsToggle(Icons.Outlined.Notifications, "Notifications", "Allow Orbia to show notifications", notifications) {
                    notifications = it; saveBoolean("setting_notifications", it)
                }
                HorizontalDivider(color = Color(0xFFF0F0F0))
                SettingsToggle(Icons.Outlined.VolumeUp, "Sound effects", "Play subtle interface sounds", sound) {
                    sound = it; saveBoolean("setting_sound", it)
                }
                HorizontalDivider(color = Color(0xFFF0F0F0))
                SettingsToggle(Icons.Outlined.Vibration, "Haptic feedback", "Use vibration for supported interactions", haptics) {
                    haptics = it; saveBoolean("setting_haptics", it)
                }
            }
        }
        item { SettingsHeader("Data controls") }
        item {
            SettingsCard {
                SettingsRow(Icons.Outlined.DeleteSweep, "Clear local preferences", "Reset saved display and app preferences", danger = true) {
                    TextButton(onClick = {
                        store.edit().remove("setting_notifications").remove("setting_sound")
                            .remove("setting_haptics").remove("setting_compact")
                            .remove("setting_answer_length").remove("setting_theme").apply()
                        notifications = true; sound = true; haptics = true; compact = false
                        answerLength = "Balanced"; theme = "System"
                    }) { Text("Reset", color = Red) }
                }
                HorizontalDivider(color = Color(0xFFF0F0F0))
                SettingsRow(Icons.Outlined.PrivacyTip, "Privacy", "Your chats are associated with your account.") {}
            }
        }
        item { SettingsHeader("About") }
        item {
            SettingsCard {
                SettingsRow(Icons.Outlined.Info, "About Orbia AI", "Your everyday AI assistant · Version 0.2.0") {}
                HorizontalDivider(color = Color(0xFFF0F0F0))
                SettingsRow(Icons.Outlined.Description, "Terms and privacy", "Review how the app handles your information") {}
            }
        }
        item {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = Red)) {
                Icon(Icons.Outlined.Logout, null); Spacer(Modifier.width(8.dp)); Text("Sign out")
            }
            Spacer(Modifier.height(10.dp))
            Text("Orbia AI", Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun SettingsHeader(title: String) {
    Text(title, Modifier.padding(start = 3.dp, top = 18.dp, bottom = 3.dp), fontSize = 13.sp, color = Muted, fontWeight = FontWeight.Bold)
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = Color.White, shape = RoundedCornerShape(18.dp)) {
        Column(content = content)
    }
}

@Composable
private fun SettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    danger: Boolean = false,
    trailing: @Composable () -> Unit = {}
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (danger) Red else Muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (danger) Red else Ink, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
        trailing()
    }
}

@Composable
private fun SettingsToggle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Red))
    }
}


@Composable
private fun WelcomeScreen(onSignIn: () -> Unit, onCreate: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color(0xFFF8F8F8)).padding(horizontal = 26.dp, vertical = 34.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(58.dp).background(Red, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
            Text("✳", color = Color.White, fontSize = 34.sp)
        }
        Spacer(Modifier.height(34.dp))
        Text("Meet Orbia AI", color = Ink, fontSize = 34.sp, fontWeight = FontWeight.Bold, lineHeight = 40.sp)
        Spacer(Modifier.height(12.dp))
        Text("A helpful space to think, learn, create and get things done.", color = Muted, fontSize = 16.sp, lineHeight = 24.sp)
        Spacer(Modifier.height(28.dp))
        listOf("Get clear answers and useful ideas", "Talk to Orbia or share an image", "Personalise answers around your interests").forEach { item ->
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(30.dp).background(Color(0xFFFFE5E7), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Check, null, tint = Red, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(item, color = Ink, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(36.dp))
        Button(onClick = onCreate, Modifier.fillMaxWidth().height(54.dp), colors = ButtonDefaults.buttonColors(containerColor = Red)) {
            Text("Get started · Create account", fontWeight = FontWeight.SemiBold)
        }
        TextButton(onClick = onSignIn, Modifier.fillMaxWidth()) { Text("Already have an account? Sign in", color = Red) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingScreen(initial: OnboardingDraft, onBack: () -> Unit, onContinue: (OnboardingDraft) -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    var fullName by remember { mutableStateOf(initial.fullName) }
    var nickname by remember { mutableStateOf(initial.nickname) }
    var nationality by remember { mutableStateOf(initial.nationality) }
    var bio by remember { mutableStateOf(initial.bio) }
    var interests by remember { mutableStateOf(initial.interests.toSet()) }
    var goal by remember { mutableStateOf(initial.learningGoal) }
    var style by remember { mutableStateOf(initial.responseStyle) }
    var length by remember { mutableStateOf(initial.answerLength) }
    val topics = listOf("Technology", "Business", "Education", "Coding", "Science", "Writing", "Design", "Finance", "Career", "Productivity", "Entertainment", "Personal growth")
    Column(Modifier.fillMaxSize().background(Color(0xFFF8F8F8)).verticalScroll(rememberScrollState()).padding(24.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (page == 0) onBack() else page-- }) { Icon(Icons.Outlined.ArrowBack, "Back", tint = Ink) }
            Spacer(Modifier.width(8.dp))
            Text("Set up your Orbia", color = Ink, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("${page + 1} of 3", color = Muted, fontSize = 12.sp)
        }
        LinearProgressIndicator(progress = { (page + 1) / 3f }, Modifier.fillMaxWidth().padding(vertical = 14.dp), color = Red, trackColor = Color(0xFFEADBDD))
        when (page) {
            0 -> {
                Text("Let’s get to know you.", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("Add a few details so Orbia can make your experience feel more personal.", color = Muted, lineHeight = 22.sp)
                Spacer(Modifier.height(22.dp))
                OutlinedTextField(fullName, { fullName = it }, Modifier.fillMaxWidth(), label = { Text("Your full name") }, singleLine = true)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(nickname, { nickname = it }, Modifier.fillMaxWidth(), label = { Text("What should Orbia call you?") }, singleLine = true)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(nationality, { nationality = it }, Modifier.fillMaxWidth(), label = { Text("Nationality (optional)") }, placeholder = { Text("e.g. Nigerian") }, singleLine = true)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(bio, { bio = it }, Modifier.fillMaxWidth(), label = { Text("A little about you (optional)") }, minLines = 2)
            }
            1 -> {
                Text("What are you into?", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("Choose a few topics you enjoy. You can change these later.", color = Muted, lineHeight = 22.sp)
                Spacer(Modifier.height(22.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    topics.forEach { topic ->
                        FilterChip(selected = topic in interests, onClick = {
                            interests = if (topic in interests) interests - topic else interests + topic
                        }, label = { Text(topic) })
                    }
                }
                Spacer(Modifier.height(20.dp))
                OutlinedTextField(goal, { goal = it }, Modifier.fillMaxWidth(), label = { Text("What would you like to achieve?") }, placeholder = { Text("e.g. Learn coding, grow my business…") }, minLines = 2)
            }
            else -> {
                Text("How should Orbia help?", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("Choose the response style that feels right. You can update it anytime.", color = Muted, lineHeight = 22.sp)
                Spacer(Modifier.height(22.dp))
                Text("Response style", color = Ink, fontWeight = FontWeight.SemiBold)
                listOf("friendly" to "Friendly and natural", "professional" to "Professional", "simple" to "Simple and direct", "detailed" to "Detailed and thorough").forEach { (value, label) ->
                    Row(Modifier.fillMaxWidth().clickable { style = value }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = style == value, onClick = { style = value }, colors = RadioButtonDefaults.colors(selectedColor = Red))
                        Text(label, color = Ink)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Answer length", color = Ink, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("short" to "Brief", "balanced" to "Balanced", "detailed" to "Detailed").forEach { (value, label) ->
                        FilterChip(selected = length == value, onClick = { length = value }, label = { Text(label) })
                    }
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = { if (page < 2) page++ else onContinue(OnboardingDraft(fullName, nickname, nationality, interests.toList(), goal, style, length, bio)) },
            Modifier.fillMaxWidth().height(52.dp),
            enabled = page != 0 || fullName.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = Red)
        ) { Text(if (page == 2) "Continue to create account" else "Continue") }
        if (page > 0) TextButton(onClick = { page-- }, Modifier.fillMaxWidth()) { Text("Back", color = Muted) }
    }
}
