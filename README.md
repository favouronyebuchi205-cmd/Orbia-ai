# Orbia AI

An Android-first AI chatbot with Gemini, Groq and OpenRouter routed through a secure Supabase backend.

## Stack
- Kotlin + Jetpack Compose
- Supabase Edge Function as the server-side API proxy
- Google Gemini, Groq and OpenRouter APIs; all provider keys remain server-side secrets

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
- `GEMINI_API_KEY` — Google AI Studio key
- `GROQ_API_KEY` — Groq console key
- `OPENROUTER_API_KEY` — OpenRouter key

Optional model overrides: `GEMINI_MODEL`, `GROQ_MODEL` (defaults to `llama-3.3-70b-versatile`), and `OPENROUTER_MODEL`.

Do not commit this value to GitHub or include it in the Android app. After setting the secret, invoke the deployed function with a test question. A provider returns HTTP 503 until its corresponding secret is configured. Select Gemini, Groq or OpenRouter in the chat composer.


## Provider key setup
- Gemini: https://aistudio.google.com/app/apikey
- Groq: https://console.groq.com/keys
- OpenRouter: https://openrouter.ai/settings/keys

Add each key as a Supabase Edge Function secret. Never paste provider keys into chat or commit them to this repository.
