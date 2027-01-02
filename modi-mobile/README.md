# Orbia AI — Mobile feature port

This directory contains the complete Expo/React Native mobile implementation ported from the DevSpace repository into Orbia-ai. The existing native Kotlin Android app remains in `../app`; this is a separate, preserved mobile implementation so that its UI and platform modules are not lost during migration.

## Included
- Main mobile app shell, assistant/chat UI and local chat history
- Local memory controls and persistent on-device state
- Offline AI section and background voice task
- Assistant control center, device controls, messaging and screen-capture panels
- File explorer/editor and local workspace manager
- Agent planning/permission package and sandbox policy/runtime package
- Android background voice, wake service and screen/device-control modules
- iOS assistant and screen-capture modules
- Implementation roadmap and native/offline runtime notes

## Run
Requirements: Node.js 20.19+ and npm. From this directory:

```sh
npm install
npm run typecheck
npm run start --workspace @orbia/mobile
```

Android development build (requires Android SDK and a configured device/emulator):

```sh
npm run android --workspace @orbia/mobile
```

iOS requires macOS/Xcode for native build and device validation.

## Backend boundary
The Orbia Supabase project remains the backend source of truth. Existing Kotlin API/Edge Function integration is retained in the parent repository. The imported React Native assistant components still need their provider calls and authentication lifecycle wired to the Orbia API; the copied local chat state must not be mistaken for verified server-backed chat. Never place provider secret keys in this app.

## Honest validation status
The files are transferred, but no Android/iOS build or device test is claimed by this migration commit. Background microphone behavior, iOS extensions, offline model download/inference, and end-to-end authenticated AI chat require platform/device and backend verification before release.
