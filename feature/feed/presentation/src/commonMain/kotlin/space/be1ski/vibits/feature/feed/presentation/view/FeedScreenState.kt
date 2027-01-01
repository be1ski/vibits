package space.be1ski.vibits.feature.feed.presentation.view

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import space.be1ski.vibits.contract.Thought

/** What the feed keeps when another layout replaces the one around it. */
class FeedScreenState(
  val listState: LazyListState,
) {
  var thoughtToDelete by mutableStateOf<Thought?>(null)
}

/**
 * The place of the reader stays. An open question before a deletion does not wait for another [owner] of the journal, nor for
 * the next [visit]: what the home screen shows in place of the feed.
 */
@Composable
fun rememberFeedScreenState(
  owner: String?,
  vararg visit: Any?,
): FeedScreenState {
  val listState = rememberLazyListState()
  return remember(listState, owner, *visit) { FeedScreenState(listState) }
}
