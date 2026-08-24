# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build Commands

```bash
./gradlew assembleDebug          # Debug APK
./gradlew assembleRelease        # Release APK (minification disabled)
./gradlew test                   # Unit tests
./gradlew connectedAndroidTest   # Instrumented tests (requires device/emulator)
./gradlew lint                   # Lint checks
./gradlew clean                  # Clean build artifacts
```

- Compile SDK 36, Min SDK 24, Java 11
- Dependencies are centralized in `gradle/libs.versions.toml`

## Architecture

Single-module Android app (single Activity + foreground Service) for live radio streaming.

**Core components:**

- `MainActivity.kt` — Compose UI. Subscribes to `RadioService` state via `StateFlow` (collected with `collectAsState`). Sends `ACTION_PLAY` / `ACTION_STOP` intents to the service.
- `RadioService.kt` — Foreground service (media playback type). Owns an ExoPlayer (Media3 1.4.1) instance for HLS/HTTP stream playback. Exposes `_state: StateFlow<PlaybackState>` and `_songName: StateFlow<String>`. Polls the stream URL every 12 seconds with HTTP HEAD requests to read the `X-Song-Name` header for currently playing metadata. Auto-reconnects when the stream ends.
- `ui/theme/` — Material 3 dark color scheme; primary accent is RadioRed (`0xFFE53935`).

**Data flow:**

```
User tap → Intent (ACTION_PLAY/STOP) → RadioService
                                           ├─ ExoPlayer → stream URL
                                           └─ Coroutine (IO) → HEAD poll every 12s
                                                   ↓ X-Song-Name header
RadioService._state / ._songName (StateFlow)
        ↓ collectAsState
MainActivity Compose UI (playback state, song name, animations)
```

**Key patterns:**
- Service communicates state back to the UI through `StateFlow` fields (not bound service callbacks).
- Coroutines run on a `SupervisorJob` + `IO` dispatcher inside the service.
- All playback state transitions happen in an `ExoPlayer.Listener` override inside `RadioService`.
- Network cleartext is allowed only for `blog.jbearp.com` (see `res/xml/network_security_config.xml`).
