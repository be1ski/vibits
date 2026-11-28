# Vibits: current week on open and trustworthy check-in state — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Vibits opens on Habits · Weeks · the week containing today, follows the date live inside a session, and never shows unconfirmed zeros: a period is Data, Empty, Loading or Calc-error, with an independent «Обновляем…» / «Не удалось посчитать отметки» status line.

**Architecture:** The habits tab stops being persisted. A single reactive "today" (`ObserveTodayUseCase` + `rememberToday()`) is read once in `VibitsApp` and passed down; Track buttons read an injectable clock at click time. Prewarm becomes the only cache writer: one run at a time (the reducer drops requests while one runs and duplicates of the last started inputs; the shell re-evaluates with its current inputs when the run ends), inputs `PrewarmInputs(memosRevision, appMode, today)`, the outcome stored in `HabitsState`, a failure caught. `MemosState` counts server loads separately from local refreshes. `homescreen` computes the current `PrewarmInputs` once per shell and derives the period content and the status line from both features with two pure functions.

**Tech Stack:** Kotlin Multiplatform, Compose Multiplatform, TEA (`core/elm`), kotlinx-datetime, kotlinx-coroutines-test, Compose UI test (`runWideUiTest` / `runCompactUiTest` from `core/ui/testing`).

**Spec:** `docs/superpowers/specs/2026-11-28-vibits-week-and-checkins-loading-design.md`.

## Global Constraints

- **Spec.** Read `/Users/be1ski/Development/orca/workspace/memos/featherduster/docs/superpowers/specs/2026-11-28-vibits-week-and-checkins-loading-design.md` (Russian) before your task; section names in this plan refer to it.
- **Execution.** Tasks run strictly in order 1 → 9, one implementer at a time, each starting from the commits of the accepted previous tasks (later tasks rely on earlier Interfaces blocks: 4, 5, 7 and 9 use the Task 3 test host; 8 needs 6 and 7; 9 needs 4, 5 and 8). The coordinator has already run `git fetch origin main && git rebase origin/main` and recorded the base; implementers never fetch, rebase, merge, push or switch branches. Task 10 is the coordinator's.
- Work only in `/Users/be1ski/Development/orca/workspace/memos/featherduster`, branch `automatedcolleague/vibits-ux-audit-review`. Never touch `/Users/be1ski/Development/memos`.
- Repository rules in `CLAUDE.md` apply: 2-space indent; no `!!`; no new `@Suppress`; `runSuspendCatching` in suspend code, `CancellationException` always rethrown; `@Composable` only in `*.view.*`/`*.ui.*` packages; manual fakes; backtick test names; hardcoded strings in tests.
- Commit with `JAVA_HOME=/Users/be1ski/Library/Java/JavaVirtualMachines/jbr-21.0.11/Contents/Home git commit …` (the pre-commit hook breaks on JDK 25+). English imperative subject. No `Co-Authored-By` trailer (the hook rejects it), no claude.ai links.
- New user-facing strings go to `core/strings/src/commonMain/composeResources/values*/strings.xml`, all 20 locales, native translations. Russian values exactly: `msg_loading_checkins` = «Загружаем отметки…», `msg_refreshing` = «Обновляем…», `msg_checkins_calc_failed` = «Не удалось посчитать отметки». English: "Loading check-ins…", "Refreshing…", "Couldn't calculate check-ins". The «Сегодня» marker reuses the existing `label_today` (present in all 20 locales, unused so far).
- Out of scope (spec «Вне объёма»): 503 vs empty, «Повторить», first-load error exit, draft survival across process death/rotation, the web double load, web cache read bugs, sync-queue merge, mode-change response race, time-zone change, the desktop year screen.
- UI tests that look up texts or content descriptions run inside `withEnglishLocale { … }` (Task 3): resources follow the JVM default locale, which the test host does not set otherwise.
- A new UI test must first fail on the old behaviour, not on compilation: its selectors (test tags, string resources, helper signatures) are added in an earlier step, and it is run red before any test that references types not yet declared. Where the test needs new types or signatures (Tasks 4 and 7), the task instead shows the failure by temporarily disabling the guarded branch after implementation, then restores it.
- Screenshots are for viewing only, both themes, through `captureAllVariants` / `captureAppAllVariants` (there is no `captureInBothThemes` helper in this repo). `./gradlew screenshotTests` collects them into `build/ui-screenshots/`; a single module test run leaves them in `feature/homescreen/build/ui-screenshots/`.
- Test commands: `./gradlew :<module>:desktopTest --tests '<FQCN>'` runs `commonTest` and `desktopTest` of that module. Modules: `:feature:settings:domain`, `:feature:settings:data`, `:feature:mode:domain`, `:feature:habits:domain`, `:feature:habits:presentation`, `:feature:memos:presentation`, `:feature:homescreen`.

## Review Focus

1. The app stays in the background for days and the date jumps by several weeks: the selected period must stay, the forward arrow must become enabled, nothing is sent to the app feature. Test in Task 3 (`when the date jumps three weeks then the period stays`).
2. The date moves back before the earliest record (manual clock change): the pager must keep at least one page and the current period is shown in both the header and the page, no crash. Tests in Task 3 (`pagerMinDelta`, UI test).
3. A server response lands while a prewarm of the previous revision is running: no second prewarm runs concurrently, the shell requests the newer revision as soon as the running one ends, and «Обновляем…» stays until it succeeds. Tests in Task 7 (reducer drop, delayed-prewarm feature test, trigger UI tests) and Task 8 (refreshing while `lastSucceededPrewarmRevision < lastRemoteRevision`).
4. Online→Offline while a server load is in flight: «Обновляем…» must not show in Offline, and the late response still decrements the counter. Tests in Task 6 and Task 8.
5. The prewarm coroutine is cancelled (feature scope ends): cancellation must propagate, not become «Не удалось посчитать отметки». Test in Task 7.

---

### Task 1: Stop persisting the habits tab

**Files:**
- Modify: `feature/settings/domain/src/commonMain/kotlin/space/be1ski/vibits/feature/settings/domain/model/UserPreferences.kt` (drop `habitsTimeRangeTab`)
- Delete: `feature/settings/domain/src/commonMain/kotlin/space/be1ski/vibits/feature/settings/domain/model/TimeRangeScreen.kt`
- Rename: `…/settings/domain/usecase/SaveTimeRangeTabUseCase.kt` → `SavePostsTimeRangeTabUseCase.kt`
- Modify: `feature/settings/data/src/commonMain/kotlin/space/be1ski/vibits/feature/settings/data/{LocalUserPreferences,PreferencesStore,PreferencesRepositoryImpl,PreferencesKeyMigration}.kt`
- Modify: `feature/settings/domain/testing/src/commonMain/kotlin/space/be1ski/vibits/feature/settings/domain/test/FakePreferencesRepository.kt`, `feature/mode/domain/src/commonMain/kotlin/space/be1ski/vibits/feature/mode/domain/usecase/ResetAppUseCase.kt`
- Modify: `feature/homescreen/src/commonMain/kotlin/space/be1ski/vibits/feature/homescreen/{di/AppDependencies.kt,di/AppFeatureFactory.kt,di/AppFeaturesFactory.kt,presentation/effect/AppEffect.kt,presentation/effect/AppEffectHandler.kt,presentation/reducer/AppTimeRangeReducer.kt}`
- Test: every existing test that constructs `UserPreferences`/`LocalUserPreferences` or uses `SaveHabitsTimeRangeTab`/`TimeRangeScreen` (`grep -rn` for them), plus `feature/homescreen/src/commonTest/kotlin/space/be1ski/vibits/feature/homescreen/di/AppFeatureFactoryTest.kt` (new)

**Interfaces:**
- Produces: `UserPreferences(postsTimeRangeTab: TimeRangeTab, language, theme, memosAutoSyncDebounceDuration)`; `LocalUserPreferences(postsTimeRangeTab: String, …)`; `SavePostsTimeRangeTabUseCase.invoke(timeRangeTab: TimeRangeTab)`; `AppEffect` has only `SavePostsTimeRangeTab`.
- Produces: `createAppFeature(savePostsTimeRangeTab: SavePostsTimeRangeTabUseCase, initialMode: AppMode, currentDate: LocalDate, initialPrefs: UserPreferences)`; `AppFeaturesFactory.create` passes the `UserPreferences` object `loadPreferences()` returned, unchanged. (`AppFeaturesFactory` itself is not built in tests: `MemosDependencies` has 10 dependencies including `SyncEngine`, `SettingsDependencies` 9.)
- `AppDependencies` loses its unused `saveTimeRangeTab` field. `AppState.habitsTimeRangeTab` stays (session-only). `AppAction.TimeRange.SetHabitsTab` and `ChangeHabitsTab` stay and emit no effect.

- [ ] **Step 1: Write the failing tests**

In `PreferencesStoreImplTest` (give the file's `FakeKeyValueStore` a `readKeys: List<String>` that records every `getString` key):
- `when both tabs are stored then the habits key is never read` — store `ui_habits_time_range_tab=MONTHS`, `ui_posts_time_range_tab=MONTHS`, `prefs_migrated_v1=1`; `load().postsTimeRangeTab == "MONTHS"` and `"ui_habits_time_range_tab" !in store.readKeys`.
- `when save then does not write the habits tab key` — `save(LocalUserPreferences(postsTimeRangeTab = "MONTHS"))`; `assertNull(store.data["ui_habits_time_range_tab"])`, `assertEquals("MONTHS", store.data["ui_posts_time_range_tab"])`.
- `when legacy web keys exist then posts tab language and theme still migrate` — legacy `vibits_posts_time_range_tab=MONTHS`, `vibits_language=RUSSIAN`, `vibits_theme=DARK`, `vibits_habits_time_range_tab=MONTHS`; after `load()`: posts `MONTHS`, language `RUSSIAN`, theme `DARK`, `store.data["ui_habits_time_range_tab"]` is null.

In `PreferencesRepositoryImplTest`: `when both tabs stored as MONTHS then only the posts tab is loaded` — `load() == UserPreferences(postsTimeRangeTab = TimeRangeTab.MONTHS, …defaults)`.

In `AppReducerTest`: the existing `when TimeRange ChangeHabitsTab then updates tab and adjusts date` keeps its MONTHS → WEEKS state assertion (2024-03-15 → 2024-03-31) and replaces `assertHasCommand<AppEffect.SaveHabitsTimeRangeTab>()` with `assertNoEffects()`; the existing `SetHabitsTab` test asserts `assertNoEffects()`; the posts-tab tests expect `SavePostsTimeRangeTab`.

New `AppFeatureFactoryTest`: `when app feature is created from stored prefs then it opens habits weeks on today and restores the posts tab` — `createAppFeature(SavePostsTimeRangeTabUseCase(FakePreferencesRepository()), AppMode.OFFLINE, LocalDate(2026, 11, 30), UserPreferences(postsTimeRangeTab = TimeRangeTab.MONTHS)).state.value`: `selectedScreen == Screen.HABITS`, `habitsTimeRangeTab == TimeRangeTab.WEEKS`, `periodStartDate == LocalDate(2026, 11, 30)`, `postsTimeRangeTab == TimeRangeTab.MONTHS`.

In `AppEffectHandlerTest`: drop the HABITS test; the POSTS test uses `SavePostsTimeRangeTabUseCase`.

- [ ] **Step 2: Run to see them fail (compile errors count)** — `./gradlew :feature:settings:data:desktopTest :feature:homescreen:desktopTest` → FAIL (unresolved `SavePostsTimeRangeTabUseCase`, habits key read and written).

- [ ] **Step 3: Implement.** Remove the habits field from both preference models, the `KEY_HABITS_TAB` read/write in `PreferencesStoreImpl`, the parse/map in `PreferencesRepositoryImpl`, the `"vibits_habits_time_range_tab"` entry in `PreferencesKeyMigration.LEGACY_TO_NEW`, `TimeRangeScreen`, the `HABITS` branch (rename the use case), `AppEffect.SaveHabitsTimeRangeTab` and its handler branch, the commands in `SetHabitsTab`/`ChangeHabitsTab`, the `initialHabitsTab` parameter and `AppDependencies.saveTimeRangeTab`. `createAppFeature` has no default parameter values. `ResetAppUseCase` saves `UserPreferences(TimeRangeTab.WEEKS)`.

- [ ] **Step 4: Run** — `./gradlew :feature:settings:domain:desktopTest :feature:settings:data:desktopTest :feature:mode:domain:desktopTest :feature:memos:presentation:desktopTest :feature:homescreen:desktopTest` → PASS.

- [ ] **Step 5: Commit** — `Stop persisting the habits time range tab`

---

### Task 2: One reactive "today" for the shell

**Files:**
- Create: `feature/homescreen/src/commonMain/kotlin/space/be1ski/vibits/feature/homescreen/domain/usecase/ObserveTodayUseCase.kt`
- Create: `feature/homescreen/src/commonMain/kotlin/space/be1ski/vibits/feature/homescreen/presentation/view/RememberToday.kt`
- Modify: `…/homescreen/presentation/view/{VibitsApp,VibitsAppScaffold,VibitsDesktopShell,AppShellState,SwipeableContent}.kt`, `feature/homescreen/src/desktopTest/…/view/AppScreenshotTest.kt`
- Modify: `feature/habits/presentation/src/commonMain/kotlin/space/be1ski/vibits/feature/habits/presentation/view/{StatsScreen,StatsScreenModels}.kt`
- Test: `feature/homescreen/src/commonTest/kotlin/space/be1ski/vibits/feature/homescreen/domain/usecase/ObserveTodayUseCaseTest.kt`

**Interfaces:**
- Produces: `object ObserveTodayUseCase { operator fun invoke(clock: () -> LocalDate, windowFocused: Flow<Boolean>, tickInterval: Duration): Flow<LocalDate> }` — emits `clock()` once on start regardless of focus, again on every `windowFocused == true` and every `tickInterval` regardless of focus; only distinct dates.
- Produces: `@Composable internal fun rememberToday(clock: () -> LocalDate): LocalDate` — `val windowInfo = LocalWindowInfo.current`, then `ObserveTodayUseCase(clock, snapshotFlow { windowInfo.isWindowFocused }, 1.minutes)` built under `remember(windowInfo, clock)`, collected as state with initial value `clock()`.
- Produces: `VibitsApp(features, justFinishedOnboarding, config, callbacks, testLogs, clock: () -> LocalDate = ::currentLocalDate, today: LocalDate = rememberToday(clock))` — the one place the date source is read; tests pass `clock` and `today`. `clock` goes down with `today` (Task 4 uses it for clicks).
- Produces: `VibitsAppScaffold(…, today: LocalDate, clock: () -> LocalDate)`, `VibitsDesktopShell(…, today, clock)`, `rememberAppShellState(features, appState, memosState, habitsState, today: LocalDate, clock: () -> LocalDate)` (`AppShellState.today` is that value; the internal `currentLocalDate()` call goes away), `SwipeableTabContent(…, today: LocalDate)`.
- Produces: `StatsScreenState.today: LocalDate` (required, no default); `StatsScreen` uses it instead of `remember { currentLocalDate() }`.
- `AppScreenshotTest.setVibitsApp` passes its own `today` (2024-12-15) as `today` and `clock = { today }`, so screenshots and its `computeCache` share one date.

- [ ] **Step 1: Write the failing tests** (`runTest`; collector launched in `backgroundScope` on `UnconfinedTestDispatcher(testScheduler)` into a list; `var now` as the clock; `MutableStateFlow` as focus)

- `when started without focus then the date is published and ticks still run` — focus `false`, `now = 2026-11-29`: list `[2026-11-29]` right after start; `now = 2026-11-30`, `advanceTimeBy(61.seconds)`: list `[2026-11-29, 2026-11-30]` with focus still `false`.
- `when window regains focus then the date is re-read before the tick` — focus `true` at start (2026-11-29); `focus.value = false`, `runCurrent()`, `now = 2026-11-30`, `focus.value = true`, `runCurrent()`; with `currentTime < 60_000` the list is `[2026-11-29, 2026-11-30]`.
- `when the tick finds the same date then nothing new is published` — `advanceTimeBy(3.minutes)`; list `[2026-11-29]`.

- [ ] **Step 2: Run to see them fail** — `./gradlew :feature:homescreen:desktopTest --tests '*ObserveTodayUseCaseTest'` → FAIL (unresolved).

- [ ] **Step 3: Implement** the use case, `rememberToday()`, and thread `today`/`clock` from `VibitsApp` through `VibitsAppShell` to both shells, `rememberAppShellState`, `ScaffoldContent`/`DesktopContent` (`currentRange`, `canGoForward`), `SwipeableTabContent` → `MemosTabContent` → `StatsScreenState(today = today)`. `VibitsApp` passes the same `today` to `rememberTodayHabits`.

- [ ] **Step 4: Run** — `./gradlew :feature:homescreen:desktopTest :feature:habits:presentation:desktopTest` → PASS.

- [ ] **Step 5: Commit** — `Read today from one reactive source`

---

### Task 3: Keep the period when the date changes

**Files:**
- Modify: `…/homescreen/presentation/view/SwipeableContent.kt`, `AppShellState.kt`, `VibitsAppScaffold.kt`, `VibitsDesktopShell.kt`, `TimeRangeControls.kt`, `AppShellTestTags.kt`
- Create: `feature/homescreen/src/desktopTest/kotlin/space/be1ski/vibits/feature/homescreen/presentation/view/VibitsAppTestHost.kt`
- Test: `feature/homescreen/src/commonTest/kotlin/space/be1ski/vibits/feature/homescreen/presentation/view/SwipeableContentTest.kt`, `feature/homescreen/src/desktopTest/kotlin/space/be1ski/vibits/feature/homescreen/presentation/view/DateChangeUiTest.kt`

**Interfaces:**
- Consumes: Task 2 `VibitsApp(…, clock, today)`.
- Produces: `internal fun activityRangeForAppState(appState: AppState, today: LocalDate): ActivityRange` — the selected range, or `currentRangeForTab(appState.currentTimeRangeTab, today)` when the selected range is after it (`IsActivityRangeBeforeUseCase(current, selected)`). Every caller passes `today`; header, arrows and pager use this one value.
- Produces: `internal fun pagerMinDelta(minRange: ActivityRange?, currentRange: ActivityRange, selectedRange: ActivityRange): Int = minOf(minRange?.let { CalculateActivityRangeDeltaUseCase(currentRange, it) } ?: -500, CalculateActivityRangeDeltaUseCase(currentRange, selectedRange), 0)` — the pager always reaches the selected period and keeps at least one page.
- Produces: `SwipeablePagerContent` computes `minDelta = pagerMinDelta(...)` and wraps the pager in `key(currentRange, minDelta)` (inside the existing `key(selectedTab)`): any change of the index binding — a new date range, a new earliest record, the selected period moving the lower bound — recreates the pager with a fresh `initialPage`, so its `settledPage` collector never reads an index computed for the old binding. A user swipe still sends exactly one `SetActivityRange`.
- Produces: `AppShellTestTags.PERIOD_LABEL` on the range label `Text` in `TimeRangeNavigator`; `AppShellTestTags.PERIOD_PAGER` on the `HorizontalPager`; a member `fun periodPageTag(range: ActivityRange): String = "period_page_$range"` of `AppShellTestTags`, used on each page's root.
- Produces (desktopTest, `VibitsAppTestHost.kt`):
  - `inline fun <T> withEnglishLocale(block: () -> T): T` — `Locale.setDefault(Locale.ENGLISH)`, restores the previous default in `finally`.
  - `fun testFeatures(appState: AppState, memosState: MemosState, habitsState: HabitsState): AppFeatures` built from `RecordingFeature`s (settings: `SettingsState()`).
  - `fun ComposeUiTest.setVibitsAppForTest(features: AppFeatures, today: () -> LocalDate, clock: () -> LocalDate, wideLayout: Boolean)` — `VibitsTheme(wideLayout = wideLayout) { VibitsApp(features = features, config = <AppScreenshotTest's AppContentConfig with AppLanguage.ENGLISH>, clock = clock, today = today()) }`; `today` is a lambda so tests drive it from a `mutableStateOf`.

- [ ] **Step 1: Add the selectors and the host** — attach `PERIOD_LABEL`, `PERIOD_PAGER` and `periodPageTag(pageRange)` to the existing composables, add `VibitsAppTestHost.kt`. No behaviour change. `./gradlew :feature:homescreen:desktopTest` → PASS.

- [ ] **Step 2: Write the failing UI tests** (`DateChangeUiTest`, inside `withEnglishLocale`, each in wide and compact; HABITS, WEEKS, OFFLINE, `periodStartDate = 2026-11-29` (Sunday) unless stated; `var today by mutableStateOf(LocalDate(2026, 11, 29))`, `clock = { today }`; "nothing sent" = `(features.app as RecordingFeature).actions.none { it is AppAction.TimeRange.SetActivityRange }`)

Period-preserving cases — read the `PERIOD_LABEL` text, change `today`, `waitForIdle()`, assert nothing sent and the label text unchanged:
- `when the date moves from sunday to monday on an empty account then the period stays` — `MemosState(memos = emptyList(), initialDataLoaded = true)`, today → 2026-11-30.
- `when the date moves from sunday to monday with records then the period stays` — a config memo and one daily memo on 2026-11-02, today → 2026-11-30.
- `when the date moves from monday to tuesday then the period stays` — `periodStartDate = 2026-11-30`, today 2026-11-30 → 2026-12-01.
- `when the date jumps three weeks then the period stays` — today → 2026-12-20; also the button with content description "Next" `assertIsEnabled()`.

Other cases:
- `when the date moves back before the selected period then the current week is shown` — records from 2026-11-02, `periodStartDate = 2026-11-30`, today 2026-11-30 → 2026-11-20: nothing sent; `features.app.state.value.periodStartDate` still 2026-11-30; the `PERIOD_LABEL` text contains "16" and "22" (week Nov 16 – Nov 22) and `periodPageTag(ActivityRange.Week(LocalDate(2026, 11, 16)))` `assertIsDisplayed()`.
- `when stepping forward from a week before the earliest record then one range change is sent` — the earliest record was deleted: records from 2026-11-09, `periodStartDate = 2026-11-02`, today 2026-11-29: click "Next" → `SetActivityRange(Week(2026-11-09))`; then `(features.app as RecordingFeature).setState(appState.copy(periodStartDate = LocalDate(2026, 11, 9)))` (what the reducer would do), `waitForIdle()`: still exactly one `SetActivityRange`, and `periodPageTag(Week(2026-11-09))` is displayed.
- `when the date moves back before the earliest record then the screen still renders` — records from 2026-11-25, `periodStartDate = 2026-11-30`, today → 2026-11-20: nothing sent; `PERIOD_LABEL` exists.
- `when the user swipes to the previous week then exactly one range change is sent` — records from 2026-11-02, today 2026-11-29: `onNodeWithTag(PERIOD_PAGER).performTouchInput { swipeRight() }`, `waitForIdle()`: `actions.filterIsInstance<AppAction.TimeRange.SetActivityRange>().single().range == ActivityRange.Week(LocalDate(2026, 11, 16))`.

- [ ] **Step 3: Run to see them fail** — `./gradlew :feature:homescreen:desktopTest --tests '*DateChangeUiTest'` → FAIL: the empty-account case records a `SetActivityRange`; the backward case shows the 2026-11-30 week label.

- [ ] **Step 4: Write the failing pure tests** (`SwipeableContentTest`)
- `when today is monday then the week range starts that monday` — `activityRangeForAppState(AppState(periodStartDate = LocalDate(2026, 11, 30)), LocalDate(2026, 11, 30)) == ActivityRange.Week(LocalDate(2026, 11, 30))`.
- `when the selected week is after the current week then the current week is used` — `periodStartDate = 2026-12-07`, today `2026-11-30` → `Week(2026-11-30)`; MONTHS: `periodStartDate = 2027-01-10`, today `2026-11-30` → `Month(2026, NOVEMBER)`.
- `when the earliest record is after today then the pager keeps one page` — `pagerMinDelta(Week(2026-12-07), Week(2026-11-30), Week(2026-11-30)) == 0`.
- `when there are no records then the pager reaches 500 pages back` — `pagerMinDelta(null, Week(2026-11-30), Week(2026-11-30)) == -500`.
- `when the selected week is older than the empty-account bound then the pager reaches it` — selected 501 weeks before `Week(2026-11-30)`: `pagerMinDelta(null, Week(2026-11-30), selected) == -501`.
- `when the earliest record was deleted from the selected week then the pager still reaches it` — `pagerMinDelta(Week(2026-11-09), Week(2026-11-30), Week(2026-11-02)) == -4`.

- [ ] **Step 5: Implement** the two functions and the pager key; `currentRange` and `minDelta` are constant per pager instance, so the collector's captured values are always the current binding.

- [ ] **Step 6: Run** — `./gradlew :feature:homescreen:desktopTest --tests '*SwipeableContentTest' --tests '*DateChangeUiTest'` → PASS.

- [ ] **Step 7: Commit** — `Keep the selected period when the date changes`

---

### Task 4: Track at click time; celebration baseline per date

**Files:**
- Modify: `…/homescreen/presentation/view/{TodayHabits,ScaffoldCallbacks,AppShellState,AllHabitsCompletedEffect,VibitsApp,SwipeableContent}.kt`
- Modify: `feature/habits/presentation/src/commonMain/kotlin/space/be1ski/vibits/feature/habits/presentation/view/{StatsScreen,StatsScreenContent}.kt`
- Test: `feature/homescreen/src/commonTest/kotlin/space/be1ski/vibits/feature/homescreen/presentation/view/{TodayHabitsTest,AllHabitsCompletedEffectTest}.kt`, `feature/homescreen/src/desktopTest/kotlin/space/be1ski/vibits/feature/homescreen/presentation/view/{TrackTodayUiTest,CelebrationUiTest}.kt`

**Interfaces:**
- Consumes: Task 2 `today`, `clock`; Task 3 test host.
- Produces: `internal fun buildTodayHabits(habitsTimeline: List<HabitsConfigEntry>, memos: List<Memo>, timeZone: TimeZone, date: LocalDate): TodayHabits` (what `rememberTodayHabits` computes now; `rememberTodayHabits` calls it under `remember`).
- Produces: `internal fun todayEditorAction(habitsTimeline: List<HabitsConfigEntry>, memos: List<Memo>, timeZone: TimeZone, date: LocalDate): HabitsAction.Editor.OpenEditor?` — `OpenEditor(day = …, config = …)` (named: the second positional parameter is `memo`) for that date, `null` when the date has no config.
- Produces: `ScaffoldCallbacks.onOpenTodayEditor` calls `clock()` when invoked and dispatches `todayEditorAction(...)`; the FAB, the sidebar «Отметить сегодня» and the card's «Отметить» all use it.
- Produces: `StatsScreen(…, onTrackToday: () -> Unit, …)`; `StatsInfoCard`'s Track button calls it (no longer builds the editor from `derived.todayDay`).
- Produces: `internal data class CelebrationBaseline(val date: LocalDate, val allDone: Boolean)`; `internal fun shouldTriggerCelebration(previous: CelebrationBaseline?, today: LocalDate, allDone: Boolean): Boolean` — true only when `previous.date == today && !previous.allDone && allDone`; `rememberAllHabitsJustCompleted(todayHabits: TodayHabits, today: LocalDate, celebrateImmediately: Boolean)` starts from `CelebrationBaseline(today, false)` when `celebrateImmediately`, else `null`, and stores `CelebrationBaseline(today, allDone)` after each composition.

Fixture (UTC): config memo «exercise» created 2026-11-01, config memo «exercise, water» created 2026-11-30, daily memo `memos/d30` on 2026-11-30 with exercise done; timeline = `ExtractHabitsConfigUseCase(memos, TimeZone.UTC)`.

- [ ] **Step 1: Write the failing UI tests** (`TrackTodayUiTest`, inside `withEnglishLocale`; the fixture in DEMO; habits WEEKS `periodStartDate = 2026-11-23` with the cache for `Week(2026-11-23)` built like `AppScreenshotTest.computeCache` with `today = 2026-11-29`; displayed `today = { 2026-11-29 }`, `clock = { 2026-11-30 }`; check the last `HabitsAction.Editor.OpenEditor` in `habits.actions`: `day.date == 2026-11-30`, config tags `["#habits/exercise", "#habits/water"]`, `day.dailyMemo?.name == "memos/d30"`). They compile against Task 2's `VibitsApp(clock, today)`.
- `when the FAB is tapped after midnight then the editor opens on the new date` — compact; click the node with content description "Track today".
- `when the card Track button is tapped after midnight then the editor opens on the new date` — compact; click the node with text "Track".
- `when the sidebar Track today is tapped after midnight then the editor opens on the new date` — wide; click `AppShellTestTags.SIDEBAR_TRACK_TODAY`.

- [ ] **Step 2: Run to see them fail** — `./gradlew :feature:homescreen:desktopTest --tests '*TrackTodayUiTest'` → FAIL: the editor opens on 2026-11-29.

- [ ] **Step 3: Write the failing pure tests**

`TodayHabitsTest`:
- `when the date changed before the source updated then the editor opens on the click date` — `todayEditorAction(timeline, memos, UTC, LocalDate(2026, 11, 30))`: `day.date == 2026-11-30`, `config.map { it.tag } == ["#habits/exercise", "#habits/water"]`, `day.dailyMemo?.name == "memos/d30"`, exercise done, water not done.
- `when the click date has no config then no editor opens` — date 2026-10-01 → `null`.

`AllHabitsCompletedEffectTest` (rewrite for the new signature):
- `when all habits become done on the same day then it celebrates` — `CelebrationBaseline(2026-11-30, false)`, today 2026-11-30, `allDone = true` → `true`.
- `when the date changes to an already completed day then it does not celebrate` — `CelebrationBaseline(2026-11-29, false)`, today 2026-11-30, `allDone = true` → `false`.
- `when there is no baseline then it does not celebrate` — `null`, `allDone = true` → `false`.
- `when already done then it does not celebrate again` — `CelebrationBaseline(2026-11-30, true)`, `allDone = true` → `false`.

Run: `./gradlew :feature:homescreen:desktopTest --tests '*TodayHabitsTest' --tests '*AllHabitsCompletedEffectTest'` → FAIL (unresolved).

- [ ] **Step 4: Implement** the functions and wire the one callback into FAB, sidebar, and `StatsScreen(onTrackToday = shell.callbacks.onOpenTodayEditor)` through `SwipeableTabContent`; `rememberCelebrationState` passes `today`. Open editors keep their state (no change to `HabitsState.editor*`).

- [ ] **Step 5: Composition-sequence test of the real remember** (`CelebrationUiTest`, desktopTest; `setContent { justCompleted = rememberAllHabitsJustCompleted(todayHabits = state.habits, today = state.today, celebrateImmediately = flag) }` driven by `mutableStateOf`; `TodayHabits` built with `buildTodayHabits` from the fixture with one habit; record the value of every composition):
- `when the date changes to a completed day then no celebration` — compose (2026-11-29, not done), then (2026-11-30, done): no `true` recorded.
- `when habits become done later on the new day then it celebrates once` — continue with (2026-11-30, not done), then (2026-11-30, done): exactly one `true`.
- `when onboarding just finished then the first done composition celebrates` — `celebrateImmediately = true`, first composition (2026-11-30, done) → `true`; with `celebrateImmediately = false` the same first composition → `false`.
Run → PASS; then temporarily make `shouldTriggerCelebration` ignore the date: the first case FAILS; restore.

- [ ] **Step 6: Run** — `./gradlew :feature:homescreen:desktopTest :feature:habits:presentation:desktopTest` → PASS.

- [ ] **Step 7: Commit** — `Open the today editor on the click date`

---

### Task 5: Mark today's column in the week matrix

**Files:**
- Modify: `feature/habits/presentation/src/commonMain/kotlin/space/be1ski/vibits/feature/habits/presentation/view/{StatsScreenContent,StatsTestTags}.kt`
- Test: `feature/homescreen/src/desktopTest/kotlin/space/be1ski/vibits/feature/homescreen/presentation/view/TodayMarkerUiTest.kt`

**Interfaces:**
- Consumes: Task 2 `derived.today`, Task 3 test host.
- Produces: `StatsTestTags.WEEK_MATRIX` on the `LastSevenDaysMatrix` root (added in Step 1 so the test fails on behaviour).
- Produces: `LastSevenDaysMatrix(…, today: LocalDate)`; the header `Text` of `day.date == today` uses `MaterialTheme.colorScheme.primary` and `FontWeight.Bold` and `Modifier.semantics { stateDescription = <label_today> }`.

- [ ] **Step 1: Add `WEEK_MATRIX`** to the matrix; no behaviour change.

- [ ] **Step 2: Write the failing UI tests** (inside `withEnglishLocale`, wide and compact; DEMO; habits WEEKS; config memo 2026-11-01 with two habits; cache for the shown week built like `AppScreenshotTest.computeCache` with `today = 2026-12-02`; `today = { LocalDate(2026, 12, 2) }`)
- `when the week contains today then today's column is marked` — `periodStartDate = 2026-11-30`: `WEEK_MATRIX` exists; `onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Today")).assertExists()` and its text is `"We"` (English `day_wed`).
- `when the week does not contain today then no column is marked` — `periodStartDate = 2026-11-23` with its cache: `WEEK_MATRIX` exists first, then that matcher `assertDoesNotExist()`.

- [ ] **Step 3: Run to see them fail** — `./gradlew :feature:homescreen:desktopTest --tests '*TodayMarkerUiTest'` → the positive case FAILS (no node with that state description).
- [ ] **Step 4: Implement** (pass `derived.today` from `StatsMainChartMatrix`).
- [ ] **Step 5: Run** → PASS.
- [ ] **Step 6: Commit** — `Mark today in the weekly habits matrix`

---

### Task 6: Count server loads in MemosState

**Files:**
- Modify: `feature/memos/presentation/src/commonMain/kotlin/space/be1ski/vibits/feature/memos/presentation/{state/MemosState,action/MemosAction,reducer/MemosLoadingReducer,effect/MemosLoadEffectHandler}.kt`
- Test: `feature/memos/presentation/src/commonTest/kotlin/space/be1ski/vibits/feature/memos/presentation/{MemosReducerTest,MemosEffectHandlerTest,effect/MemosLoadEffectHandlerTest}.kt`

**Interfaces:**
- Produces: `MemosState.remoteLoadsInFlight: Int = 0`, `MemosState.lastRemoteRevision: Int = 0` (the `memosRevision` the last successful server response set).
- Produces: `MemosAction.Loading.RemoteMemosLoaded(memos: List<Memo>)` — the same state change as `MemosLoaded`, plus `remoteLoadsInFlight - 1` and `lastRemoteRevision = <new memosRevision>`; `MemosAction.Loading.RemoteMemosFailed(error: String)` — `isLoading = false`, `errorMessage = error`, `remoteLoadsInFlight - 1`, memos kept.
- Every `command(MemosEffect.LoadRemoteMemos)` in `MemosLoadingReducer` (`LoadMemos`, `CachedMemosLoaded` online with an empty cache) also does `remoteLoadsInFlight + 1`. `MemosLoaded` (local refresh), `Crud.*`, `ResetForModeChange` leave both fields alone. `isLoading` behaves as now.

- [ ] **Step 1: Write the failing tests**

Reducer (`MemosReducerTest`, online state with credentials; tests of a single result start from `remoteLoadsInFlight = 1` or send `LoadMemos` first):
- `when LoadMemos online then one server load is counted` — `remoteLoadsInFlight == 1`, command `LoadRemoteMemos`.
- `when the cache is empty online then one server load is counted` — `CachedMemosLoaded(emptyList())` → `1`.
- `when two server loads overlap then the count holds until the second result` — `LoadMemos`, `LoadMemos` → 2; `RemoteMemosLoaded(listOf(memo))` → 1; `RemoteMemosFailed("x")` → 0.
- `when a local refresh or a crud failure arrives during a load then the count stays` — after `LoadMemos`: `MemosLoaded(listOf(memo))` → 1; `Crud.OperationFailed("x")` → 1.
- `when a server load succeeds then its revision is remembered` — from `memosRevision = 3, remoteLoadsInFlight = 1`: `RemoteMemosLoaded` → `memosRevision == 4`, `lastRemoteRevision == 4`, count 0; a following `MemosLoaded` → `memosRevision == 5`, `lastRemoteRevision == 4`.
- `when a server load fails then the data stays and the error shows` — from `remoteLoadsInFlight = 1` with memos: memos kept, `errorMessage == "boom"`, `isLoading == false`, count 0.
- `when the mode resets during a load then the count stays` — `LoadMemos`, `ResetForModeChange(AppMode.OFFLINE)` → 1; `RemoteMemosLoaded` → 0.

Effect handlers (`MemosLoadEffectHandlerTest` and the two full-handler checks in `MemosEffectHandlerTest`):
- `when the server load succeeds then RemoteMemosLoaded is emitted`; `when the server load fails then RemoteMemosFailed carries the message` (fake load throws `IllegalStateException("boom")` → `"boom"`); the `RefreshMemos` test still expects `MemosLoaded`.

- [ ] **Step 2: Run to see them fail** — `./gradlew :feature:memos:presentation:desktopTest` → FAIL.
- [ ] **Step 3: Implement.** Update existing tests that expected `MemosLoaded`/`OperationFailed` from `LoadRemoteMemos`.
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** — `Track server memo loads separately from local refreshes`

---

### Task 7: Prewarm takes the date, runs one at a time, records its outcome, survives failure

**Files:**
- Modify: `feature/habits/domain/src/commonMain/kotlin/space/be1ski/vibits/feature/habits/domain/usecase/{CalculateActivityDataUseCase,PrewarmActivityDataUseCase}.kt`
- Create: `feature/habits/presentation/src/commonMain/kotlin/space/be1ski/vibits/feature/habits/presentation/state/PrewarmInputs.kt`
- Modify: `feature/habits/presentation/src/commonMain/kotlin/space/be1ski/vibits/feature/habits/presentation/{state/HabitsState,state/HabitsStateExtensions,action/HabitsAction,effect/HabitsEffect,effect/HabitsActivityEffectHandler,reducer/HabitsCacheReducer,di/HabitsFeatureFactory}.kt`
- Modify: `feature/homescreen/src/commonMain/kotlin/space/be1ski/vibits/feature/homescreen/presentation/view/AppShellState.kt`
- Test: `feature/habits/domain/src/commonTest/…/usecase/{CalculateActivityDataUseCaseTest,PrewarmActivityDataUseCaseTest}.kt`, `feature/habits/presentation/src/commonTest/…/{HabitsReducerTest,HabitsCacheTest,HabitsStateExtensionsTest,HabitsEffectHandlerTest,effect/HabitsActivityEffectHandlerTest}.kt`, new `feature/habits/presentation/src/commonTest/…/HabitsPrewarmFeatureTest.kt`, new `feature/homescreen/src/desktopTest/…/view/PrewarmTriggerUiTest.kt`

**Interfaces:**
- Consumes: Task 2 `today` in `rememberAppShellState`; Task 3 test host.
- Produces (domain): `CalculateActivityDataUseCase.invoke(range, mode, memos, today: LocalDate)`; `PrewarmActivityDataUseCase.invoke(memos, appMode, today: LocalDate)` — ranges from the earliest record to `today`; neither reads `currentLocalDate()`.
- Produces (state, `PrewarmInputs.kt`): `data class PrewarmInputs(val memosRevision: Int, val appMode: AppMode, val today: LocalDate)`; `data class PrewarmOutcome(val inputs: PrewarmInputs, val failed: Boolean)`. `HabitsState` gains `lastStartedPrewarm: PrewarmInputs? = null`, `lastFinishedPrewarm: PrewarmOutcome? = null`, `lastSucceededPrewarmRevision: Int = 0`; loses `isRecalculating`. `isInitialLoading` keeps meaning "a prewarm is running".
- Produces (extensions): `fun HabitsState.shouldStartPrewarm(inputs: PrewarmInputs, hasMemos: Boolean): Boolean = hasMemos && !isInitialLoading && (needsCacheRefresh || inputs != lastStartedPrewarm)`; `fun HabitsState.prewarmFailedFor(inputs: PrewarmInputs): Boolean` and `fun HabitsState.prewarmSucceededFor(inputs: PrewarmInputs): Boolean` (compare with `lastFinishedPrewarm`). `isDataLoading` only drops its `isRecalculating` term here; Task 9 deletes it.
- Produces (actions/effects): `Cache.RequestPrewarmAllRanges(memos: List<Memo>, inputs: PrewarmInputs)`, `Cache.PrewarmSucceeded(inputs: PrewarmInputs, results: List<PrewarmResult>)`, `Cache.PrewarmFailed(inputs: PrewarmInputs)`, `Cache.InvalidateAllCache`; `HabitsEffect.RunPrewarmAllRanges(memos, inputs)`. Deleted: `Cache.UpdateActivityData`, `Cache.PrewarmCompleted`, `Cache.InvalidateCache`, `HabitsEffect.RecalculateActivityData` and their tests (never dispatched; the spec makes prewarm the only cache writer).
- Produces: `HabitsActivityEffectHandler(prewarm: suspend (memos: List<Memo>, appMode: AppMode, today: LocalDate) -> List<PrewarmResult>)`; `createHabitsFeature` passes `PrewarmActivityDataUseCase(...)::invoke`. On success it emits `PrewarmSucceeded`; any non-cancellation failure is logged and emits `PrewarmFailed` (`runSuspendCatching`).
- Reducer — the single-flight guarantee:
  - `RequestPrewarmAllRanges(m, i)` is ignored (no state change, no command) when `!state.shouldStartPrewarm(i, hasMemos = m.isNotEmpty())`, which covers a request that arrives while a prewarm runs and a late duplicate of the last started inputs in idle. Otherwise it starts: `isInitialLoading = true`, `needsCacheRefresh = false`, `lastStartedPrewarm = i`, `lastFinishedPrewarm = null`, command `RunPrewarmAllRanges(m, i)`.
  - `PrewarmSucceeded(i, results)`: cache = entries whose `appMode != i.appMode` plus one entry per result (`ActivityCacheKey(result.range, result.mode, result.appMode)` → `CachedActivity(weekData, configTimeline, successRate)`); `lastFinishedPrewarm = PrewarmOutcome(i, false)`; `lastSucceededPrewarmRevision = i.memosRevision`; `isInitialLoading = false`.
  - `PrewarmFailed(i)`: cache unchanged; `lastFinishedPrewarm = PrewarmOutcome(i, true)`; `isInitialLoading = false`.
  - `InvalidateAllCache`: empty cache, `needsCacheRefresh = true`, `lastFinishedPrewarm = null`.
  - Clearing `lastFinishedPrewarm` on every start and on invalidation keeps an old outcome from confirming emptiness or failure for a recalculation in progress (spec: the start of a new prewarm removes «Не удалось посчитать отметки»).
  - The reducer keeps no queue: a dropped request is re-sent by the shell with its then-current inputs and memos (below), so a superseded date or revision never runs.
- Produces: `AppShellState.prewarmInputs: PrewarmInputs = PrewarmInputs(memosState.memosRevision, appState.appMode, today)` — computed once in `rememberAppShellState`; the trigger (here) and the resolvers (Tasks 8–9) all take it from there.
- `PrewarmCacheEffects(features, memosState, habitsState, inputs: PrewarmInputs)`: one `LaunchedEffect(inputs, hasMemos, habitsState.needsCacheRefresh, habitsState.lastStartedPrewarm, habitsState.isInitialLoading)` that sends `RequestPrewarmAllRanges(memosState.memos, inputs)` when `shouldStartPrewarm(inputs, hasMemos)`. Every start changes `lastStartedPrewarm` or `needsCacheRefresh` and every end changes `isInitialLoading`, so the effect re-runs on an idle snapshot after each prewarm. The `prevAppMode`/`InvalidateAllCache` effect goes (the settings `ModeChanged` handler already sends it).

- [ ] **Step 1: Write the failing domain tests** (fixtures in 2025, far from the real clock)
- `when today is wednesday then that cell is clickable and the rate counts days up to it` — config memo 2025-03-01 with one habit, daily memos done on 2025-03-10, 11 and 12: `CalculateActivityDataUseCase(...)(Week(2025-03-10), HABITS, memos, LocalDate(2025, 3, 12))`: day 2025-03-12 `isClickable == true`, day 2025-03-13 `false`, `successRate?.rate == 1f`; with `today = 2025-03-16` the 2025-03-13 cell is clickable and the rate is below 1.
- `when today is given then prewarm ranges end at that date` — records from 2025-03-03, `today = 2025-03-12`: results contain `Week(2025-03-10)`, no `Week(2025-03-17)`; with `today = 2025-03-18` they contain `Week(2025-03-17)`.
- `when today is before the first record then the current week is absent` — records from 2025-03-03, `today = 2025-03-01`: no `Week(2025-02-24)` in results.

- [ ] **Step 2: Write the failing presentation tests**

Reducer / extensions (`A = PrewarmInputs(5, AppMode.ONLINE, LocalDate(2026, 11, 30))`, `B = A.copy(today = 2026-12-01)`):
- `when RequestPrewarmAllRanges while idle then the prewarm starts with these inputs` — `lastStartedPrewarm == A`, `isInitialLoading`, command `RunPrewarmAllRanges(memos, A)`.
- `when a prewarm starts then the previous outcome is cleared` — from `lastFinishedPrewarm = PrewarmOutcome(A, true)` and from `PrewarmOutcome(A, false)`, with `needsCacheRefresh = true` and a request with the same inputs: `lastFinishedPrewarm == null`.
- `when a request arrives during a prewarm then it is dropped` — running A, Request(B) → state unchanged, no command.
- `when a late duplicate arrives in idle then it is dropped` — after A finished (success or failure), Request(A) with `needsCacheRefresh == false` → no command; with `needsCacheRefresh == true` → starts.
- `when PrewarmSucceeded then it replaces every key of its app mode` — cache has ONLINE `Week(2026-11-23)` (not in results) and DEMO `Week(2026-11-23)`; results: ONLINE `Week(2026-11-30)` → cache keys = {DEMO 11-23, ONLINE 11-30}; outcome success; `lastSucceededPrewarmRevision == 5`; `isInitialLoading == false`.
- `when PrewarmFailed then the cache stays and the failure is recorded` — and `lastSucceededPrewarmRevision` unchanged.
- `when the cache is invalidated then the outcome is cleared` — `InvalidateAllCache` → `lastFinishedPrewarm == null`, cache empty, `needsCacheRefresh`.
- `shouldStartPrewarm`: `when there are no memos then no prewarm`; `when a prewarm runs then no prewarm`; `when inputs equal the last started then no prewarm`; `when the date changed then a prewarm starts`; `when the same inputs failed then no prewarm starts again`; `when the cache needs refresh then a prewarm starts with the same inputs`.

Effect handler:
- `when the prewarm succeeds then PrewarmSucceeded carries the inputs and results`.
- `when the prewarm throws then PrewarmFailed is emitted` — `prewarm = { _, _, _ -> throw IllegalStateException("boom") }` → `[PrewarmFailed(inputs)]`.
- `when the prewarm is cancelled then the cancellation propagates` — `throw CancellationException("stop")` → `assertFailsWith<CancellationException> { handler(effect).toList() }`.

`HabitsPrewarmFeatureTest` (`FeatureImpl(HabitsState(), habitsReducer, HabitsEffectHandler(…, activityHandler = HabitsActivityEffectHandler(prewarm = fake)))`, `launchIn(backgroundScope)`, `runCurrent()` after every `send` and every `complete`, since `advanceUntilIdle()` does not run background-only work):
- `when the prewarm fails then the feature keeps handling effects` — failing fake; send `RequestPrewarmAllRanges(listOf(memo), A)`, `runCurrent()`: `lastFinishedPrewarm == PrewarmOutcome(A, true)`, `isInitialLoading == false`; send `Response.MemoCreated(memo)`, `runCurrent()` → the `onRefresh` lambda ran once.
- `when a request arrives during a slow prewarm then no second prewarm runs` — the fake records the memos it receives and suspends on a `CompletableDeferred` per call; distinct fixtures `memosRev4` and `memosRev5`; send Request(memosRev4, rev 4), `runCurrent()`; send Request(memosRev5, rev 5), `runCurrent()`: recorded `[memosRev4]`; complete the first, `runCurrent()`: still `[memosRev4]`, `isInitialLoading == false`, `lastSucceededPrewarmRevision == 4`; send Request(memosRev5, rev 5), `runCurrent()`: recorded `[memosRev4, memosRev5]`.

`PrewarmTriggerUiTest` (desktop, host from Task 3; OFFLINE; records non-empty; habits state driven by `RecordingFeature.setState`; `today` from `mutableStateOf(2026-11-29)`; `A`/`B` = shell inputs on 11-29/11-30; "requests" = `RequestPrewarmAllRanges` in `habits.actions`; every `setState` and every write to `today` is followed by `waitForIdle()`, so each intermediate state is composed before the next one and before the action log is read):
- `when today changes then a prewarm with the new date is requested` — state: A finished (`lastStartedPrewarm = A`, success outcome); today → 2026-11-30: the last request has `inputs.today == 2026-11-30`.
- `when the shell recomposes with the same inputs then no prewarm is requested` — state: A finished; `(features.app as RecordingFeature).setState(appState.copy(selectedScreen = Screen.STATS))`, `waitForIdle()`: no request.
- `when a prewarm ends after the date changed then the new date is requested` — state: A running (`isInitialLoading = true`, `lastStartedPrewarm = A`); today → 2026-11-30, `waitForIdle()`: no request; `setState(A finished)`, `waitForIdle()`: the last request has `inputs == B`.
- `when the date returns before the running prewarm ends then nothing else runs` — A running; today → 11-30, `waitForIdle()`; today → 11-29, `waitForIdle()`; `setState(A finished)`, `waitForIdle()`: no request at all.
- `when memos empty out during a prewarm then nothing is requested after it` — A running; memos state set to empty with `initialDataLoaded = true` and `memosRevision + 1` (as `MemosLoaded` does, so the inputs differ from A), `waitForIdle()`; `setState(A finished)`, `waitForIdle()`: no request.

- [ ] **Step 3: Run to see them fail** — `./gradlew :feature:habits:domain:desktopTest :feature:habits:presentation:desktopTest :feature:homescreen:desktopTest` → FAIL.
- [ ] **Step 4: Implement** per the Interfaces block. Update the existing prewarm/cache tests to the new actions; delete tests of the removed actions.
- [ ] **Step 5: Run** → PASS. Then show the UI tests guard behaviour: temporarily build `prewarmInputs` from `remember { today }` instead of `today` → `when today changes…` FAILS; temporarily drop `isInitialLoading` from the effect keys → `when a prewarm ends after the date changed…` FAILS; restore both → PASS.
- [ ] **Step 6: Commit** — `Make prewarm the dated, single-flight, failure-safe cache writer`

---

### Task 8: Derive the period content and the status line

**Files:**
- Create: `feature/habits/presentation/src/commonMain/kotlin/space/be1ski/vibits/feature/habits/presentation/state/PeriodContent.kt`
- Create: `feature/homescreen/src/commonMain/kotlin/space/be1ski/vibits/feature/homescreen/presentation/PeriodStatus.kt`
- Test: `feature/homescreen/src/commonTest/kotlin/space/be1ski/vibits/feature/homescreen/presentation/PeriodStatusTest.kt`

**Interfaces:**
- Consumes: Task 6 `remoteLoadsInFlight`, `lastRemoteRevision`; Task 7 `PrewarmInputs`, `prewarmFailedFor`, `prewarmSucceededFor`, `lastSucceededPrewarmRevision`, `AppShellState.prewarmInputs`.
- Produces: `enum class PeriodContent { DATA, EMPTY, LOADING, CALC_ERROR }` (habits presentation, so `StatsScreen` can take it).
- Produces: `fun resolvePeriodContent(key: ActivityCacheKey, memosState: MemosState, habitsState: HabitsState, inputs: PrewarmInputs): PeriodContent`, in this order: memos empty → `EMPTY` if `initialDataLoaded` else `LOADING`; key in cache → `DATA`; `prewarmSucceededFor(inputs)` → `EMPTY`; `prewarmFailedFor(inputs)` → `CALC_ERROR`; else `LOADING`.
- Produces: `data class StatusLine(val refreshing: Boolean, val calcFailed: Boolean)`; `fun resolveStatusLine(memosState: MemosState, habitsState: HabitsState, inputs: PrewarmInputs): StatusLine` — `calcFailed = prewarmFailedFor(inputs)`; `refreshing = inputs.appMode == AppMode.ONLINE && (remoteLoadsInFlight > 0 || (memos.isNotEmpty() && lastSucceededPrewarmRevision < lastRemoteRevision && !calcFailed))`.
- Callers always pass `AppShellState.prewarmInputs`.

- [ ] **Step 1: Write the failing tests** (`inputs = PrewarmInputs(5, ONLINE, 2026-11-30)`, `key = ActivityCacheKey(Week(2026-11-30), HABITS, ONLINE)`, one memo unless stated)

`resolvePeriodContent`:
- `when the key is cached then data`.
- `when the key is cached and the current prewarm failed then the old data stays` — key cached, `PrewarmOutcome(inputs, true)` → `DATA`.
- `when the key is missing and no prewarm with current inputs finished then loading` — `lastFinishedPrewarm = null` (a recalculation running or about to start) → `LOADING`; also for OFFLINE and DEMO inputs/keys, and with an outcome for other inputs.
- `when the date moved to a new week before the prewarm then loading` — cache holds `Week(2026-11-23)`, outcome for today 2026-11-29, inputs today 2026-11-30 → `LOADING`.
- `when a successful prewarm with current inputs lacks the key then empty`.
- `when the prewarm with current inputs failed and the key is missing then calc error`.
- `when memos are empty after loading then empty even with a stale cache` — the stale key equals `key` (same app mode) → `EMPTY`.
- `when memos are empty before the first load then loading`.

`resolveStatusLine`:
- `when an online load is in flight then refreshing` — also when the period is confirmed empty (memos present, success outcome without the key).
- `when the response revision is not prewarmed yet then refreshing` — in flight 0, `lastRemoteRevision = 5`, `lastSucceededPrewarmRevision = 4`, no failure.
- `when the server returned no memos and nothing is in flight then no refreshing` — memos empty, `lastRemoteRevision = 3`, `lastSucceededPrewarmRevision = 0`.
- `when the prewarm of the response revision failed then only calc failed`.
- `when rev 4 arrived then rev 5 edit failed to prewarm then only calc failed` — `lastRemoteRevision = 4`, `lastSucceededPrewarmRevision = 3`, inputs rev 5, `PrewarmOutcome(inputs, true)` → `StatusLine(refreshing = false, calcFailed = true)`.
- `when the prewarm failed and a new load is in flight then both lines`.
- `when offline or demo with a load in flight then no refreshing` — and a failure there → `calcFailed == true`.
- `when everything settled then no lines` — `StatusLine(false, false)`.

- [ ] **Step 2: Run to see them fail** — `./gradlew :feature:homescreen:desktopTest --tests '*PeriodStatusTest'` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** — `Derive period content and status line`

---

### Task 9: Render period states and status lines

**Files:**
- Modify: `feature/habits/presentation/src/commonMain/kotlin/space/be1ski/vibits/feature/habits/presentation/{view/StatsScreen,view/StatsScreenContent,view/StatsScreenModels,view/StatsTestTags,state/HabitsStateExtensions}.kt` (and `HabitsStateExtensionsTest`)
- Create: `feature/homescreen/src/commonMain/kotlin/space/be1ski/vibits/feature/homescreen/presentation/view/StatusLines.kt`
- Modify: `…/homescreen/presentation/view/{VibitsAppScaffold,VibitsDesktopShell,SwipeableContent,AppShellState,AppShellTestTags}.kt`
- Modify: `core/strings/src/commonMain/composeResources/values*/strings.xml` (20 files)
- Test: `feature/homescreen/src/desktopTest/kotlin/space/be1ski/vibits/feature/homescreen/presentation/view/PeriodStatusUiTest.kt`; screenshots added to `AppScreenshotTest.kt`

**Interfaces:**
- Consumes: Task 8 functions; Task 7 `AppShellState.prewarmInputs`; Task 3 test host; Task 5 `WEEK_MATRIX`.
- Produces: `StatsScreen(…, periodContent: PeriodContent, …)`; `HabitsState.isDataLoading` and `StatsScreenDerivedState.isLoadingWeekData` are deleted (the period content replaces them). `MemosTabContent` computes `periodContent` per pager page with `resolvePeriodContent(ActivityCacheKey(pageRange, mode, appMode), memosState, habitsState, shell.prewarmInputs)`.
  - `DATA`: as now.
  - `EMPTY`: the cache is not read (`rememberCachedActivityData` returns the empty summary and empty timeline) — the existing empty rendering.
  - `LOADING`: `StatsScreenContent` (with its `selectedHabitTag` `LaunchedEffect`) is not composed; instead a small `CircularProgressIndicator` and the text `msg_loading_checkins` (HABITS) or `title_state_loading` (POSTS), tagged `StatsTestTags.PERIOD_LOADING`, inside the `STATS_SCREEN` column.
  - `CALC_ERROR`: `StatsScreenContent` is not composed and nothing replaces it.
  - `StatsScreenDialogs` is composed in every state, so open confirmations stay.
- Produces: the header badge (`rememberSuccessRateIfNeeded`) shows only when the header range's content is `DATA`.
- Produces: `@Composable internal fun StatusLines(errorText: String?, statusLine: StatusLine)` — replaces the error `Text` in `ScaffoldContent` and `DesktopContent` (same slot, above `TimeRangeControls`, also on FEED): error text (as now, error color), then `msg_checkins_calc_failed` (tag `AppShellTestTags.STATUS_CALC_FAILED`), then a row with a 12.dp `CircularProgressIndicator` (2.dp stroke) and `msg_refreshing` (tag `AppShellTestTags.STATUS_REFRESHING`); status texts `bodySmall`, `onSurfaceVariant`; each line independent. The shells call `resolveStatusLine(memosState, habitsState, shell.prewarmInputs)` once.

- [ ] **Step 1: Add the selectors** — `PERIOD_LOADING`, `STATUS_REFRESHING`, `STATUS_CALC_FAILED` constants and the three strings in all 20 locales; no behaviour change. `./gradlew :feature:homescreen:desktopTest` → PASS.

- [ ] **Step 2: Write the failing UI tests** (`PeriodStatusUiTest`, inside `withEnglishLocale`, each case in wide and compact; habits WEEKS `periodStartDate = 2026-11-30`, `today = { 2026-11-30 }`; config memo 2026-11-01 with two habits and a daily memo 2026-11-30 with one done; cache built like `AppScreenshotTest.computeCache` with the same today. "In the period" = matcher `hasAnyAncestor(hasTestTag(StatsTestTags.STATS_SCREEN))`; the sidebar and FAB live outside it.)

HABITS:
- `when the period is loading then the header stays and only the indicator shows` — empty cache, `isInitialLoading = true`, `lastStartedPrewarm = inputs`, `lastFinishedPrewarm = null`: `PERIOD_LABEL` and the "Weeks" tab exist; `PERIOD_LOADING` and text "Loading check-ins…" exist; in the period no `WEEK_MATRIX`, no "1 of 2 habits done", no "No habits configured yet.", no text containing "%" (also none in the header); wide: outside the period "1 of 2 habits done" exists and `AppShellTestTags.SIDEBAR_TRACK_TODAY` `assertIsEnabled()`; compact: the FAB "Track today" exists and is enabled.
- `when the period is loading then the habit filter and open dialogs stay` — wide, `appState.selectedHabitTag = "#habits/exercise"`, `habitsState` with `singleToggleDay` (2026-11-30), `singleToggleHabitTag = "#habits/exercise"` and `singleToggleHabitLabel = "Exercise"` (what `SingleHabitToggleDialog` requires): no `AppAction.UI.SetSelectedHabitTag(null)` recorded; `StatsTestTags.SINGLE_TOGGLE_DIALOG` exists.
- `when the period is loading while refreshing then both show` — ONLINE, `remoteLoadsInFlight = 1`, same habits state: `PERIOD_LOADING` and `STATUS_REFRESHING` exist; no `WEEK_MATRIX`.
- `when data is shown while refreshing then the data stays usable` — ONLINE, cache for the key, `remoteLoadsInFlight = 1`: `STATUS_REFRESHING` exists, `WEEK_MATRIX` exists, compact shows "1 of 2 habits done" in the period; click a matrix cell (`onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag(WEEK_MATRIX)))[0]`) → a `HabitsAction.SingleToggle.RequestSingleHabitToggle` is recorded.
- `when the response is not prewarmed yet then refreshing stays after the request ended` — ONLINE, cache for the key, `remoteLoadsInFlight = 0`, `lastRemoteRevision = 5`, `lastSucceededPrewarmRevision = 4`: `STATUS_REFRESHING` exists.
- `when nothing is refreshing then no refreshing line` — OFFLINE, `remoteLoadsInFlight = 1`, cached: `STATUS_REFRESHING` does not exist.
- `when the calculation failed then neither indicator nor zeros show` — empty cache, `lastFinishedPrewarm = PrewarmOutcome(inputs, true)`: `STATUS_CALC_FAILED` exists; in the period no `PERIOD_LOADING`, no `WEEK_MATRIX`, no "No habits configured yet.", no text containing "0 of" or "%".
- `when calc failed, a load is in flight and a load error exists then all three lines show` — ONLINE, `remoteLoadsInFlight = 1`, `errorMessage = "Server down"`, failed outcome for current inputs, `lastStartedPrewarm = inputs`: text "Server down", `STATUS_CALC_FAILED` and `STATUS_REFRESHING` all exist.
- `when the feed is open while refreshing then the line shows there too` — FEED, ONLINE, in flight 1: `STATUS_REFRESHING` exists.
- `when memos are empty after load then the stale cache is not shown` — memos empty, `initialDataLoaded = true`, cache for exactly `key` (same app mode): no `WEEK_MATRIX`, no text containing "%", "No habits configured yet." exists.

POSTS (`selectedScreen = STATS`, WEEKS, memos include three plain posts in the week; POSTS cache key for the week):
- `when posts are loading then the posts loading text shows` — empty cache, running prewarm: `PERIOD_LOADING` and text "Loading your data" exist; "Loading check-ins…" does not; in the period no "Night" (the weekly time heatmap row label), no "memos today", no "Show memos".
- `when posts calculation failed then the heatmap and list are gone` — failed outcome, empty cache: in the period no `PERIOD_LOADING`, no "Night", no "Show memos".
- `when posts data is shown then the heatmap and list stay` — cached: "Night" and "Show memos" exist in the period.

Screenshots (`AppScreenshotTest`, viewing only): `when period loading then captures loading period`, `when refreshing over data then captures refreshing`.

- [ ] **Step 3: Run to see them fail** — `./gradlew :feature:homescreen:desktopTest --tests '*PeriodStatusUiTest'` → FAIL on behaviour (indicator and status nodes missing, stale content shown).
- [ ] **Step 4: Implement.**
- [ ] **Step 5: Run** — `./gradlew :feature:homescreen:desktopTest :feature:habits:presentation:desktopTest` → PASS; `./gradlew checkJvm` → PASS; `./gradlew screenshotTests`, then open `build/ui-screenshots/{wide,compact}_{light,dark}_*loading_period*` and `*refreshing*` and check them by eye.
- [ ] **Step 6: Commit** — `Show loading, refresh and calculation states for check-ins`

---

### Task 10: Full checks and live scenarios (coordinator, not dispatched to an implementer)

Evidence (screenshots, request logs, notes) goes to `/Users/be1ski/Development/orca/workspace/memos/featherduster/.dopil/week-and-loading-20261128/live/`; nothing here is committed. The user's real Vibits data is never opened.

- [ ] **Step 1:** `JAVA_HOME=<jbr-21> ./gradlew checkAll` → BUILD SUCCESSFUL (includes iOS and Web compilation).
- [ ] **Step 2: Isolation.** Desktop runs as `env -u memos.baseUrl -u memos.token -u MEMOS_BASEURL -u MEMOS_TOKEN JAVA_TOOL_OPTIONS=-Dmemos.env=livetest ./gradlew --no-daemon :app:desktop:run` (`DesktopStoragePaths` reads `memos.env`; the `run` task only sets `vibits.env`; the key names are those of `CONFIG_MEMOS_BASE_URL`/`CONFIG_MEMOS_TOKEN` in `InitializeCredentialsFromEnvUseCase`, in both forms the desktop `LocalConfigProvider` reads). The `run` working directory is `app/desktop`, so `LocalConfigProvider` first reads `app/local.properties`: confirm it does not exist before the start (it does not today; if it appears, stop and ask the user rather than moving it). Before choosing a mode, confirm `~/Library/Application Support/Memos-livetest` was created and prefs use node `space.be1ski.vibits.livetest`, and that the settings form shows no pre-filled base URL or token. Credentials are always `http://127.0.0.1:<port>` and a dummy token. Web: the chrome-devtools browser profile with site data cleared for the dev origin. Android: a debug emulator, app data cleared first (`mobile_clear_app_data`).
- [ ] **Step 3: Mock Memos server** — `live/mock_memos.py` (Python stdlib `http.server`). Every list answer is the `ListMemosResponseDto` object `{"memos": [<MemoDto>...], "nextPageToken": ""}` with `Content-Type: application/json`. `GET /api/memos` with `pageSize=1` (the connection check, `ConnectionTesterImpl`) always answers at once from `live/memos.json`; data loads (`pageSize=200`) answer from `live/memos.json`, or from the next file of `live/sequence/` when it has files, after `live/delay-seconds`, or close the socket when `live/drop` exists. `OPTIONS` and CORS headers (`Access-Control-Allow-Origin: *`, `Access-Control-Allow-Headers: Authorization, Content-Type`). Every request is logged with time, `pageSize` and the fixture served to `live/requests.log`.
- [ ] **Step 4: Fixtures.** A habits config valid on both test dates and daily records on both; one week with a real 0 of 6; distinct fixtures for each sequence response.
- [ ] **Step 5: Scenario 11** — desktop and the Android emulator, Offline with the fixtures entered (or Demo): on «Воспоминания» choose «Месяцы»; on «Привычки» choose «Месяцы» and a past month; restart the process → «Привычки», «Недели», current week, today's column marked; «Воспоминания» opens on «Месяцы» (this checks the `AppFeaturesFactory.create` wiring of the stored posts tab). Screenshots.
- [ ] **Step 6: Scenario 12** — Android: past week, Home, reopen from the icon → period kept. Then, one at a time, each with unsaved input: memo editor with text; daily habits editor with changed toggles on a past date; background, return → the editor, its input and its date in place. Desktop: switch to another window and back. Web: switch browser tabs and back. Screenshots.
- [ ] **Step 7: Scenario 13** — emulator with auto time off, date Sunday, app open on the current week; background; set Monday (`adb shell su root date …`); return (warm): the period stays, «Отметить» opens the editor on Monday, moving to the new week shows check-ins or «Загружаем отметки…», never an empty result. Only then kill and relaunch (cold): the new week is shown.
- [ ] **Step 8: Scenario 14 (Online against the mock)** — а) no cache → full-screen loading; б) cache + `delay-seconds = 6` → cached data with «Обновляем…», the line disappears only after the new values are on screen (compare against the fixture); в) the 0-of-6 week → «0 из 6» with «Обновляем…» during the request, without it after; г) `drop` during refresh → line disappears, data stays, error text shows; д) Web: `sequence/` = [config only, delayed config + check-ins] → «Обновляем…» stays visible until the second response is applied, checked against `requests.log`.
- [ ] **Step 9: Scenario 15** — Web (chrome-devtools): page clock on Tuesday 2026-12-01, app open on that week; switch to another tab; shift the page's `Date` (what `Clock.System.now()` reads) to Wednesday 2026-12-02; the marker is still on Tuesday; return to the tab → before the minute tick and before any tap the «Сегодня» marker is on Wednesday; «Отметить» opens the editor on Wednesday.
- [ ] **Step 10:** iOS is not checked live (`xcrun simctl list runtimes` is empty); record it as not verified live in the report.
