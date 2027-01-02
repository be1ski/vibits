# Vibits

Kotlin Multiplatform. [Builds and releases](README.md).

Read `AGENTS.md` from root to each affected directory, including both ends of moves. For edits, list guides with `git ls-files -z --full-name ':(top,glob)**/AGENTS.md' | tr '\0' '\n'`. For reviews, use the base (`git ls-tree -rz --full-tree --name-only <base> | tr '\0' '\n' | awk -F/ '$NF=="AGENTS.md"'`, then `git show <base>:<path>`). Review rule changes separately.

Report checks and gaps. Reviews are read-only. Give each defect’s location, trigger and impact.

## Development

- Write a failing test before changing behavior. Use backticked `when X then Y`, literal expectations and handwritten `Fake*` classes in `commonTest` (server uses `desktopTest`) or shared `testing` modules. Test `*State` logic despite Codecov exclusions.
- Test modules first, e.g. `./gradlew :feature:habits:presentation:desktopTest`. Gradle also has `checkAll`, `checkJvm` (no iOS), `ktlintFormat`, `:app:desktop:run`.
- For UI changes capture both themes with `captureAllVariants`, run `./gradlew screenshotTests` and inspect `build/ui-screenshots/`.
- For server or contract changes see [Docker exchange tests and server releases](server/README.md).

## Boundaries

- Keep Memos formats in `:server`. Its only project dependency is `:contract`, shared with the app. `:contract` uses only external libraries. Never edit or delete published `contract/examples`. Older clients rely on them.
- `core` uses only core and libraries. In feature `commonMain`, data and presentation may use domain, never each other. Domain uses neither. Cross-feature dependencies target domain except for `homescreen` wiring. See `feature/settings` for domain, data, presentation and DI.
- Keep business logic out of `ui` and `view` (Compose) and `platform` (expect/actual). Reserve `data/platform` for expect/actual, factory return interfaces and implementations. Helpers go in `internal`.
- Route sealed TEA actions to small sub-reducers. Match action types exhaustively without `else`. See `HabitsReducer.kt`.
- `*Dependencies` in `di` wire the app and features. Inject individual dependencies into consumers. With Metro use `@Inject`, internal `FooImpl` bound to `Foo` via `@ContributesBinding(AppScope::class)`, `@SingleIn(AppScope::class)` for singletons. `@Provides` is for values Metro cannot construct, `@Binds` for graph-local bindings.
- Use cases are objects or injected classes with `operator fun invoke`. Use `fun interface` for single-method DI interfaces except repositories and expect/actual.

## Kotlin and UI

- No new `!!` or `@Suppress`. Never use `runCatching` in suspend code. Prefer `runSuspendCatching` from `core/utils`. Rethrow cancellation and timeouts before other exceptions.
- R8 renames classes. Use constants for names and `Throwable.logName()` for exceptions. Never log tokens or memo text. Omit exception messages in `Log`. In `core/platform` log exceptions directly only if safe.
- Use `Indent` for spacing. Translate all UI text in `core/strings` for every locale. No English placeholders. Reuse existing `snake_case` string prefixes. Call a `Thought` “memo” (“воспоминание” in Russian).

## Pull requests

- PRs only. Never commit secrets or commit to main. Before the first commit run `git fetch origin main && git rebase origin/main`.
- Use English for commits and PRs. Short imperative commits, no session links. PRs need a summary and bullets. Push follow-ups to the same PR. Amend or force-push only on request. Merge only when asked via `gh pr merge --auto --squash --delete-branch`.

## Instruction hygiene

Keep shared rules and exceptions here. Module guides add subtree rules only. Start them with `Read the root AGENTS.md first. Apply these rules only under <path>/.` (repo-relative).

Reject conflicts, duplicates, personal or task notes, reference material and lint rules. Update or remove stale rules in the same PR. Each PR changing a rule must name the recurring problem and cite code or a check. Run `.github/scripts/check-agent-instructions.sh`.
