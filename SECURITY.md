# Security Policy

## Reporting a Vulnerability

Please do **not** post API keys, credentials, private screen captures, or exploitable security vulnerabilities in public Issues or Pull Requests.

If you discover a security or privacy issue in **Sentinel Agent** (for example, a bypass in `PrivacyRedactor`, Accessibility overlay abuse, or API key storage concern):

1. Open a private security advisory via the repository's **Security** tab (**Report a vulnerability**), if enabled.
2. Otherwise, open a minimal issue asking the maintainer for a private contact channel without sharing exploit details publicly.

## Security Notes

- Gemini API keys entered in the app are stored locally via `EncryptedSharedPreferences` backed by Android Keystore, with `store = false` on Gemini Interactions API requests.
- `app/build.gradle.kts` currently configures the `release` build type to use `signingConfigs.getByName("debug")`. For public production distribution, maintain a private release keystore outside git (for example, via GitHub Actions Secrets).
- Never commit `.env`, `local.properties`, `*.jks`, `*.keystore`, or `google-services.json` files.
