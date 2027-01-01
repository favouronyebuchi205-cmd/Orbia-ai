package com.orbia.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbia.ai.data.ChatRequest
import com.orbia.ai.data.HistoryItem
import com.orbia.ai.data.OrbiaApiClient
import kotlinx.coroutines.launch

private val OrbiaRed = Color(0xFFD71928)
private val Ink = Color(0xFF171717)
private val Muted = Color(0xFF858585)
private data class ChatMessage(val user: Boolean, val text: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { OrbiaHome() }
    }
}

@Composable
private fun OrbiaHome() {
    var chatStarted by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf(listOf<ChatMessage>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun send() {
        val question = prompt.trim()
        if (question.isEmpty() || loading) return
        val previous = messages
        messages = previous + ChatMessage(true, question)
        prompt = ""
        chatStarted = true
        loading = true
        error = null
        scope.launch {
            try {
                val history = previous.map { HistoryItem(if (it.user) "user" else "assistant", it.text) }
                val response = OrbiaApiClient.service.sendMessage(ChatRequest(question, history))
                messages = messages + ChatMessage(false, response.reply)
            } catch (e: Exception) {
                error = "Couldn't reach Orbia AI. Check your connection or try again."
            } finally {
                loading = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFFF7F7F7))) {
        Row(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xFFFFDCDD), Color(0xFFF7F7F7))))
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(36.dp).background(OrbiaRed, CircleShape), contentAlignment = Alignment.Center) {
                Text("✳", color = Color.White, fontSize = 25.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Orbia AI", color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Text("Your everyday AI assistant", color = Muted, fontSize = 11.sp)
            }
        }

        if (!chatStarted) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.Center) {
                Text("Hi there,", color = Ink, fontSize = 18.sp)
                Spacer(Modifier.height(10.dp))
                Text("What would you like to explore today?", color = Ink, fontSize = 30.sp, lineHeight = 37.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(22.dp))
                Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Talk with your AI", fontWeight = FontWeight.SemiBold, color = Ink)
                        Spacer(Modifier.height(8.dp))
                        Text("Ask a question and get a clear, helpful answer.", color = Muted, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(20.dp))
                listOf("Explain something to me", "Help me with homework", "Write a professional message").forEach {
                    AssistChip(onClick = { prompt = it }, label = { Text(it) })
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                contentPadding = PaddingValues(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages) { message ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.user) Arrangement.End else Arrangement.Start) {
                        Surface(
                            color = if (message.user) Color(0xFFFFE5E7) else Color.White,
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text(message.text, Modifier.padding(14.dp), color = Ink, fontSize = 14.sp, lineHeight = 21.sp)
                        }
                    }
                }
                if (loading) item { Text("Orbia is thinking…", color = Muted, fontSize = 13.sp) }
                error?.let { problem -> item { Text(problem, color = OrbiaRed, fontSize = 12.sp) } }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(12.dp).background(Color.White, RoundedCornerShape(25.dp)).padding(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = prompt, onValueChange = { prompt = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ask anything…", color = Muted) },
                shape = RoundedCornerShape(20.dp), maxLines = 4,
                enabled = !loading
            )
            IconButton(
                onClick = { send() },
                enabled = prompt.isNotBlank() && !loading,
                modifier = Modifier.size(46.dp).background(OrbiaRed, CircleShape)
            ) { Icon(Icons.Outlined.Send, "Send", tint = Color.White) }
        }
    }
}
