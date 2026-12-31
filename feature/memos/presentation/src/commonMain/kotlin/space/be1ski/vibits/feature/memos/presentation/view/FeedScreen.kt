package space.be1ski.vibits.feature.memos.presentation.view
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_cancel
import space.be1ski.vibits.core.strings.generated.action_delete
import space.be1ski.vibits.core.strings.generated.filter_all
import space.be1ski.vibits.core.strings.generated.filter_config
import space.be1ski.vibits.core.strings.generated.filter_habit_tracking
import space.be1ski.vibits.core.strings.generated.filter_regular
import space.be1ski.vibits.core.strings.generated.label_post_filter
import space.be1ski.vibits.core.strings.generated.msg_feed_empty_all
import space.be1ski.vibits.core.strings.generated.msg_feed_empty_filtered
import space.be1ski.vibits.core.strings.generated.title_delete_memo
import space.be1ski.vibits.core.strings.generated.title_feed_empty
import space.be1ski.vibits.core.ui.Indent
import space.be1ski.vibits.core.ui.SegmentedSelector
import space.be1ski.vibits.core.ui.StatePanel
import space.be1ski.vibits.core.ui.date.DateFormatter
import space.be1ski.vibits.core.ui.icons.Icons
import space.be1ski.vibits.feature.habits.domain.extractDateFromTrackingContent
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.habits.domain.usecase.ExtractHabitsConfigUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.PostFilter
import space.be1ski.vibits.feature.memos.domain.model.canDeleteFromFeed
import space.be1ski.vibits.feature.memos.domain.model.isConfigPost
import space.be1ski.vibits.feature.memos.domain.model.writtenAt
import space.be1ski.vibits.feature.memos.domain.usecase.FilterMemosByTypeUseCase

/**
 * Feed tab showing the raw memos list.
 */
@OptIn(androidx.compose.material.ExperimentalMaterialApi::class)
@Composable
fun FeedScreen(
  memos: List<Memo>,
  dateFormatter: DateFormatter,
  activeFilter: PostFilter = PostFilter.ALL,
  isRefreshing: Boolean = false,
  enablePullRefresh: Boolean = true,
  demoMode: Boolean = false,
  callbacks: FeedCallbacks,
  state: FeedScreenState,
) {
  val pullRefreshState = rememberPullRefreshState(isRefreshing, callbacks.onRefresh)
  val filteredMemos = remember(memos, activeFilter) { FilterMemosByTypeUseCase(memos, activeFilter) }
  val timeZone = TimeZoneContext.System.currentTimeZone()
  val habitsTimeline = remember(memos, timeZone) { ExtractHabitsConfigUseCase(memos, timeZone) }

  Column(modifier = Modifier.fillMaxSize().testTag(FeedTestTags.FEED_SCREEN)) {
    FeedFilterSelector(activeFilter, callbacks.onFilterChange)
    FeedContent(
      filteredMemos = filteredMemos,
      habitsTimeline = habitsTimeline,
      timeZone = timeZone,
      activeFilter = activeFilter,
      dateFormatter = dateFormatter,
      demoMode = demoMode,
      callbacks = callbacks,
      listState = state.listState,
      enablePullRefresh = enablePullRefresh,
      isRefreshing = isRefreshing,
      pullRefreshState = pullRefreshState,
      onDeleteRequest = { state.memoToDelete = it },
    )
  }

  // The question is about the text that was read: a refresh that changes or removes it withdraws the question for good
  val memoToDelete = state.memoToDelete?.let { asked -> memos.find { it.name == asked.name && it.content == asked.content } }
  SideEffect { if (memoToDelete == null) state.memoToDelete = null }
  FeedDeleteConfirmation(
    memo = memoToDelete,
    onConfirm = {
      callbacks.onDeleteMemo?.invoke(it)
      state.memoToDelete = null
    },
    onDismiss = { state.memoToDelete = null },
  )
}

@Composable
private fun FeedFilterSelector(
  activeFilter: PostFilter,
  onFilterChange: (PostFilter) -> Unit,
) {
  Column(modifier = Modifier.padding(horizontal = Indent.s, vertical = Indent.s)) {
    SegmentedSelector(
      label = stringResource(Res.string.label_post_filter),
      options = listOf(PostFilter.ALL, PostFilter.CONFIG, PostFilter.HABIT_TRACKING, PostFilter.REGULAR),
      selected = activeFilter,
      onSelect = onFilterChange,
      optionLabel = { filter ->
        when (filter) {
          PostFilter.ALL -> stringResource(Res.string.filter_all)
          PostFilter.CONFIG -> stringResource(Res.string.filter_config)
          PostFilter.HABIT_TRACKING -> stringResource(Res.string.filter_habit_tracking)
          PostFilter.REGULAR -> stringResource(Res.string.filter_regular)
        }
      },
    )
  }
}

@Suppress("LongParameterList")
@OptIn(androidx.compose.material.ExperimentalMaterialApi::class)
@Composable
private fun FeedContent(
  filteredMemos: List<Memo>,
  habitsTimeline: List<HabitsConfigEntry>,
  timeZone: TimeZone,
  activeFilter: PostFilter,
  dateFormatter: DateFormatter,
  demoMode: Boolean,
  callbacks: FeedCallbacks,
  listState: LazyListState,
  enablePullRefresh: Boolean,
  isRefreshing: Boolean,
  pullRefreshState: androidx.compose.material.pullrefresh.PullRefreshState,
  onDeleteRequest: (Memo) -> Unit,
) {
  StayAtStart(listState, filteredMemos)
  // A key that comes twice crashes the list, and in an Offline file edited by hand names can be the same or missing.
  // Without keys every memo is shown, only the place of the reader is not kept.
  val memoKey: ((Memo) -> Any)? =
    remember(filteredMemos) {
      val hasUniqueNames = filteredMemos.distinctBy { it.name }.size == filteredMemos.size
      if (hasUniqueNames) Memo::name else null
    }
  val containerModifier = if (enablePullRefresh) Modifier.pullRefresh(pullRefreshState) else Modifier
  Box(modifier = Modifier.fillMaxSize().then(containerModifier)) {
    if (filteredMemos.isEmpty()) {
      // The pull gesture reaches only a container that scrolls.
      LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
          Box(modifier = Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
            FeedEmptyState(isFiltered = activeFilter != PostFilter.ALL, modifier = Modifier.padding(horizontal = Indent.xl))
          }
        }
      }
    } else {
      LazyColumn(modifier = Modifier.fillMaxSize(), state = listState, verticalArrangement = Arrangement.spacedBy(Indent.s)) {
        items(filteredMemos, key = memoKey) { memo ->
          FeedMemoCard(
            memo = memo,
            habitsTimeline = habitsTimeline,
            dateFormatter = dateFormatter,
            timeZone = timeZone,
            demoMode = demoMode,
            canDelete = callbacks.onDeleteMemo != null && memo.canDeleteFromFeed,
            onClick = { callbacks.onMemoClick(memo) },
            onDelete = { onDeleteRequest(memo) },
          )
        }
      }
    }
    if (enablePullRefresh) {
      PullRefreshIndicator(
        refreshing = isRefreshing,
        state = pullRefreshState,
        modifier = Modifier.align(Alignment.TopCenter),
      )
    }
  }
}

/** The keys hold on to the first visible memo, so at the start of the feed a new one would come in out of sight above it. */
@Composable
private fun StayAtStart(
  listState: LazyListState,
  memos: List<Memo>,
) {
  // An effect, because a read of the position in the composition would recompose the feed at every scroll.
  DisposableEffect(listState, memos) {
    if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) listState.requestScrollToItem(0)
    onDispose {}
  }
}

@Suppress("LongParameterList")
@Composable
private fun FeedMemoCard(
  memo: Memo,
  habitsTimeline: List<HabitsConfigEntry>,
  dateFormatter: DateFormatter,
  timeZone: TimeZone,
  demoMode: Boolean,
  canDelete: Boolean,
  onClick: () -> Unit,
  onDelete: () -> Unit,
) {
  Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
    Row(
      modifier = Modifier.padding(start = Indent.m, top = Indent.s, bottom = Indent.s, end = Indent.xs),
      verticalAlignment = Alignment.Top,
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(Indent.x2s),
      ) {
        MemoCardContent(
          memo = memo,
          habitsTimeline = habitsTimeline,
          dateFormatter = dateFormatter,
          timeZone = timeZone,
          demoMode = demoMode,
        )
      }
      if (canDelete) {
        IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
          Icon(
            imageVector = Icons.Filled.Delete,
            contentDescription = stringResource(Res.string.action_delete),
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun FeedDeleteConfirmation(
  memo: Memo?,
  onConfirm: (Memo) -> Unit,
  onDismiss: () -> Unit,
) {
  if (memo == null) return
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(Res.string.title_delete_memo)) },
    confirmButton = {
      Button(
        onClick = { onConfirm(memo) },
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
      ) {
        Text(stringResource(Res.string.action_delete))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(Res.string.action_cancel))
      }
    },
  )
}

@Composable
private fun MemoCardContent(
  memo: Memo,
  habitsTimeline: List<HabitsConfigEntry>,
  dateFormatter: DateFormatter,
  timeZone: TimeZone,
  demoMode: Boolean,
) {
  val trackedDate = extractDateFromTrackingContent(memo.content)
  when {
    memo.isConfigPost -> {
      HabitsConfigCard(memo = memo, dateFormatter = dateFormatter, demoMode = demoMode)
    }
    trackedDate != null -> {
      HabitsTrackingCard(
        memo = memo,
        trackedDate = trackedDate,
        habitsTimeline = habitsTimeline,
        dateFormatter = dateFormatter,
        demoMode = demoMode,
      )
    }
    else -> {
      val dateLabel = memoDateLabel(memo, timeZone, dateFormatter)
      if (dateLabel.isNotBlank()) {
        Text(dateLabel, style = MaterialTheme.typography.labelSmall)
      }
      Text(memo.content, style = MaterialTheme.typography.bodyMedium)
    }
  }
}

private fun memoDateLabel(
  memo: Memo,
  timeZone: TimeZone,
  formatter: DateFormatter,
): String {
  val instant = memo.writtenAt ?: return ""
  return formatter.dateTime(instant.toLocalDateTime(timeZone))
}

@Composable
private fun FeedEmptyState(
  isFiltered: Boolean,
  modifier: Modifier = Modifier,
) {
  StatePanel(
    title = stringResource(Res.string.title_feed_empty),
    message =
      if (isFiltered) {
        stringResource(Res.string.msg_feed_empty_filtered)
      } else {
        stringResource(Res.string.msg_feed_empty_all)
      },
    icon = {
      Icon(
        imageVector = Icons.Outlined.Description,
        contentDescription = null,
        modifier = Modifier.size(48.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    },
    modifier = modifier.testTag(FeedTestTags.FEED_EMPTY_STATE),
  )
}
