package space.be1ski.vibits.feature.memos.presentation.view

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import space.be1ski.vibits.feature.memos.domain.model.Memo

/** What the feed keeps when another layout replaces the one around it. */
class FeedScreenState(
  val listState: LazyListState,
) {
  var memoToDelete by mutableStateOf<Memo?>(null)
}
