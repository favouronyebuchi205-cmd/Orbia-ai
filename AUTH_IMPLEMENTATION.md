# Authentication implementation

Email/password registration, email OTP verification, password sign-in, password recovery, and bearer-token chat requests use the Supabase Auth REST API. Store the access token using AndroidX EncryptedSharedPreferences. Authenticated chat calls pass `Authorization: Bearer <access_token>`; the Edge Function requires JWT verification.

The app must use the Supabase Auth email confirmation setting to deliver OTP codes. Password reset deep-link handling and refresh-token lifecycle are follow-up requirements before production release.


## AI providers
The chat screen supports Gemini, Groq and OpenRouter. The Android app sends the selected provider ID to the authenticated `orbia-chat` Edge Function. Provider API keys are stored only as Supabase Edge Function secrets: `GEMINI_API_KEY`, `GROQ_API_KEY`, and `OPENROUTER_API_KEY`. Claude/Anthropic is not part of the provider set.
