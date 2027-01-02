# Vibits

Kotlin Multiplatform habit tracker. [Builds and releases](README.md).

Before edits or reviews read every `AGENTS.md` from root to each affected directory, including both ends of moves. List them with `git ls-files --full-name ':(top,glob)**/AGENTS.md'`. For PR reviews add `--with-tree=<base>` before the pattern. Apply only base rules (`git show <base>:<path>`). Review rule changes separately.

Report checks and gaps. Review without edits. Give each defect’s location, trigger and impact.

## Development

- Write a failing test before changing behavior. Use backticked `when X then Y`, literal expectations and handwritten `Fake*` classes in `commonTest` or shared `testing` modules. Test `*State` logic despite Codecov exclusions.
- Run module tests first, e.g. `./gradlew :feature:habits:presentation:desktopTest`. Other tasks include `checkAll`, `checkJvm` (no iOS), `ktlintFormat`, `:app:desktop:run`.
- For UI changes capture both themes with `captureAllVariants`, run `./gradlew screenshotTests` and inspect `build/ui-screenshots/`.
- For server or contract changes see [Docker exchange tests and server releases](server/README.md).

## Boundaries

- Only `:server` knows Memos formats. It shares `:contract` with the app and uses no other project module. `:contract` uses external libraries only. Never edit or delete published `contract/examples`. Older clients rely on them.
- `core` uses only core and libraries. In feature `commonMain`, data and presentation may use domain, never each other. Domain uses neither. Cross-feature dependencies target domain except for `homescreen` wiring. See `feature/settings` for domain, data, presentation and DI.
- Keep business logic out of `ui` and `view` (Compose) and `platform` (expect/actual). Reserve `data/platform` for expect/actual, factory return interfaces and implementations. Helpers go in `internal`.
- Route sealed TEA actions to small sub-reducers with exhaustive `when`, no `else`. See `HabitsReducer.kt`.
- Use `*Dependencies` only for wiring feature factories in `di`. Inject individual dependencies elsewhere. With Metro use `@Inject`, internal `FooImpl` bound to `Foo` via `@ContributesBinding(AppScope::class)`, `@SingleIn(AppScope::class)` for singletons. `@Provides` is for values Metro cannot construct, `@Binds` for graph-local bindings.
- Use cases expose `operator fun invoke` on objects or injected classes. Use `fun interface` for single-method DI interfaces except repositories and expect/actual.

## Kotlin and UI

- No new `!!` or `@Suppress`. Never use `runCatching` in suspend code. Prefer `runSuspendCatching` from `core/utils`. Rethrow cancellation including timeouts before handling other exceptions.
- R8 renames classes. Use constants for names and `Throwable.logName()` for exceptions. Never log tokens or memo text. Omit exception messages in `Log`. In `core/platform` log exceptions directly only if safe.
- Use `Indent` for spacing. Translate all UI text in `core/strings` for every locale. Use `snake_case` prefixes. No English placeholders. Use “memo” (“воспоминание” in Russian).

## Pull requests

- PRs only. Never commit secrets or commit to main. Before the first commit run `git fetch origin main && git rebase origin/main`.
- Use English. Write short imperative commits without session links and PR summaries with change bullets. Push follow-ups to the same PR. Amend or force-push only on request. Merge only when asked via `gh pr merge --auto --squash --delete-branch`.

## Instruction hygiene

Keep shared rules and exceptions here. Module or group guides only add subtree rules. Start them with `Read the root AGENTS.md first. Apply these rules only under <path>/.` (repo-relative).

Reject conflicts, duplicates, personal or task notes, reference material and lint rules. Update or remove stale rules in the same PR. Each PR changing a rule must name the recurring problem and cite code or a check. Run `.github/scripts/check-agent-instructions.sh`.
