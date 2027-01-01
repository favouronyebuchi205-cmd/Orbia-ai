# Orbia AI

A lightweight Android-first AI chatbot powered by Google Gemini through a secure backend.

## Stack
- Kotlin + Jetpack Compose
- Supabase Edge Function as the server-side API proxy
- Google Gemini API; the key must remain a server-side secret

## Scope
General questions, clear explanations, writing help, education, simple maths, summarisation, translation and follow-up chat. Text chat comes first; voice and image questions follow after the core experience is validated.

## Security
Never embed the Gemini API key in the Android APK. The app calls the Orbia backend, which calls Gemini using a server-side secret.

## Build
Open in Android Studio with JDK 17 and Android SDK 35. Sync Gradle and run on an Android device or emulator.

## Status
Repository foundation created. Backend project selection, Gemini secret configuration, live API validation, CI builds and physical-device testing remain pending.

## Supabase backend
- Project: `orbia-ai`
- Region: `eu-west-1`
- Edge Function: `orbia-chat`
- Function source: `supabase/functions/orbia-chat/index.ts`
- Android calls `/functions/v1/orbia-chat`.

### Required secret
In Supabase Dashboard → Project Settings → Edge Functions → Secrets, add:
- Name: `GEMINI_API_KEY`
- Value: your Google AI Studio Gemini API key

Do not commit this value to GitHub or include it in the Android app. After setting the secret, invoke the deployed function with a test question. The function currently returns HTTP 503 until the secret is configured.
