# Vibits

Kotlin Multiplatform habit tracker. See [README](README.md) for modules, builds and app releases.

Report checks run and gaps. On review tasks leave files untouched. Compare with the base and give each defect’s location, trigger and impact.

## Development

- For behavior changes write a failing test first. Name it `when X then Y` in backticks. Use literal expectations and handwritten `Fake*` classes in `commonTest`, or a `testing` module for shared fakes. Test computed `*State` logic even though Codecov excludes it.
- Run focused tests first, e.g. `./gradlew :feature:habits:presentation:desktopTest`. Run `./gradlew checkAll` for full checks or `./gradlew checkJvm` to omit iOS. Format with `./gradlew ktlintFormat` and run with `./gradlew :app:desktop:run`.
- For UI changes capture both themes with `captureAllVariants`, run `./gradlew screenshotTests` and inspect `build/ui-screenshots/`.
- For server or contract work see [Docker exchange tests and server releases](server/README.md).

## Boundaries

- Keep Memos formats in `:server`. Its only project dependency is `:contract`, shared with the app. The contract depends solely on external libraries. Never change or delete published `contract/examples`. Older clients rely on them.
- `core` may use only core and libraries. In feature `commonMain`, data and presentation may depend on domain. Neither may depend on the other or be used by domain. Across features use only domain, except for `homescreen` wiring. See `feature/settings` for domain (models, use cases, repositories), data, presentation and DI.
- Keep business logic out of `ui` and `view` (Compose) and `platform` (expect/actual). Reserve `data/platform` for expect/actual declarations, interfaces returned by factories and their implementations. Put helpers in `internal`.
- For TEA, route sealed actions to small sub-reducers. Match action types exhaustively without `else`. See `HabitsReducer.kt`.
- Use `*Dependencies` in `di` to wire feature factories. Elsewhere inject individual dependencies. With Metro use `@Inject` and bind `Foo` to internal `FooImpl` via `@ContributesBinding(AppScope::class)`. Reserve `@Provides` for values Metro cannot construct and `@Binds` for graph-local bindings. Scope singletons with `@SingleIn(AppScope::class)`.
- Use cases expose `operator fun invoke` on an object or injected class. Use `fun interface` for single-method DI interfaces except repositories and expect/actual.

## Kotlin and UI

- No new `!!` or `@Suppress`. Never use `runCatching` in suspend code. Prefer `runSuspendCatching` from `core/utils`. Rethrow cancellation, including timeouts, before handling other exceptions.
- R8 renames classes. Use constants for names and `Throwable.logName()` for exceptions. Keep tokens and memo text out of logs. Omit exception messages in `Log`. In `core/platform` only log an exception directly if safe.
- Use `Indent` for spacing. Add UI text to `core/strings` and translate it for every locale. No English placeholders. Use existing `snake_case` prefixes. Call a thought a “memo” (“воспоминание” in Russian).

## Pull requests

- PRs only. Never commit secrets or commit to main. Before the first commit run `git fetch origin main && git rebase origin/main`.
- Use concise imperative English commit titles, no session links. Write PRs in English with a short summary and change bullets. Push follow-up commits to the same PR. Amend or force-push only on request. When asked to merge, use `gh pr merge --auto --squash --delete-branch`.

## Instruction hygiene

Keep only lasting, actionable Vibits rules here. Client files may only point here. Update or remove stale rules in the same PR as the change. Reject duplicates, task history, personal preferences and rules better enforced by tooling. Put reference material in docs.

In the PR, explain which recurring mistake each change prevents and cite supporting code or a check. Reject changes without that evidence. Run `.github/scripts/check-agent-instructions.sh`.
