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
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.orbia.ai.data.*
import kotlinx.coroutines.launch

private val Red=Color(0xFFD71928)
private val Ink=Color(0xFF171717)
private val Muted=Color(0xFF858585)
private data class ChatLine(val user:Boolean,val text:String)

class MainActivity:ComponentActivity(){
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  val key=MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
  val store=EncryptedSharedPreferences.create(this,"orbia_session",key,EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
  setContent { OrbiaRoot(store.getString("access",null),{v->if(v==null)store.edit().clear().apply() else store.edit().putString("access",v).apply()}) }
 }
}
@Composable private fun OrbiaRoot(initial:String?,save:(String?)->Unit){
 var token by remember { mutableStateOf(initial) }
 var email by remember { mutableStateOf("") }; var password by remember { mutableStateOf("") }; var code by remember { mutableStateOf("") }
 var mode by remember { mutableStateOf("signin") }; var verify by remember { mutableStateOf(false) }
 var busy by remember { mutableStateOf(false) }; var message by remember { mutableStateOf("") }
 val scope=rememberCoroutineScope()
 if(token.isNullOrBlank()){
  Column(Modifier.fillMaxSize().background(Color(0xFFF8F8F8)).padding(24.dp),verticalArrangement=Arrangement.Center){
   Box(Modifier.size(52.dp).background(Red,RoundedCornerShape(16.dp)),contentAlignment=Alignment.Center){Text("✳",color=Color.White,fontSize=30.sp)}
   Spacer(Modifier.height(24.dp));Text(if(verify)"Verify your email" else if(mode=="signup")"Create your account" else "Welcome back",fontSize=29.sp,fontWeight=FontWeight.Bold,color=Ink)
   Text(if(verify)"Enter the code sent to $email" else "Sign in to continue to Orbia AI.",color=Muted)
   Spacer(Modifier.height(22.dp))
   if(!verify){OutlinedTextField(email,{email=it},Modifier.fillMaxWidth(),label={Text("Email address")},singleLine=true);Spacer(Modifier.height(10.dp));OutlinedTextField(password,{password=it},Modifier.fillMaxWidth(),label={Text("Password")},visualTransformation=PasswordVisualTransformation(),singleLine=true)}
   else OutlinedTextField(code,{code=it},Modifier.fillMaxWidth(),label={Text("Verification code")},singleLine=true)
   if(message.isNotBlank()){Spacer(Modifier.height(8.dp));Text(message,color=Red,fontSize=12.sp)}
   Spacer(Modifier.height(16.dp))
   Button(onClick={scope.launch{busy=true;message="";try{
    if(verify){val r=OrbiaApiClient.service.verify(VerifyRequest(email.trim(),code.trim()));token=r.access_token?:error("Email verified. Please sign in.");save(token)}
    else if(mode=="signup"){OrbiaApiClient.service.signUp(AuthCredentials(email.trim(),password));verify=true;message="Check your email for the verification code."}
    else{val r=OrbiaApiClient.service.signIn(AuthCredentials(email.trim(),password));token=r.access_token?:error("No session returned.");save(token)}
   }catch(e:Exception){message=e.message?.take(180)?: "Please check your details and try again."}finally{busy=false}}},Modifier.fillMaxWidth().height(50.dp),enabled=!busy&&(if(verify)code.isNotBlank() else email.contains("@")&&password.length>=6),colors=ButtonDefaults.buttonColors(containerColor=Red)){
    if(busy)CircularProgressIndicator(Modifier.size(20.dp),color=Color.White) else Text(if(verify)"Verify email" else if(mode=="signup")"Create account" else "Sign in")
   }
   if(!verify){TextButton(onClick={mode=if(mode=="signup")"signin" else "signup";message=""}){Text(if(mode=="signup")"Already registered? Sign in" else "Create an account",color=Red)}
    TextButton(onClick={scope.launch{busy=true;try{OrbiaApiClient.service.recover(mapOf("email" to email.trim()));message="If the account exists, a reset email has been sent."}catch(_:Exception){message="Unable to request reset."}finally{busy=false}}}){Text("Forgot password?",color=Muted)}}
  }
 }else OrbiaChat(token!!,onSignOut={token=null;save(null)})
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun OrbiaChat(token:String,onSignOut:()->Unit){
 var drawer by remember{mutableStateOf(false)};var prompt by remember{mutableStateOf("")};var lines by remember{mutableStateOf(listOf<ChatLine>())};var recent by remember{mutableStateOf(listOf<Pair<String,List<ChatLine>>>())};var settings by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf("")}
 val scope=rememberCoroutineScope()
 fun newChat(){if(lines.isNotEmpty())recent=listOf((lines.firstOrNull{it.user}?.text?: "Conversation").take(40) to lines)+recent;lines=emptyList();prompt="";settings=false;drawer=false}
 ModalNavigationDrawer(drawerState=rememberDrawerState(DrawerValue.Closed),drawerContent={ModalDrawerSheet(Modifier.width(300.dp),drawerContainerColor=Color.White){
  Row(Modifier.fillMaxWidth().padding(18.dp),verticalAlignment=Alignment.CenterVertically){Box(Modifier.size(35.dp).background(Red,CircleShape),contentAlignment=Alignment.Center){Text("✳",color=Color.White)};Spacer(Modifier.width(10.dp));Text("Orbia AI",fontWeight=FontWeight.Bold,fontSize=19.sp)}
  NavigationDrawerItem(label={Text("New chat")},selected=false,onClick={newChat()},icon={Icon(Icons.Outlined.AddComment,null)},modifier=Modifier.padding(horizontal=10.dp))
  Text("RECENT CHATS",Modifier.padding(start=25.dp,top=24.dp,bottom=8.dp),fontSize=11.sp,color=Muted,fontWeight=FontWeight.Bold)
  if(recent.isEmpty())Text("Your recent chats appear here.",Modifier.padding(20.dp),color=Muted,fontSize=13.sp)
  recent.forEach{item->NavigationDrawerItem(label={Text(item.first,maxLines=1)},selected=false,onClick={lines=item.second;settings=false;drawer=false},icon={Icon(Icons.Outlined.ChatBubbleOutline,null)},modifier=Modifier.padding(horizontal=10.dp))}
  Spacer(Modifier.weight(1f))
  NavigationDrawerItem(label={Text("Settings")},selected=settings,onClick={settings=true;drawer=false},icon={Icon(Icons.Outlined.Settings,null)},modifier=Modifier.padding(horizontal=10.dp))
  NavigationDrawerItem(label={Text("Sign out")},selected=false,onClick=onSignOut,icon={Icon(Icons.Outlined.Logout,null)},modifier=Modifier.padding(horizontal=10.dp))
 }},gesturesEnabled=true){
 Scaffold(containerColor=Color(0xFFF7F7F7),topBar={TopAppBar(title={Column{Text(if(settings)"Settings" else "Orbia AI",fontWeight=FontWeight.SemiBold,color=Ink);Text("Your everyday AI assistant",fontSize=11.sp,color=Muted)}},navigationIcon={IconButton(onClick={drawer=true}){Icon(Icons.Outlined.Menu,null)}},colors=TopAppBarDefaults.topAppBarColors(containerColor=Color(0xFFFFE8E9)) )},bottomBar={if(!settings)Row(Modifier.fillMaxWidth().padding(10.dp).background(Color.White,RoundedCornerShape(22.dp)).padding(6.dp),verticalAlignment=Alignment.CenterVertically){
  OutlinedTextField(prompt,{prompt=it},Modifier.weight(1f),placeholder={Text("Ask anything…")},maxLines=4)
  IconButton(enabled=prompt.isNotBlank()&&!busy,onClick={val q=prompt.trim();val old=lines;lines=old+ChatLine(true,q);prompt="";busy=true;error="";scope.launch{try{val r=OrbiaApiClient.service.sendMessage("Bearer $token",ChatRequest(q,old.map{HistoryItem(if(it.user)"user" else "assistant",it.text)}));lines=lines+ChatLine(false,r.reply)}catch(_:Exception){error="Unable to reach Orbia. Check connection and API setup."}finally{busy=false}}},modifier=Modifier.size(45.dp).background(Red,CircleShape)){Icon(Icons.Outlined.Send,null,tint=Color.White)}
 }}){p->
 if(settings)Column(Modifier.fillMaxSize().padding(p).padding(22.dp)){Text("Settings",fontSize=25.sp,fontWeight=FontWeight.Bold);Text("Account and preferences",color=Muted);Spacer(Modifier.height(20.dp));OutlinedButton(onClick=onSignOut){Text("Sign out")}}
 else if(lines.isEmpty())Column(Modifier.fillMaxSize().padding(p).padding(24.dp),verticalArrangement=Arrangement.Center){Text("Hi there,",color=Ink);Text("What would you like to explore today?",fontSize=29.sp,lineHeight=36.sp,fontWeight=FontWeight.Bold,color=Ink);Spacer(Modifier.height(22.dp));Text("Ask a question and get a clear, helpful answer.",color=Muted);Spacer(Modifier.height(16.dp));listOf("Explain something to me","Help me with homework","Write a professional message").forEach{AssistChip(onClick={prompt=it},label={Text(it)})}}
 else LazyColumn(Modifier.fillMaxSize().padding(p).padding(horizontal=15.dp),contentPadding=PaddingValues(vertical=14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){items(lines){m->Row(Modifier.fillMaxWidth(),horizontalArrangement=if(m.user)Arrangement.End else Arrangement.Start){Surface(color=if(m.user)Color(0xFFFFE5E7)else Color.White,shape=RoundedCornerShape(17.dp)){Text(m.text,Modifier.padding(14.dp),color=Ink)}}};if(busy)item{Text("Orbia is thinking…",color=Muted)};if(error.isNotBlank())item{Text(error,color=Red)}}
 }}
}
