# Bablu — Voice-First Personal AI Assistant

**Tagline:** *"Bolo. Ho jayega."*

Bablu (customizable `{assistant_name}`) is an offline-resilient, voice-first Android assistant built with Kotlin, Jetpack Compose, Material 3, Room, DataStore, WorkManager, and AndroidKeyStore AES-GCM encryption. Designed for Android 10+ devices (e.g., Realme 5s / 4 GB RAM).

## Implemented Phases
- **Phase 1 — Core Voice, BYOK & Developer Terminal**:
  - First-run *"Mujhe kya naam doge?"* personalization, 3 launcher `activity-alias` presets (`Bablu`, `Noor`, `Sathi`), and custom animated Orb (`idle`, `listening`, `thinking`, `speaking`, `offline`).
  - Encrypted BYOK routing across Gemini, OpenAI, Claude, and Custom/OpenJarvis Home Server URL with 70%/90%/100% monthly token alerts.
  - Owner-only Developer > Terminal with sandboxed shell, Termux `RUN_COMMAND` bridge, GitHub Repo inspector, and `BiometricPrompt`/PIN gate.
- **Phase 2 — Geofencing, Call Screening & Notification Silence**:
  - Live `GeofencingClient` transitions (`Ghar`, `Masjid`, `Office`, `Custom`) with DND, media volume, and rule notifications.
  - `CallScreeningService` call handling + Masjid auto-reply SMS (`"Abhi {owner_name} busy hain / namaz padh rahe hain. Baad mein baat karenge."`).
  - `NotificationListenerService` silence + buffered notification summary.
- **Phase 3 — SAF Files, Accessibility, Offline Mini-Model & Scheduled Briefings**:
  - Zero-permission Storage Access Framework (`OpenDocumentTree`, `PickVisualMedia`, `OpenDocument`) for searching, summarizing, and sharing photos/files.
  - Optional sideload `AccessibilityService` for WhatsApp Send automation gated behind a strict 30s single-use TTL after confirmation.
  - `WorkManager` daily **Morning Briefing & Scheduled Tasks** plus on-device `OfflineMiniModel` intent classifier and offline STT preference (`EXTRA_PREFER_OFFLINE`).
  - Optional Home-Server `rea-video` breakdown skill with strict policy enforcement against face recognition, person lookup, and dossiers.

## Build & Test
```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

## Realme / ColorOS Setup
1. Open **Settings > Permissions & ColorOS Guide** inside the app.
2. Enable **Autostart / Allow background activity**, set **Battery Optimization** to **No restrictions**, and lock the app in **Recents** if using always-on wake word.

## License & Attributions
- `open-jarvis/openjarvis` (Apache-2.0): local-first router & home server architecture inspiration.
- `JuneYaooo/rea-video` (Apache-2.0): optional Phase 3 home-server video breakdown concept.
- `affaan-m/ECC` & `morluto/rea` (MIT): dev workflow patterns.
