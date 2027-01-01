# Androbi (एंड्रोबी) — ChatGPT-Style Autonomous Android AI Agent

**Androbi v2.0** combines a **ChatGPT-grade conversational AI interface** (multi-turn threads, Markdown & code blocks, voice STT/TTS, bilingual Hindi/Hinglish/English support) with an **autonomous Android Accessibility agent** that continuously monitors your screen and executes multi-step actions across apps.

## Comparison: ChatGPT vs v1.0.1 vs Androbi v2.0

| Feature | ChatGPT Mobile App | v1.0.1 | **Androbi v2.0** |
|---|---|---|---|
| **Conversational UI** | Clean chat feed, floating pill composer, slide-out history drawer | Form dashboard + bottom tabs | **ChatGPT-style chat bubbles, floating pill bar, `ModalNavigationDrawer` thread history** |
| **Multi-turn Memory** | Persistent chat threads | Single-run history | **SQLite `chat_threads` & `chat_messages` (New Chat, resume, delete)** |
| **Formatting** | Markdown, bold, bullets, code blocks with Copy | Plain text | **Native Compose `MarkdownText` with syntax cards & one-tap Copy** |
| **Voice Mode** | Mic input & Read Aloud | None | **Native Android `SpeechRecognizer` (EN/HI/Hinglish) + `TextToSpeech` playback** |
| **Live Screen Vision & Control** | No direct Android Accessibility control | Strong UI tree + gestures | **Continuous `AccessibilityService` monitoring + Screen Eye context toggle + collapsible Action Steps inside chat** |
| **Hindi & Hinglish** | Native | English-only | **Built-in bilingual router (`settings kholo`, `torch jalao`, `screen pe kya hai?`, etc.) + Gemini cloud replies** |

## Core Architecture

- **Chat & Drawer UI (`ui/`)**: `ChatAgentScreen`, `MarkdownText`, `MainActivity` (`ModalNavigationDrawer` + Tools: `Live Screen Monitor`, `Macros & Audit`, `Settings & API Key`).
- **Voice (`control/VoiceAssistantController.kt`)**: Zero-SDK-bloat native STT (`en-IN` recognizing English/Hinglish/Hindi) & TTS read-aloud.
- **Hybrid AI Brain (`nlp/`)**:
  - `ConversationalRouter`: Classifies `CHAT`, `SCREEN_QA`, and `AUTOMATION`, normalizes Hinglish/Hindi commands, and provides smart offline replies.
  - `GeminiCloudPlanner`: Calls the Gemini Interactions API (`POST /v1/interactions`, `gemini-helium`, `store = false`) with structured JSON `{ mode, reply_text, steps }`.
  - `LocalCommandParser` & `NodeMatcher`: Deterministic offline multi-step chaining and semantic UI element matching.
- **Perception & Privacy (`perception/`, `service/`)**: `SentinelAccessibilityService` (multi-window `refresh()` fallback, retries, debounce), `UiTreeParser` (OEM-safe visibility traversal), `PrivacyRedactor` (auto-redacts passwords/OTPs/cards & blocked banking/vault apps).
- **System Control (`control/`)**: `GestureController`, `UiActionExecutor`, `SystemSettingsController` (brightness, auto-rotate, volume, ringer, DND, flashlight, Settings Panels, App Info shortcut for Android 13+ Restricted Settings), `AgentForegroundService`, `AgentOverlayController`.

## Build & Download

```bash
gradle testDebugUnitTest assembleRelease --no-daemon
```

- Automated GitHub Actions workflow builds & publishes `Androbi.apk` to the **`latest`** GitHub Release on every push to `main` or manual **Run Workflow** trigger.
- Application ID remains `com.sentinel.agent` for seamless in-place upgrades over `v1.0.x`.

## License & Security

- Licensed under the [MIT License](LICENSE).
- Contributions are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md).
- To report a security issue, see [SECURITY.md](SECURITY.md).
