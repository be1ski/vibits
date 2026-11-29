package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.date.DateFormatter
import space.be1ski.vibits.core.ui.theme.LocalWideLayout
import space.be1ski.vibits.core.utils.date.quarterIndex
import space.be1ski.vibits.core.utils.date.startOfWeek
import space.be1ski.vibits.feature.habits.domain.model.ActivityMode
import space.be1ski.vibits.feature.habits.domain.model.ActivityRange
import space.be1ski.vibits.feature.habits.domain.parseConfigFromContent
import space.be1ski.vibits.feature.habits.domain.usecase.CalculateActivityRangeDeltaUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.IsActivityRangeBeforeUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.NavigateActivityRangeUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.state.ActivityCacheKey
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.state.PrewarmInputs
import space.be1ski.vibits.feature.habits.presentation.view.StatsScreen
import space.be1ski.vibits.feature.habits.presentation.view.StatsScreenState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.resolvePeriodContent
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import space.be1ski.vibits.feature.memos.domain.usecase.ClassifyPostTypeUseCase
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.view.FeedCallbacks
import space.be1ski.vibits.feature.memos.presentation.view.FeedScreen
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab

private const val PAGER_CENTER_PAGE = 500

@Composable
internal fun SwipeableTabContent(
  memosState: MemosState,
  appState: AppState,
  currentRange: ActivityRange,
  minRange: ActivityRange?,
  activityRange: ActivityRange,
  habitsState: HabitsState,
  onHabitsAction: (HabitsAction) -> Unit,
  onAppAction: (AppAction) -> Unit,
  dateFormatter: DateFormatter,
  dispatchMemos: (MemosAction) -> Unit = {},
  feedListState: LazyListState,
  today: LocalDate,
  prewarmInputs: PrewarmInputs,
  onTrackToday: () -> Unit,
) {
  val wideLayout = LocalWideLayout.current
  if (appState.selectedScreen == Screen.FEED) {
    FeedScreen(
      memos = memosState.memos,
      dateFormatter = dateFormatter,
      activeFilter = memosState.activePostFilter,
      isRefreshing = memosState.isLoading,
      enablePullRefresh = !wideLayout,
      demoMode = appState.isDemoMode,
      callbacks =
        FeedCallbacks(
          onFilterChange = { filter -> dispatchMemos(MemosAction.Loading.ChangePostFilter(filter)) },
          onMemoClick = { memo ->
            handleMemoClick(
              memo = memo,
              memos = memosState.memos,
              onMemosAction = dispatchMemos,
              onHabitsAction = onHabitsAction,
            )
          },
          onDeleteMemo = { memo -> dispatchMemos(MemosAction.Crud.DeleteMemo(memo.name)) },
        ),
      listState = feedListState,
    )
    return
  }

  val selectedTab =
    when (appState.selectedScreen) {
      Screen.HABITS -> appState.habitsTimeRangeTab
      Screen.STATS -> appState.postsTimeRangeTab
      Screen.FEED -> appState.habitsTimeRangeTab
      Screen.SETTINGS -> appState.habitsTimeRangeTab
    }

  // Key the entire pager on selectedTab to force re-initialization when tab changes
  // This prevents flickering where old page content is briefly visible
  key(selectedTab) {
    SwipeablePagerContent(
      memosState = memosState,
      appState = appState,
      currentRange = currentRange,
      minRange = minRange,
      activityRange = activityRange,
      habitsState = habitsState,
      onHabitsAction = onHabitsAction,
      onAppAction = onAppAction,
      dateFormatter = dateFormatter,
      today = today,
      prewarmInputs = prewarmInputs,
      onTrackToday = onTrackToday,
    )
  }
}

@Composable
private fun SwipeablePagerContent(
  memosState: MemosState,
  appState: AppState,
  currentRange: ActivityRange,
  minRange: ActivityRange?,
  activityRange: ActivityRange,
  habitsState: HabitsState,
  onHabitsAction: (HabitsAction) -> Unit,
  onAppAction: (AppAction) -> Unit,
  dateFormatter: DateFormatter,
  today: LocalDate,
  prewarmInputs: PrewarmInputs,
  onTrackToday: () -> Unit,
) {
  val currentActivityRange by rememberUpdatedState(activityRange)
  val currentDelta =
    remember(activityRange, currentRange) {
      CalculateActivityRangeDeltaUseCase(currentRange, activityRange)
    }
  val minDelta = pagerMinDelta(minRange, currentRange, activityRange)

  // A new date range or lower bound changes what each page index means; recreate the pager so
  // its settledPage collector never maps an index through the old binding.
  key(currentRange, minDelta) {
    val maxDelta = 0
    val pageCount = maxDelta - minDelta + 1
    val initialPage = (currentDelta - minDelta).coerceIn(0, pageCount - 1)

    // Not saveable: a restored page would map through the new opening's binding.
    val pagerState = remember { PagerState(currentPage = initialPage, pageCount = { pageCount }) }

    LaunchedEffect(currentDelta, minDelta) {
      val targetPage = (currentDelta - minDelta).coerceIn(0, pageCount - 1)
      if (pagerState.currentPage != targetPage) {
        pagerState.scrollToPage(targetPage)
      }
    }

    LaunchedEffect(pagerState, minDelta) {
      snapshotFlow { pagerState.settledPage }.collect { page ->
        val delta = page + minDelta
        val newRange = NavigateActivityRangeUseCase(currentRange, delta)
        if (newRange != currentActivityRange) {
          onAppAction(AppAction.TimeRange.SetActivityRange(newRange))
          onHabitsAction(HabitsAction.Selection.ClearSelection)
        }
      }
    }

    HorizontalPager(
      state = pagerState,
      modifier = Modifier.fillMaxSize().testTag(AppShellTestTags.PERIOD_PAGER),
      beyondViewportPageCount = 0,
      pageSpacing = Indent.xl,
      key = { it },
    ) { page ->
      val delta = page + minDelta
      val pageRange = NavigateActivityRangeUseCase(currentRange, delta)
      Box(Modifier.testTag(AppShellTestTags.periodPageTag(pageRange))) {
        MemosTabContent(
          memosState = memosState,
          appState = appState,
          activityRange = pageRange,
          habitsState = habitsState,
          onHabitsAction = onHabitsAction,
          onAppAction = onAppAction,
          dateFormatter = dateFormatter,
          today = today,
          prewarmInputs = prewarmInputs,
          onTrackToday = onTrackToday,
        )
      }
    }
  }
}

@Composable
private fun MemosTabContent(
  memosState: MemosState,
  appState: AppState,
  activityRange: ActivityRange,
  habitsState: HabitsState,
  onHabitsAction: (HabitsAction) -> Unit,
  onAppAction: (AppAction) -> Unit,
  dateFormatter: DateFormatter,
  today: LocalDate,
  prewarmInputs: PrewarmInputs,
  onTrackToday: () -> Unit,
) {
  val wideLayout = LocalWideLayout.current
  val memos = memosState.memos

  fun periodContent(mode: ActivityMode) =
    resolvePeriodContent(ActivityCacheKey(activityRange, mode, appState.appMode), memosState, habitsState, prewarmInputs)

  when (appState.selectedScreen) {
    Screen.HABITS ->
      StatsScreen(
        state =
          StatsScreenState(
            memos = memos,
            range = activityRange,
            activityMode = ActivityMode.HABITS,
            useVerticalScroll = true,
            enablePullRefresh = false,
            demoMode = appState.isDemoMode,
            wideLayout = wideLayout,
            selectedHabitTag = appState.selectedHabitTag,
            today = today,
          ),
        appMode = appState.appMode,
        periodContent = periodContent(ActivityMode.HABITS),
        dateFormatter = dateFormatter,
        habitsState = habitsState,
        onHabitsAction = onHabitsAction,
        onTrackToday = onTrackToday,
        onSelectedHabitTagChange = { onAppAction(AppAction.UI.SetSelectedHabitTag(it)) },
      )
    Screen.STATS ->
      StatsScreen(
        state =
          StatsScreenState(
            memos = memos,
            range = activityRange,
            activityMode = ActivityMode.POSTS,
            useVerticalScroll = true,
            enablePullRefresh = false,
            demoMode = appState.isDemoMode,
            postsListExpanded = appState.postsListExpanded,
            wideLayout = wideLayout,
            today = today,
          ),
        appMode = appState.appMode,
        periodContent = periodContent(ActivityMode.POSTS),
        dateFormatter = dateFormatter,
        habitsState = habitsState,
        onHabitsAction = onHabitsAction,
        onTrackToday = onTrackToday,
        onPostsListExpandedChange = { onAppAction(AppAction.UI.SetPostsListExpanded(it)) },
      )
    Screen.FEED -> Unit
    Screen.SETTINGS -> Unit
  }
}

internal fun activityRangeForAppState(
  appState: AppState,
  today: LocalDate,
): ActivityRange {
  val date = appState.periodStartDate
  val selected =
    when (appState.currentTimeRangeTab) {
      TimeRangeTab.WEEKS -> ActivityRange.Week(startOfWeek(date))
      TimeRangeTab.MONTHS -> ActivityRange.Month(date.year, date.month)
      TimeRangeTab.QUARTERS -> ActivityRange.Quarter(date.year, quarterIndex(date))
      TimeRangeTab.YEARS -> ActivityRange.Year(date.year)
    }
  val current = currentRangeForTab(appState.currentTimeRangeTab, today)
  return if (IsActivityRangeBeforeUseCase(current, selected)) current else selected
}

internal fun pagerMinDelta(
  minRange: ActivityRange?,
  currentRange: ActivityRange,
  selectedRange: ActivityRange,
): Int =
  minOf(
    minRange?.let { CalculateActivityRangeDeltaUseCase(currentRange, it) } ?: -PAGER_CENTER_PAGE,
    CalculateActivityRangeDeltaUseCase(currentRange, selectedRange),
    0,
  )

internal fun currentRangeForTab(
  tab: TimeRangeTab,
  today: LocalDate,
): ActivityRange =
  when (tab) {
    TimeRangeTab.WEEKS -> ActivityRange.Week(startOfWeek(today))
    TimeRangeTab.MONTHS -> ActivityRange.Month(today.year, today.month)
    TimeRangeTab.QUARTERS -> ActivityRange.Quarter(today.year, quarterIndex(today))
    TimeRangeTab.YEARS -> ActivityRange.Year(today.year)
  }

internal fun minRangeForTab(
  tab: TimeRangeTab,
  earliestDate: LocalDate?,
): ActivityRange? {
  if (earliestDate == null) {
    return null
  }
  return when (tab) {
    TimeRangeTab.WEEKS -> ActivityRange.Week(startOfWeek(earliestDate))
    TimeRangeTab.MONTHS -> ActivityRange.Month(earliestDate.year, earliestDate.month)
    TimeRangeTab.QUARTERS -> ActivityRange.Quarter(earliestDate.year, quarterIndex(earliestDate))
    TimeRangeTab.YEARS -> ActivityRange.Year(earliestDate.year)
  }
}

private fun handleMemoClick(
  memo: Memo,
  memos: List<Memo>,
  onMemosAction: (MemosAction) -> Unit,
  onHabitsAction: (HabitsAction) -> Unit,
) {
  val postType = ClassifyPostTypeUseCase(memo)
  val timeZone = TimeZone.currentSystemDefault()
  val configEntries = ExtractHabitsConfigUseCase(memos, timeZone)
  val currentConfig = configEntries.lastOrNull()?.habits ?: emptyList()

  when (postType) {
    PostFilter.CONFIG -> {
      // Parse config from the clicked memo using domain logic
      val clickedConfig = parseConfigFromContent(memo.content)
      onHabitsAction(HabitsAction.Config.OpenConfigDialog(clickedConfig, existingMemo = memo))
    }
    PostFilter.HABIT_TRACKING -> {
      onHabitsAction(HabitsAction.Editor.OpenEditor(config = currentConfig, memo = memo))
    }
    else -> {
      onMemosAction(MemosAction.EditDialog.ShowEditDialog(memo))
    }
  }
}
