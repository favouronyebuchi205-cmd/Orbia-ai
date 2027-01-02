# Orbia AI feature parity and transfer audit

Audit baseline: 2027-01-02
Target repository: favouronyebuchi205-cmd/Orbia-ai
Source repository audited: favouronyebuchi205-cmd/Devspace
Target Supabase project: orbia-ai (sxaxwqberfocfqkceeaa)

## Scope and safety

Orbia AI is the destination for the Modi AI product. DevSpace also contains SABI AI functionality. Do not delete or overwrite the DevSpace repository, its SABI modules, packages, or shared functionality. Cleanup of Modi-specific branding/work is a separate final step after the Orbia implementation has been ported and verified.

The two repositories use different application stacks:
- Source: Expo SDK 54, React 19, React Native 0.81, TypeScript.
- Destination: Android native Kotlin, Jetpack Compose, Retrofit, Supabase.

This is a porting project, not a safe wholesale copy. Copying React Native screens into the Kotlin app without an Expo runtime and build configuration would not make them runnable.

## Verified destination inventory

- Android application entry point: app/src/main/java/com/orbia/ai/MainActivity.kt
- API client: app/src/main/java/com/orbia/ai/data/OrbiaApi.kt
- Supabase chat edge function: supabase/functions/orbia-chat/index.ts
- Auth implementation notes: AUTH_IMPLEMENTATION.md
- Android CI workflow: .github/workflows/android-ci.yml
- Supabase onboarding/profile migration: supabase/migrations/20270101140500_orbia_onboarding_profile_and_signup_fix.sql

The inspected Kotlin UI includes:
- Email sign-in and account creation paths.
- Email verification and password recovery/deep-link handling.
- Chat composer, conversation display, recent-chat navigation drawer.
- Settings screen with appearance, answer length, compact chat, notifications, sound, haptics, data reset and account sign-out controls.
- Provider selection for Gemini, Groq and OpenRouter.
- Image attachment, speech-to-text input and text-to-speech response.
- Conversation/message API methods and local encrypted session storage.

## Verified source inventory in DevSpace

- apps/mobile/App.tsx: Modi AI branding, local workspace/editor/file actions, local memory controls and app state.
- apps/mobile/src/ai/OfflineAISection.tsx: offline AI interface/runtime integration.
- apps/mobile/src/ai/backgroundVoiceTask.ts: background voice task.
- apps/mobile/src/control/AssistantControlCenter.tsx
- apps/mobile/src/control/DeviceControlPanel.tsx
- apps/mobile/src/control/FileExplorerPanel.tsx
- apps/mobile/src/control/IOSScreenCapturePanel.tsx
- apps/mobile/src/control/LocalAgentPanel.tsx
- apps/mobile/src/control/MessagingPanel.tsx
- apps/mobile/src/control/SandboxRunnerPanel.tsx
- apps/mobile/src/control/ScreenCapturePanel.tsx
- apps/mobile/src/control/SiriAssistantPanel.tsx
- apps/mobile/src/native/capabilities.ts
- apps/mobile/src/voice/speechSession.ts
- apps/mobile/modules/sabi-android-voice/*
- apps/mobile/modules/sabi-ios-assistant/*
- apps/mobile/modules/sabi-ios-capture/*
- apps/mobile/modules/sabi-screen-capture/*
- packages/agent/*
- packages/sandbox/*
- packages/shared/*

These source modules are mixed Modi/SABI/DevSpace code. They must be classified and adapted individually before any removal from DevSpace.

## Feature parity status

| Feature | Orbia destination evidence | Status |
|---|---|---|
| Main chat UI | Compose chat screen | Present; needs build/runtime validation |
| Navigation | Compose modal drawer, recent chats, settings | Present; needs UX and persistence validation |
| Settings | Compose SettingsScreen | Present; several controls are local preference toggles/placeholders |
| Authentication | Supabase Auth REST calls | Partial; full flow and edge cases need validation |
| Onboarding profile | API models and profile save calls | Partial; full onboarding UI/validation needs validation |
| Chat persistence | conversations/messages REST methods | Partial; sync/error handling needs validation |
| Provider APIs | Edge Function supports Gemini/Groq/OpenRouter | Present in source; live secrets/provider calls not verified |
| Image questions | Image attachment and Edge Function support | Present for supported providers; runtime not verified |
| Voice input/output | Android SpeechRecognizer and TextToSpeech | Basic foreground support present; background wake is not ported |
| Offline AI | No verified equivalent in Orbia tree | Missing |
| Full workspace/file manager/editor | No verified equivalent in Orbia tree | Missing |
| Agent planning/tool execution | No verified equivalent in Orbia tree | Missing |
| Sandbox execution | No verified equivalent in Orbia tree | Missing |
| Device actions and screen capture | No verified Orbia implementation | Missing; do not port without permission/privacy redesign |
| iOS app | No verified iOS target in Orbia tree | Missing |
| Full CI/build verification | Workflow exists; no fresh CI result in this audit | Pending |

## Implementation plan and acceptance criteria

1. Stabilise the destination baseline:
   - Confirm Gradle wrapper, CI and Kotlin compilation.
   - Resolve compiler/lint/test failures before adding features.
   - Confirm Supabase URL/project ref points only to sxaxwqberfocfqkceeaa.
2. Finish authentication/onboarding:
   - Full registration fields, password strength and confirmation, six-digit OTP, resend, profile save only after verification, returning-user sign-in, password reset and refresh-token lifecycle.
   - Verify RLS and ownership for profiles, preferences, conversations and messages.
3. Finish chat/navigation/settings:
   - Reliable conversation creation, reload, rename/delete, error/retry, provider status, accessible navigation and persistent settings.
   - Implement settings controls rather than leaving inert placeholder rows.
4. Port safe Modi features:
   - Local memory with explicit controls and privacy boundaries.
   - File manager/editor/preview and bounded project workspace, redesigned in Compose or an explicitly supported embedded runtime.
   - Offline inference only after model size, device compatibility and memory limits are measured.
5. Port agent/sandbox only with security controls:
   - Explicit tool registry, user approval for sensitive actions, bounded inputs/outputs, cancellation and audit log.
   - Do not describe a local file workspace as isolated execution. Real isolation requires a separately verified execution boundary.
6. Voice and platform support:
   - Foreground speech first; background wake requires platform-specific service/permission/battery review and physical-device tests.
   - iOS requires a separate iOS implementation and Apple signing/test access.
7. Validation:
   - Run Gradle unit tests, lint and assemble tasks; inspect CI results.
   - Test auth and chat against the Orbia Supabase project with configured provider secrets.
   - Test on a physical Android device. Record untested platform/device blockers honestly.
8. DevSpace cleanup:
   - Only after the above parity is verified, remove Modi-only identity/branding changes from DevSpace.
   - Preserve all SABI AI modules, packages, docs and working features. Do not delete the repository.

## Current limitations

This audit confirms source presence, not successful compilation, production readiness, live API availability, or physical-device behaviour. No provider secrets, user credentials, signing credentials or physical devices are assumed available. Do not mark a feature complete without the relevant test evidence.
