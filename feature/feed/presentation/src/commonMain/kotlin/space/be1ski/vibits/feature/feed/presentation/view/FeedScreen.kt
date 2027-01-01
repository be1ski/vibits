package space.be1ski.vibits.feature.feed.presentation.view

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
import androidx.compose.material.ExperimentalMaterialApi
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
import space.be1ski.vibits.contract.Thought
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
import space.be1ski.vibits.feature.feed.presentation.FeedCard
import space.be1ski.vibits.feature.feed.presentation.PostFilter
import space.be1ski.vibits.feature.feed.presentation.feedCards
import space.be1ski.vibits.feature.journal.domain.Journal

/** The lists, days and thoughts of the journal as cards, the newest first. */
@OptIn(ExperimentalMaterialApi::class)
@Composable
fun FeedScreen(
  journal: Journal,
  dateFormatter: DateFormatter,
  activeFilter: PostFilter,
  isRefreshing: Boolean,
  enablePullRefresh: Boolean,
  demoMode: Boolean,
  callbacks: FeedCallbacks,
  state: FeedScreenState,
) {
  val pullRefreshState = rememberPullRefreshState(isRefreshing, callbacks.onRefresh)
  val timeZone = TimeZoneContext.System.currentTimeZone()
  val cards = remember(journal, activeFilter, timeZone) { feedCards(journal, activeFilter, timeZone) }

  Column(modifier = Modifier.fillMaxSize().testTag(FeedTestTags.FEED_SCREEN)) {
    FeedFilterSelector(activeFilter, callbacks.onFilterChange)
    val containerModifier = if (enablePullRefresh) Modifier.pullRefresh(pullRefreshState) else Modifier
    Box(modifier = Modifier.fillMaxSize().then(containerModifier)) {
      StayAtStart(state.listState, cards)
      if (cards.isEmpty()) {
        EmptyFeed(isFiltered = activeFilter != PostFilter.ALL)
      } else {
        FeedCards(cards, dateFormatter, timeZone, demoMode, callbacks, state)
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

  // The question is about the text that was read: a pass that changes or removes it withdraws the question for good
  val thoughtToDelete =
    state.thoughtToDelete?.let { asked -> journal.thoughts.find { it.id == asked.id && it.text == asked.text } }
  SideEffect { if (thoughtToDelete == null) state.thoughtToDelete = null }
  if (thoughtToDelete != null) {
    DeleteQuestion(
      onConfirm = {
        callbacks.onDeleteThought?.invoke(thoughtToDelete)
        state.thoughtToDelete = null
      },
      onDismiss = { state.thoughtToDelete = null },
    )
  }
}

@Composable
private fun FeedFilterSelector(
  activeFilter: PostFilter,
  onFilterChange: (PostFilter) -> Unit,
) {
  Column(modifier = Modifier.padding(horizontal = Indent.s, vertical = Indent.s)) {
    SegmentedSelector(
      label = stringResource(Res.string.label_post_filter),
      options = PostFilter.entries,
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

/** The keys hold on to the first visible card, so at the start of the feed a new one would come in out of sight above it. */
@Composable
private fun StayAtStart(
  listState: LazyListState,
  cards: List<FeedCard>,
) {
  // An effect, because a read of the position in the composition would recompose the feed at every scroll.
  DisposableEffect(listState, cards) {
    if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) listState.requestScrollToItem(0)
    onDispose {}
  }
}

@Composable
private fun FeedCards(
  cards: List<FeedCard>,
  dateFormatter: DateFormatter,
  timeZone: TimeZone,
  demoMode: Boolean,
  callbacks: FeedCallbacks,
  state: FeedScreenState,
) {
  // A key that comes twice crashes the list, and a document edited by hand can have an id or a date twice.
  // Without keys every card is shown, only the place of the reader is not kept.
  val key: ((FeedCard) -> Any)? =
    remember(cards) {
      val hasUniqueKeys = cards.distinctBy { it.key }.size == cards.size
      if (hasUniqueKeys) FeedCard::key else null
    }
  LazyColumn(modifier = Modifier.fillMaxSize(), state = state.listState, verticalArrangement = Arrangement.spacedBy(Indent.s)) {
    items(cards, key = key) { card ->
      when (card) {
        is FeedCard.OfList ->
          CardFrame(onClick = { callbacks.onListClick(card.list) }, onDelete = null) {
            HabitListContent(card.list, dateFormatter, timeZone, demoMode)
          }
        is FeedCard.OfDay ->
          CardFrame(onClick = { callbacks.onDayClick(card.day) }, onDelete = null) {
            DayContent(card, dateFormatter, demoMode)
          }
        is FeedCard.OfThought ->
          CardFrame(
            onClick = { callbacks.onThoughtClick(card.thought) },
            onDelete = callbacks.onDeleteThought?.let { { state.thoughtToDelete = card.thought } },
          ) {
            ThoughtContent(card.thought, dateFormatter, timeZone)
          }
      }
    }
  }
}

/** A text, because Android saves the key of the first visible card. */
private val FeedCard.key: String
  get() =
    when (this) {
      is FeedCard.OfList -> "list ${list.id}"
      is FeedCard.OfDay -> "day ${day.date}"
      is FeedCard.OfThought -> "thought ${thought.id}"
    }

@Composable
private fun CardFrame(
  onClick: () -> Unit,
  onDelete: (() -> Unit)?,
  content: @Composable () -> Unit,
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
        content()
      }
      if (onDelete != null) {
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
private fun ThoughtContent(
  thought: Thought,
  dateFormatter: DateFormatter,
  timeZone: TimeZone,
) {
  Text(
    text = dateFormatter.dateTime(thought.writtenAt.instant.toLocalDateTime(timeZone)),
    style = MaterialTheme.typography.labelSmall,
  )
  Text(thought.text, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun DeleteQuestion(
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(Res.string.title_delete_memo)) },
    confirmButton = {
      Button(
        onClick = onConfirm,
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
private fun EmptyFeed(isFiltered: Boolean) {
  // The pull gesture reaches only a container that scrolls.
  LazyColumn(modifier = Modifier.fillMaxSize()) {
    item {
      Box(modifier = Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
        StatePanel(
          title = stringResource(Res.string.title_feed_empty),
          message = stringResource(if (isFiltered) Res.string.msg_feed_empty_filtered else Res.string.msg_feed_empty_all),
          icon = {
            Icon(
              imageVector = Icons.Outlined.Description,
              contentDescription = null,
              modifier = Modifier.size(48.dp),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          },
          modifier = Modifier.padding(horizontal = Indent.xl).testTag(FeedTestTags.FEED_EMPTY_STATE),
        )
      }
    }
  }
}
