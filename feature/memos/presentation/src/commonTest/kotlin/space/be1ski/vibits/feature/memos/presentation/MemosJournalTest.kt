package space.be1ski.vibits.feature.memos.presentation

import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.reducer.memosReducer
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.time.Instant

class MemosJournalTest {
  private val list = memo("memos/list", "#habits/config\n\nWater | #habits/water | #2196F3", "2027-01-04T08:00:00Z")
  private val day = memo("memos/day", "#habits/daily 2027-01-05\n\n#habits/water", "2027-01-05T08:00:00Z")
  private val text = memo("memos/text", "Text", "2027-01-05T09:00:00Z")
  private val failure = ServerFailure(null, ServerFailure.Retry.LOAD)

  @Test
  fun `when an action changes the memos then the journal is made of them`() {
    val shown = MemosState(memos = listOf(list))
    val changes =
      listOf(
        MemosState() to MemosAction.Loading.CachedMemosLoaded(listOf(list, day)),
        shown to MemosAction.Loading.MemosLoaded(listOf(list, day)),
        shown.copy(remoteLoadsInFlight = 1) to MemosAction.Loading.RemoteMemosLoaded(listOf(list, text), conflicts = emptyList()),
        shown.copy(remoteLoadsInFlight = 1) to MemosAction.Loading.RemoteMemosFailed(failure, memos = listOf(list, text), conflicts = null),
        shown to MemosAction.Loading.ResetForModeChange(AppMode.OFFLINE),
        shown to MemosAction.Crud.MemoCreated(text, attemptId = 1),
        shown to MemosAction.Crud.MemoUpdated(list.copy(content = "#habits/config\n\nGym"), shownName = list.name, attemptId = 1),
        shown to MemosAction.Crud.MemoDeleted(list.name, shownName = list.name),
        shown to MemosAction.Sync.SyncCompleted(listOf(list, day, text), conflicts = emptyList()),
        shown to MemosAction.Sync.SyncFailed(failure, memos = listOf(day), conflicts = null),
      )

    changes.forEach { (before, action) ->
      memosReducer.test(before) {
        send(action)

        assertNotEquals(before.journal, state.journal, "$action")
        assertEquals(journalOf(state.memos), state.journal, "$action")
      }
    }
  }

  private fun memo(
    name: String,
    content: String,
    createTime: String,
  ) = Memo(name, content, createTime = Instant.parse(createTime))
}
