# Vibits

[![CI](https://github.com/be1ski/vibits/actions/workflows/ci.yml/badge.svg)](https://github.com/be1ski/vibits/actions/workflows/ci.yml)
[![codecov](https://codecov.io/gh/be1ski/vibits/graph/badge.svg)](https://codecov.io/gh/be1ski/vibits)
[![Release](https://img.shields.io/github/v/release/be1ski/vibits)](https://github.com/be1ski/vibits/releases/latest)
[![Live Demo](https://img.shields.io/badge/demo-live-brightgreen)](https://be1ski.github.io/vibits/)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/be1ski/vibits/hero/hero-dark.webp">
  <source media="(prefers-color-scheme: light)" srcset="https://raw.githubusercontent.com/be1ski/vibits/hero/hero-light.webp">
  <img alt="Vibits" src="https://raw.githubusercontent.com/be1ski/vibits/hero/hero-dark.webp">
</picture>

Habit tracker that runs without a server, or with a small [server](server/README.md) that keeps its records in [Memos](https://github.com/usememos/memos)

- **Platforms:** Android · iOS · macOS · Windows · Web
- **Modes:** Online (self-hosted Vibits server and Memos) · Offline · Demo
- **Locales:** 🇬🇧 🇪🇸 🇨🇳 🇮🇳 🇸🇦 🇧🇷 🇷🇺 🇺🇦 🇧🇾 🇰🇿 🇺🇿 🇬🇪 🇦🇿 🇰🇬 🇹🇯 🇷🇴 🇹🇲 🇯🇵 🇩🇪 🇫🇷

## macOS

```sh
brew install --cask be1ski/tap/vibits
```

## Highlights
- Kotlin Multiplatform with platform entry points for Android, iOS, desktop, and web
- Compose Multiplatform UI with TEA (Elm Architecture) state management
- Stack — Metro DI, Ktor, kotlinx serialization/datetime
- Quality gates: ktlint, detekt, and Kover coverage reports

## Build & Test

Start your agent at the repository root. For edits and reviews, follow [AGENTS.md](AGENTS.md) and any AGENTS.md along each affected path. If the client cannot read the repository, attach those files.

- `./gradlew checkAll` — lint, detekt, compile, tests
- `./gradlew checkJvm` — checks without iOS, including Android and Web compilation
- `./gradlew checkIos` — iOS checks
- `./gradlew koverXmlReport` — coverage report
- `./gradlew screenshotTests` — UI screenshot tests
- `./gradlew generateHeroImage` — hero image generation
- `./gradlew :app:android:assembleRelease` — Android APK
- `./gradlew :app:desktop:packageDmg` — macOS DMG
- `./gradlew :app:desktop:packageMsi` — Windows MSI
- iOS — Xcode project at `app/ios/vibits/vibits.xcodeproj`

## Repo Layout
```
core/         — TEA foundation, UI, strings, platform abstractions
feature/      — feature modules (auth, changelog, feed, habits, homescreen, journal, mode, onboarding, settings)
build-logic/  — Gradle convention plugins
app/          — Platform entry points (android, desktop, ios, web)
server/       — server in front of Memos
contract/     — Kotlin types of the server API
```

## CI/CD
CI runs `checkJvm` and `checkIos`; iOS code is only compiled. [Release workflow](https://github.com/be1ski/vibits/actions/workflows/release.yml) builds a draft release. Once the draft is published:
- **Android APK** → GitHub Releases + Firebase App Distribution
- **macOS DMG** → GitHub Releases + Homebrew
- **Windows MSI** → GitHub Releases
- **Web** → GitHub Releases + GitHub Pages
