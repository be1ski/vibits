# Vibits

Kotlin Multiplatform habit tracker. Its server keeps the records in Memos. Compose Multiplatform UI, Metro DI, TEA (Elm Architecture).

## Commands

```
./gradlew checkAll                                  # All checks (ktlint, detekt, compile, tests)
./gradlew checkJvm                                  # checkAll without checkIos (Linux-safe)
./gradlew ktlintFormat                              # Auto-fix code style
./gradlew :app:desktop:run                          # Run desktop app
./gradlew :feature:<name>:presentation:desktopTest  # Module tests
./gradlew koverXmlReport                            # Coverage → build/reports/kover/report.xml
./gradlew screenshotTests                           # UI screenshots → build/ui-screenshots/
./gradlew generateHeroImage                         # Hero image → build/hero/hero-{dark,light}.webp
server/exchange/run.sh 26.11.3                      # Server, app and app 1.9.0 on a throwaway Memos (Docker)
```

## Structure

```
core/{elm, env, platform, strings, ui, utils}  — shared foundations
feature/{auth, changelog, feed, habits,        — where needed: domain/ → data/ → presentation/ → di/
         homescreen, journal, mode, onboarding,
         settings}
app/{android, desktop, ios, web}               — entry points
build-logic/                                   — convention plugins (vibits.kmp.*, vibits.checks.*)
contract/                                      — types and rules shared by app and server
server/                                        — HTTP server between clients and Memos
```

Feature layout: `domain/model/`, `domain/usecase/`, `domain/repository/` → `data/` (repos, DTOs) → `presentation/{action,state,effect,reducer,view}/` → `di/`. Reference: `feature/habits/`.

## Module Dependencies

- `core/` → other core + external libs only
- `feature/domain` → core + other features' domain
- `feature/data` → core + own domain + other features' domain
- `feature/presentation` → core + own domain + other features' domain
- Cross-feature data/presentation deps **forbidden** in `commonMain`. `homescreen` exempt (DI coordinator).
- `:contract` → external libs only; `:server` → `:contract` + external libs only
- App and server share only `:contract` (types and the rules on them); the server's Memos formats live in `:server` only

## Package Placement

- `*.platform.*` — the place for expect/actual (excluded from coverage)
- `*.ui.*`, `*.view.*` — @Composable and supporting UI code, no business logic (excluded from coverage)
- `*.di.*`, `*.test.*`, `*.testing.*` — excluded from coverage
- `data/platform/` — ONLY expect/actual, the interface that an `expect fun create*()` returns and its implementations. Helpers → `data/internal/`
- Pure business logic must NOT contain @Composable or expect/actual

## Coroutine Cancellation

- **Never** `runCatching` in suspend code → use `runSuspendCatching` from `core/utils` (`checkConventions` finds it in files with `suspend`)
- **Never** `catch (e: Exception)` without preceding `catch (ce: CancellationException) { throw ce }`
- `TimeoutCancellationException` always rethrown

## Class Names (enforced by `checkConventions`)

- **Never** `simpleName`, `qualifiedName`, `javaClass` or `::class.java.name` in production code: R8 renames classes in the Android release → use a constant; for an exception `Throwable.logName()` from `core/utils`, or the exception itself where `core/utils` is out of reach

## TEA Pattern

Actions split into sealed subtypes (one per sub-reducer). Sub-reducers are `internal val` (~30-60 lines), exhaustive `when`, no `else`. Main reducer routes by action type. Reference: `feature/habits/presentation/reducer/`.

`*Dependencies` in `di/` are transport containers — consumers inject individual deps, NOT the container. Reference: `feature/settings/di/`.

## DI (Metro)

- `@Inject` for auto-created classes, `@Provides` only for platform-specific
- `@ContributesBinding(AppScope::class)` on the impl for in-scope interface bindings; keep `*Impl` classes `internal` (the convention plugin enables `generateContributionProviders`, so the graph never references the concrete type). `@Binds` only for graph-internal bindings that can't be contributed
- `@SingleIn(AppScope::class)` for singletons
- Use cases: stateless → `object` + `operator fun invoke`; with deps → `@Inject class` + `operator fun invoke`
- `fun interface` for single-method DI interfaces (NOT for repos, multi-method, or expect/actual)

## Coding Style

- 2-space indent, official Kotlin style, no `!!`, no `@Suppress` for new code
- Naming: `Foo` interface / `FooImpl` implementation; variable names match types
- Avoid meaningless suffixes (`Info`, `Data`, `Model`). Rename classes when scope changes.
- Use `Indent` design system values, not hardcoded dp. Keep `libs.versions.toml` sorted alphabetically.
- Self-documenting code over comments. No unnecessary default parameter values.

## Localization

- **Never** hardcode user-facing strings → `composeResources/values/strings.xml`
- Add translations for ALL locales immediately (native translations, not English fallbacks)
- A thought is a "memo" in the texts of the app; Russian: «Воспоминание» (not «Заметка»)
- String names: `snake_case` with prefixes: `action_`, `label_`, `msg_`, `title_`, `hint_`, `format_`

## Testing

- TDD, ~95% coverage, manual fakes only (no MockK/Mockito — KMP)
- Test names: backticks `` `when X then Y` ``. Hardcode strings (no production constants).
- Fakes: `Fake*` prefix. Cross-module → `<module>/testing/` submodule. Same-module → `commonTest`.
- `Fake*` files in production `commonMain` **fail** `checkConventions`
- Test State computed properties with business logic even though `*State` is excluded from coverage
- When touching UI: run `screenshotTests`, verify screenshots in `build/ui-screenshots/`
- Screenshots: always both themes via `captureAllVariants`. Reference: `feature/homescreen/.../AppScreenshotTest.kt`

## Git & PRs

- All changes via PRs, never commit to main. **ALWAYS** `git fetch origin main && git rebase origin/main` before first
  commit on any branch. This is mandatory — never skip it, even if you think the branch is up to date.
- Squash merge: `gh pr merge --auto --squash --delete-branch`
- PR updates: push new commits to the same branch (don't recreate PRs). Amend + force-push only when explicitly asked.
- Commit messages: imperative, concise, English. No claude.ai session links.
- PR titles: English only. Descriptions: brief summary + changes bullets, no bloat.
- Release: `gh workflow run Release -f bump=minor` builds a draft; publishing the draft updates the site, Homebrew and Firebase
- Server release: the tag `server-vX.Y.Z` builds the server image, no GitHub Release
- Do not commit tokens or secrets. Logs must not include auth tokens.
