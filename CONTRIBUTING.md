# Contributing to Sentinel Agent

Thank you for your interest in contributing to **Sentinel Agent**! Everyone is welcome to view the code, open issues, comment on ideas, and propose edits or cleanups through **Pull Requests**.

> All changes to `main` are reviewed and approved by the repository maintainer before merging.

## How to Propose Changes

1. **Fork** this repository to your GitHub account.
2. **Create a branch** from `main`:
   ```bash
   git checkout -b feat/your-change-name
   ```
3. **Make your changes** cleanly and keep edits focused on one topic.
4. **Run unit tests and build locally** (requires JDK 17+ and Android SDK API 34):
   ```bash
   gradle testDebugUnitTest
   gradle assembleDebug
   ```
5. **Never commit secrets**: do not include API keys, `local.properties`, keystores (`*.jks`, `*.keystore`), or `google-services.json`.
6. **Commit and push** to your fork, then open a **Pull Request** against `main` using the PR template.

## Reporting Bugs & Requesting Features

- Use the [Bug Report](../../issues/new?template=bug_report.yml) template for crashes, accessibility issues, or unexpected behavior.
- Use the [Feature Request](../../issues/new?template=feature_request.yml) template to suggest new commands, actions, or UI improvements.
- Please include Android OS version and device model when reporting Accessibility Service issues.
