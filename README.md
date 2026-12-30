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

Habit tracker powered by [Memos](https://github.com/usememos/memos)

- **Platforms:** Android · iOS · macOS · Windows · Web
- **Modes:** Online (Memos sync) · Offline · Demo
- **Locales:** 🇬🇧 🇪🇸 🇨🇳 🇮🇳 🇸🇦 🇧🇷 🇷🇺 🇺🇦 🇧🇾 🇰🇿 🇺🇿 🇬🇪 🇦🇿 🇰🇬 🇹🇯 🇷🇴 🇹🇲 🇯🇵 🇩🇪 🇫🇷

## macOS

```sh
brew install --cask be1ski/tap/vibits
```

## Highlights
- Kotlin Multiplatform with platform entry points for Android, iOS, desktop, and web
- Compose Multiplatform UI with TEA (Elm Architecture) state management
- Stack — Metro DI, Ktor, Room, kotlinx serialization/datetime
- Quality gates: ktlint, detekt, and Kover coverage reports

## Build & Test
- `./gradlew checkAll` — lint, detekt, compile, tests
- `./gradlew checkJvm` — JVM-only checks
- `./gradlew checkIos` — iOS checks
- `./gradlew koverXmlReport` — coverage report
- `./gradlew screenshotTests` — UI screenshot tests
- `./gradlew generateHeroImage` — hero image generation
- `./gradlew :app:android:assembleRelease` — Android APK
- `./gradlew :app:desktop:packageDmg` — macOS DMG
- `./gradlew :app:desktop:packageMsi` — Windows MSI
- iOS — Xcode project at `app/ios/vibits/vibits.xcodeproj`
- JDK 21 — the build runs on it, so it must be installed; Gradle finds it by itself
- `git config core.hooksPath .githooks` — enable git hooks, once per clone: `checkAll` before a commit, no `Co-Authored-By` in the message, branch rebased on `origin/main` before a push

## Repo Layout
```
core/         — TEA foundation, UI, strings, platform abstractions
feature/      — feature modules (auth, habits, memos, sync, settings, onboarding, mode)
build-logic/  — Gradle convention plugins
app/          — Platform entry points (android, desktop, ios, web)
```

## CI/CD
CI runs `checkJvm` and `checkIos` on every pull request to main and on main, both on Linux; iOS is compiled, not linked or run. [Release workflow](https://github.com/be1ski/vibits/actions/workflows/release.yml) builds and publishes in parallel:
- **Android APK** → GitHub Releases + Firebase App Distribution
- **macOS DMG** → GitHub Releases + Homebrew
- **Windows MSI** → GitHub Releases
- **Web** → GitHub Releases + GitHub Pages
