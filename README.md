# Sentinel Agent — Autonomous Native Android AI Agent

[![Build Android APK](https://github.com/marothiaabhi/SentinelAgent/actions/workflows/build-apk.yml/badge.svg)](https://github.com/marothiaabhi/SentinelAgent/actions/workflows/build-apk.yml)
[![Latest Release](https://img.shields.io/github/v/release/marothiaabhi/SentinelAgent?label=APK%20Release)](https://github.com/marothiaabhi/SentinelAgent/releases/tag/latest)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

Sentinel Agent is a production-structured native Android application written in **Kotlin** and **Jetpack Compose (Material 3)** that monitors on-screen UI hierarchies via Android Accessibility Services, chains multi-step natural language commands across apps, and executes system-level gestures, UI actions, and device settings changes.

> **Download APK:** Grab the latest automated build from [Releases (`latest`)](https://github.com/marothiaabhi/SentinelAgent/releases/tag/latest) (Android 8.0+ / API 26+).

## Key Capabilities

### 1. Continuous Background Screen Monitoring (`service/`, `perception/`)
- **`SentinelAccessibilityService`**: Subscribes to window, content, focus, click, scroll, text, and notification events with configurable debounce throttling.
- **`UiTreeParser`**: Traverses `AccessibilityNodeInfo` trees with depth (`36`) and node (`320`) caps, semantic pruning, structure hashing, and pre-API 33 recycling.
- **`PrivacyRedactor`**: Automatically redacts password, OTP, PIN, CVV, and card fields, and completely suppresses UI tree parsing inside user-blocked packages (pre-configured with common password managers & wallets).
- **`ScreenStateStore`**: Reactive `StateFlow`/`SharedFlow` bus powering the live Screen Monitor inspector, overlay pill, and autonomous execution engine.

### 2. Hybrid NLP & Multi-Step Command Chaining (`nlp/`)
- **`LocalCommandParser` (Offline, Zero API Key)**: Splits compound instructions on `then`, `and then`, `after that`, `;`, `->`, and numbered lists while preserving quoted strings. Supports `{{clipboard}}`, `{{time}}`, and `{{date}}` placeholders, fuzzy app launching against installed launcher apps, UI clicks/long-press/double-tap/text entry, scroll-to-find, global navigation, device settings, and automatic risk tagging.
- **`GeminiCloudPlanner` (Optional Cloud LLM)**: Uses the **Gemini Interactions API** (`POST https://generativelanguage.googleapis.com/v1/interactions`) with `gemini-helium` (selectable: `gemini-helium`, `gemini-3.5-flash-lite`, `gemini-3.1-flash-lite`), `store = false` for screen privacy, and strict JSON `response_format` schemas for both upfront multi-step planning and closed-loop ReAct execution. API keys are stored inside `EncryptedSharedPreferences` backed by Android Keystore.
- **`NodeMatcher`**: Multi-strategy semantic element resolver scoring index, `viewId`, exact/prefix/substring text, `contentDescription`, hint text, and fuzzy token overlap.

### 3. System-Level Control & Safety (`control/`, `ui/overlay/`)
- **`GestureController`**: Smooth `dispatchGesture` synthesis for tap, double-tap, long-press, swipe, and interpolated drag with screen-bounds clamping and timeout protection.
- **`UiActionExecutor`**: Prefers native `AccessibilityNodeInfo.performAction` (walking up to clickable ancestors) and automatically falls back to coordinate gestures for custom canvas/Flutter/Compose views.
- **`SystemSettingsController`**: Controls screen brightness, auto-brightness, auto-rotate, media/ring/alarm/notification volume, ringer mode, Do Not Disturb, flashlight/torch, clipboard, app launching, and Android 10+ Settings Panels (`ACTION_WIFI`, `ACTION_INTERNET_CONNECTIVITY`, Bluetooth, Battery Saver, Display, Sound, Airplane, Location, Accessibility).
- **`AgentForegroundService` & `AgentOverlayController`**: Keeps multi-app workflows alive with persistent notification Pause/Resume & Stop actions plus a `TYPE_ACCESSIBILITY_OVERLAY` floating status pill and optional gesture ripple visual feedback.

### 4. Jetpack Compose Dashboard UI (`ui/`)
- **Agent (Command Center)**: Live monitoring pulse card, permission health strip, multi-step command composer, preview plan vs execute, inline high-risk confirmation gate, live execution timeline, and quick workflow cards.
- **Monitor**: Real-time Accessibility UI tree inspector with text search, Interactive/Editable filters, privacy-redaction indicators, one-tap LLM prompt context copy, and direct node tap testing.
- **Workflows & Audit**: Segmented view for reusable CRUD **Macros**, persisted SQLite **Runs** history (with re-run/delete), and **Audit Log**.
- **Settings**: Planner mode & encrypted Gemini API key with live test button, model picker, monitoring/overlay/delay sliders, safety & privacy blocklist manager, and system permissions checklist.

## Build & Test

Requires Android SDK (API 34) and JDK 17+.

```bash
gradle testDebugUnitTest
gradle assembleDebug
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`

Install on a connected device or emulator:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Permissions Note

- **Accessibility Service** (required for screen monitoring, UI clicks, gestures, and global navigation)
- **Modify System Settings** (optional, required for brightness and auto-rotate writes)
- **Do Not Disturb Access** (optional, required for silent ringer and DND toggles)
- **Notifications** (recommended for foreground execution controls)
- **Battery Optimization Exemption** (recommended for uninterrupted background monitoring)

> Android 10+ restricts silent toggling of Wi-Fi, Bluetooth, and Airplane mode directly from third-party apps; Sentinel opens the appropriate system Settings panel so the user or Accessibility workflow can complete the change safely.

## Contributing & Security

Contributions, bug reports, and feature ideas are welcome! Please read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a Pull Request. All changes to `main` are reviewed and approved by the maintainer before merging.

To report a security or privacy issue responsibly, see [SECURITY.md](SECURITY.md).

## License

Released under the [MIT License](LICENSE).
