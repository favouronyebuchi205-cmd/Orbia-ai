import React, { useEffect, useState } from "react";
import AsyncStorage from "@react-native-async-storage/async-storage";
import { Alert, KeyboardAvoidingView, Platform, SafeAreaView, ScrollView, StatusBar, StyleSheet, Text, TextInput, TouchableOpacity, View } from "react-native";
import * as Speech from "expo-speech";
import { getSession, signIn, signUp, verifySignup, sendReset, askModi, clearSession, type ModiSession } from "./src/lib/orbia";
import { ExpoSpeechRecognitionModule, useSpeechRecognitionEvent } from "expo-speech-recognition";

type Message = { id: string; role: "user" | "assistant"; content: string };
const HISTORY_KEY = "orbia.chat-history.v2";
const RED = "#F0182D";
const BG = "#08090B";
const PANEL = "#141619";

export default function App() {
  const [screen, setScreen] = useState<"home" | "chat" | "voice">("home");
  const [messages, setMessages] = useState<Message[]>([]);
  const [draft, setDraft] = useState("");
  const [listening, setListening] = useState(false);
  const [transcript, setTranscript] = useState("");
  const [speaking, setSpeaking] = useState(false);
  const [session, setSession] = useState<ModiSession | null>(null);
  const [authMode, setAuthMode] = useState<"signin" | "signup" | "verify">("signin");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [verificationCode, setVerificationCode] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [provider, setProvider] = useState("gemini");

  useEffect(() => { void AsyncStorage.getItem(HISTORY_KEY).then(v => { if (v) setMessages(JSON.parse(v)); }).catch(() => undefined); void getSession().then(setSession); }, []);
  useEffect(() => { void AsyncStorage.setItem(HISTORY_KEY, JSON.stringify(messages)).catch(() => undefined); }, [messages]);
  useSpeechRecognitionEvent("start", () => setListening(true));
  useSpeechRecognitionEvent("end", () => setListening(false));
  useSpeechRecognitionEvent("result", e => {
    const text = e.results[0]?.transcript ?? "";
    setTranscript(text);
    if (e.isFinal) setDraft(text);
  });
  useSpeechRecognitionEvent("error", e => { setListening(false); Alert.alert("Voice input", e.message || "Speech recognition is unavailable."); });

  const startListening = async () => {
    try {
      const permission = await ExpoSpeechRecognitionModule.requestPermissionsAsync();
      if (!permission.granted) { Alert.alert("Microphone permission", "Allow microphone access to speak to Modi AI."); return; }
      setTranscript("");
      ExpoSpeechRecognitionModule.start({ lang: "en-US", interimResults: true, continuous: false, requiresOnDeviceRecognition: false, addsPunctuation: true });
    } catch { Alert.alert("Voice input unavailable", "Speech recognition could not be started on this device."); }
  };
  const stopListening = () => { try { ExpoSpeechRecognitionModule.stop(); } catch { setListening(false); } };
  const send = async (text = draft) => {
    const value = text.trim();
    if (!value) return;
    const prior = messages.map(m => ({ role: m.role, text: m.content }));
    setMessages(items => [...items, { id: String(Date.now()), role: "user", content: value }]);
    setDraft(""); setTranscript(""); setScreen("chat"); setBusy(true); setError("");
    try {
      if (!session) throw new Error("Please sign in to use Modi AI.");
      const result = await askModi(session, value, prior, provider);
      setMessages(items => [...items, { id: String(Date.now() + 1), role: "assistant", content: result.reply }]);
    } catch (e) { setError(e instanceof Error ? e.message : "Could not reach Modi AI. Please try again."); }
    finally { setBusy(false); }
  };
  const speakLast = () => {
    const last = [...messages].reverse().find(m => m.role === "assistant");
    if (!last) { Alert.alert("No reply yet", "Modi AI's spoken replies will be available when online chat is connected."); return; }
    setSpeaking(true);
    Speech.speak(last.content, { onDone: () => setSpeaking(false), onStopped: () => setSpeaking(false), onError: () => setSpeaking(false) });
  };
  const recent = messages.filter(m => m.role === "user").slice(-3).reverse();

  if (!session) return <SafeAreaView style={s.safe}><StatusBar barStyle="light-content" backgroundColor={BG}/><View style={s.authPage}><View style={s.brandMark}><Text style={s.brandMarkText}>M</Text></View><Text style={s.authTitle}>{authMode === "verify" ? "Verify your email" : authMode === "signup" ? "Create your account" : "Welcome back"}</Text><Text style={s.muted}>{authMode === "verify" ? "Enter the six-digit code sent to your email." : "Sign in to continue to Modi AI."}</Text>{authMode !== "verify" ? <><TextInput value={email} onChangeText={setEmail} placeholder="Email address" placeholderTextColor="#777" autoCapitalize="none" keyboardType="email-address" style={s.authInput}/><TextInput value={password} onChangeText={setPassword} placeholder="Password" placeholderTextColor="#777" secureTextEntry style={s.authInput}/></> : <TextInput value={verificationCode} onChangeText={setVerificationCode} placeholder="6-digit verification code" placeholderTextColor="#777" keyboardType="number-pad" style={s.authInput}/>}<Text style={s.error}>{error}</Text><TouchableOpacity disabled={busy} style={s.authButton} onPress={async()=>{setBusy(true);setError("");try{if(authMode==="signup"){await signUp(email.trim(),password);setAuthMode("verify");}else if(authMode==="verify"){const result=await verifySignup(email.trim(),verificationCode.trim());if(result.access_token)setSession(result);else{setAuthMode("signin");setError("Email verified. Please sign in.");}}else{setSession(await signIn(email.trim(),password));}}catch(e){setError(e instanceof Error?e.message:"Authentication failed.");}finally{setBusy(false);}}}><Text style={s.authButtonText}>{busy?"Please wait…":authMode==="verify"?"Verify email":authMode==="signup"?"Create account":"Sign in"}</Text></TouchableOpacity>{authMode==="signin"? <><TouchableOpacity onPress={()=>setAuthMode("signup")}><Text style={s.authLink}>Create an account</Text></TouchableOpacity><TouchableOpacity onPress={async()=>{try{await sendReset(email.trim());setError("Password reset email sent.");}catch(e){setError(e instanceof Error?e.message:"Could not send reset email.");}}}><Text style={s.authLink}>Forgot password?</Text></TouchableOpacity></>:<TouchableOpacity onPress={()=>setAuthMode("signin")}><Text style={s.authLink}>Back to sign in</Text></TouchableOpacity>}</View></SafeAreaView>;
  return <SafeAreaView style={s.safe}>
    <StatusBar barStyle="light-content" backgroundColor={BG}/>
    {screen === "home" ? <ScrollView contentContainerStyle={s.page}>
      <View style={s.top}><View style={s.brandMark}><Text style={s.brandMarkText}>M</Text></View><View style={{flex:1}}><Text style={s.brand}>MODI AI</Text><Text style={s.muted}>Your AI, ready when you are.</Text></View><TouchableOpacity style={s.circle} onPress={()=>Alert.alert("Modi AI settings","Choose your AI provider",[{text:"Gemini",onPress:()=>setProvider("gemini")},{text:"Groq",onPress:()=>setProvider("groq")},{text:"OpenRouter",onPress:()=>setProvider("openrouter")},{text:"Sign out",style:"destructive",onPress:async()=>{await clearSession();setSession(null);}}])}><Text style={s.circleText}>⚙</Text></TouchableOpacity></View>
      <Text style={s.hello}>Hi, there.</Text><Text style={s.headline}>How can I assist you today?</Text>
      <View style={s.tiles}>
        <TouchableOpacity style={[s.tile,s.tileWide]} onPress={() => { setMessages([]); setScreen("chat"); }}><Text style={s.tileIcon}>◉</Text><Text style={s.tileTitle}>Start New Chat</Text><Text style={s.tileHint}>Ask anything, explore ideas</Text><Text style={s.arrow}>↗</Text></TouchableOpacity>
        <TouchableOpacity style={s.tile} onPress={() => setScreen("voice")}><Text style={s.tileIcon}>◖))</Text><Text style={s.tileTitle}>Start Speaking</Text><Text style={s.tileHint}>Talk naturally with Modi</Text><View style={s.redDot}/></TouchableOpacity>
        <TouchableOpacity style={s.tile} onPress={() => Alert.alert("Image search", "Image questions will be enabled with the online image-upload connection.")}><Text style={s.tileIcon}>▧</Text><Text style={s.tileTitle}>Search by image</Text><Text style={s.tileHint}>Ask about a picture</Text><View style={s.redDot}/></TouchableOpacity>
      </View>
      <View style={s.sectionRow}><Text style={s.section}>RECENT SEARCH</Text><TouchableOpacity onPress={() => setScreen("chat")}><Text style={s.seeAll}>See all</Text></TouchableOpacity></View>
      {recent.length ? recent.map(m => <TouchableOpacity key={m.id} style={s.recent} onPress={() => { setDraft(m.content); setScreen("chat"); }}><Text style={s.recentIcon}>◌</Text><Text numberOfLines={2} style={s.recentText}>{m.content}</Text><Text style={s.chevron}>›</Text></TouchableOpacity>) : ["Can you give me some design ideas for a fashion website?","Can you help me with Python code for web scraping?","I need a landing page. Can you help me?"].map((v,i) => <TouchableOpacity key={i} style={s.recent} onPress={() => { setDraft(v); setScreen("chat"); }}><Text style={s.recentIcon}>◌</Text><Text style={s.recentText}>{v}</Text><Text style={s.chevron}>›</Text></TouchableOpacity>)}
      <Text style={s.footer}>MODI AI · MADE TO THINK WITH YOU</Text>
    </ScrollView> : screen === "voice" ? <View style={s.voicePage}>
      <View style={s.voiceTop}><TouchableOpacity style={s.circle} onPress={() => { stopListening(); Speech.stop(); setScreen("home"); }}><Text style={s.circleText}>×</Text></TouchableOpacity><Text style={s.voiceTitle}>Speaking to Modi AI</Text><TouchableOpacity style={s.circle} onPress={() => Alert.alert("Voice conversation","Speak naturally. Tap the microphone to start or stop listening.")}><Text style={s.circleText}>···</Text></TouchableOpacity></View>
      <Text style={s.listeningText}>{listening ? "I'm listening..." : speaking ? "Speaking..." : "Go ahead, I'm listening..."}</Text>
      <View style={s.orbOuter}><View style={s.orbMid}><View style={s.orbCore}/></View></View>
      <Text style={s.voiceTranscript}>{transcript || "Ask me anything. I'll do my best to help."}</Text>
      <View style={s.voiceControls}><TouchableOpacity style={s.voiceSide} onPress={() => setScreen("chat")}><Text style={s.controlGlyph}>▤</Text></TouchableOpacity><TouchableOpacity style={[s.mic,{backgroundColor:listening?RED:"#292B30"}]} onPress={listening ? stopListening : startListening}><Text style={s.micGlyph}>{listening ? "■" : "🎙"}</Text></TouchableOpacity><TouchableOpacity style={s.voiceSide} onPress={() => { stopListening(); setScreen("home"); }}><Text style={s.controlGlyph}>×</Text></TouchableOpacity></View>
      {transcript.trim() ? <TouchableOpacity style={s.sendVoice} onPress={() => send(transcript)}><Text style={s.sendVoiceText}>Send to Modi AI ↗</Text></TouchableOpacity> : null}
    </View> : <KeyboardAvoidingView style={s.chatPage} behavior={Platform.OS === "ios" ? "padding" : undefined}>
      <View style={s.chatTop}><TouchableOpacity style={s.circle} onPress={() => setScreen("home")}><Text style={s.circleText}>‹</Text></TouchableOpacity><Text style={s.voiceTitle}>Modi AI</Text><TouchableOpacity style={s.circle} onPress={() => Alert.alert("New chat","Start a fresh conversation?",[{text:"Cancel"},{text:"New chat",onPress:()=>setMessages([])}])}><Text style={s.circleText}>＋</Text></TouchableOpacity></View>
      <ScrollView contentContainerStyle={s.chatList}>{messages.length ? messages.map(m => <View key={m.id} style={[s.bubble,m.role==="user"?s.userBubble:s.aiBubble]}><Text style={s.bubbleRole}>{m.role==="user"?"YOU":"MODI AI"}</Text><Text style={s.bubbleText}>{m.content}</Text></View>) : <View style={s.emptyChat}><Text style={s.emptyTitle}>What would you like to explore?</Text><Text style={s.muted}>Ask a question or start a voice conversation.</Text></View>}</ScrollView>
      {busy ? <Text style={s.muted}>Modi AI is thinking…</Text> : null}{error ? <Text style={s.error}>{error}</Text> : null}<View style={s.composer}><TouchableOpacity style={s.attach} onPress={() => Alert.alert("Image input","Image upload is not connected yet.")}><Text style={s.attachText}>＋</Text></TouchableOpacity><TextInput value={draft} onChangeText={setDraft} placeholder="Message Modi AI..." placeholderTextColor="#777" style={s.input} multiline/><TouchableOpacity style={s.sendButton} onPress={()=>send()}><Text style={s.sendButtonText}>↑</Text></TouchableOpacity><TouchableOpacity style={s.attach} onPress={()=>setScreen("voice")}><Text style={s.attachText}>🎙</Text></TouchableOpacity></View>
      <TouchableOpacity onPress={speakLast} style={s.speakReply}><Text style={s.speakReplyText}>{speaking?"Speaking…":"Read latest reply aloud"}</Text></TouchableOpacity>
    </KeyboardAvoidingView>}
  </SafeAreaView>;
}

const s=StyleSheet.create({
 safe:{flex:1,backgroundColor:BG},authPage:{flex:1,justifyContent:"center",padding:26},authTitle:{color:"#FFF",fontSize:27,fontWeight:"800",marginTop:26,marginBottom:8},authInput:{backgroundColor:PANEL,color:"#FFF",borderRadius:13,paddingHorizontal:15,paddingVertical:14,marginTop:12,borderWidth:1,borderColor:"#292B30"},authButton:{backgroundColor:RED,padding:15,borderRadius:14,alignItems:"center",marginTop:18},authButtonText:{color:"#FFF",fontWeight:"800"},authLink:{color:"#FF6978",textAlign:"center",marginTop:18,fontSize:12},error:{color:"#FF6978",fontSize:11,marginTop:8},page:{padding:22,paddingTop:16,paddingBottom:36},top:{flexDirection:"row",alignItems:"center",gap:12,marginBottom:42},brandMark:{width:42,height:42,borderRadius:14,backgroundColor:RED,alignItems:"center",justifyContent:"center"},brandMarkText:{color:"white",fontWeight:"900",fontSize:23},brand:{color:"#FFF",fontSize:14,fontWeight:"900",letterSpacing:2},muted:{color:"#92949B",fontSize:11,marginTop:4},circle:{width:42,height:42,borderRadius:22,backgroundColor:"#202226",alignItems:"center",justifyContent:"center"},circleText:{color:"#FFF",fontSize:25},hello:{color:"#B8BBC2",fontSize:13},headline:{color:"#FFF",fontSize:25,fontWeight:"700",marginTop:5,marginBottom:23},tiles:{flexDirection:"row",flexWrap:"wrap",gap:10},tile:{width:"48%",minHeight:155,backgroundColor:PANEL,borderWidth:1,borderColor:"#27292E",borderRadius:18,padding:14,position:"relative"},tileWide:{width:"100%",minHeight:132},tileIcon:{color:"#FF5365",fontSize:22,marginBottom:16},tileTitle:{color:"#F8F8FA",fontSize:14,fontWeight:"700"},tileHint:{color:"#858891",fontSize:10,marginTop:6},arrow:{position:"absolute",right:15,bottom:14,color:RED,fontSize:21},redDot:{position:"absolute",right:14,bottom:14,width:9,height:9,borderRadius:5,backgroundColor:RED},sectionRow:{flexDirection:"row",justifyContent:"space-between",alignItems:"center",marginTop:32,marginBottom:11},section:{color:"#92949B",fontSize:10,fontWeight:"800",letterSpacing:1.4},seeAll:{color:"#F45A68",fontSize:11},recent:{flexDirection:"row",alignItems:"center",gap:11,backgroundColor:"#15171A",borderRadius:12,padding:12,marginBottom:8},recentIcon:{color:"#AEB1B8",fontSize:17},recentText:{color:"#D4D5D9",fontSize:11,flex:1},chevron:{color:"#7C7F87",fontSize:20},footer:{color:"#686B73",fontSize:9,letterSpacing:1,textAlign:"center",marginTop:32},voicePage:{flex:1,padding:22,justifyContent:"space-between"},voiceTop:{flexDirection:"row",alignItems:"center",justifyContent:"space-between"},voiceTitle:{color:"#F5F5F6",fontSize:13,fontWeight:"600"},listeningText:{color:"#D1D2D6",textAlign:"center",fontSize:13,marginTop:24},orbOuter:{alignSelf:"center",width:220,height:220,borderRadius:110,borderWidth:3,borderColor:"#8B0718",backgroundColor:"#19070B",alignItems:"center",justifyContent:"center",shadowColor:RED,shadowOpacity:0.8,shadowRadius:35,elevation:20},orbMid:{width:170,height:170,borderRadius:85,borderWidth:4,borderColor:RED,alignItems:"center",justifyContent:"center",transform:[{rotate:"-25deg"}]},orbCore:{width:112,height:112,borderRadius:56,backgroundColor:"#2A0710",borderWidth:2,borderColor:"#FF4056"},voiceTranscript:{color:"#F2F2F3",fontSize:18,fontWeight:"600",lineHeight:27,textAlign:"center",paddingHorizontal:10,minHeight:85},voiceControls:{flexDirection:"row",alignItems:"center",justifyContent:"space-between",paddingHorizontal:18,marginBottom:12},voiceSide:{width:48,height:48,borderRadius:24,backgroundColor:"#202226",alignItems:"center",justifyContent:"center"},controlGlyph:{color:"#E6E7EA",fontSize:22},mic:{width:68,height:68,borderRadius:34,alignItems:"center",justifyContent:"center"},micGlyph:{fontSize:24,color:"#FFF"},sendVoice:{alignSelf:"center",backgroundColor:RED,paddingHorizontal:24,paddingVertical:13,borderRadius:24},sendVoiceText:{color:"#FFF",fontWeight:"700",fontSize:12},chatPage:{flex:1,paddingHorizontal:16,paddingTop:12,paddingBottom:8},chatTop:{flexDirection:"row",alignItems:"center",justifyContent:"space-between"},chatList:{flexGrow:1,paddingVertical:18},emptyChat:{flex:1,alignItems:"center",justifyContent:"center",minHeight:300},emptyTitle:{color:"#F5F5F6",fontSize:21,fontWeight:"700",marginBottom:8},bubble:{padding:14,borderRadius:15,marginBottom:12,maxWidth:"88%"},userBubble:{alignSelf:"flex-end",backgroundColor:"#35141A"},aiBubble:{alignSelf:"flex-start",backgroundColor:PANEL},bubbleRole:{color:"#FF6878",fontSize:9,fontWeight:"800",marginBottom:7},bubbleText:{color:"#F1F1F3",fontSize:14,lineHeight:21},composer:{flexDirection:"row",alignItems:"center",gap:7,backgroundColor:"#17191D",borderRadius:24,paddingHorizontal:9,paddingVertical:7,borderWidth:1,borderColor:"#2C2E33"},attach:{width:34,height:38,alignItems:"center",justifyContent:"center"},attachText:{color:"#D8D9DC",fontSize:19},input:{flex:1,color:"#FFF",fontSize:13,maxHeight:110,paddingVertical:7},sendButton:{width:35,height:35,borderRadius:18,backgroundColor:RED,alignItems:"center",justifyContent:"center"},sendButtonText:{color:"#FFF",fontSize:20,fontWeight:"800"},speakReply:{alignSelf:"center",padding:10},speakReplyText:{color:"#A5A7AD",fontSize:10}
});
