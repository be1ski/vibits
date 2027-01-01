package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.feed.presentation.view.FeedTestTags
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.moment
import kotlin.test.Test
import kotlin.test.assertEquals

private const val SOME_HELD = "The server did not accept some of your changes"
private const val TOO_LONG = "A text is too long for the server"
private const val FAILURE = "Couldn't refresh data from the server"

/** The line under the status of the app, the dot, and the way from both to the dialog and back. */
@OptIn(ExperimentalTestApi::class)
class HeldChangesUiTest {
  private val day = LocalDate(2026, 12, 30)
  private val waiting = Unsent(putThought("op-waiting"), madeAt = moment("2026-12-30T08:00:00Z"), error = null)
  private val refused = waiting.copy(command = putThought("op-refused"), error = errorOf("future_rule"))
  private val tooLong = waiting.copy(command = putThought("op-long"), error = errorOf("too_long"))
  private val online = loadedView(emptyJournal, AppMode.ONLINE)

  @Test
  fun `when changes are held then the line names a text that is too long, with and without a failure of the server`() =
    inBothLayouts { wideLayout ->
      listOf(listOf(refused) to SOME_HELD, listOf(refused, tooLong) to TOO_LONG).forEach { (held, text) ->
        listOf(SyncState.Idle, SyncState.NoConnection).forEach { state ->
          show(online.copy(unsent = held, state = state), AppMode.ONLINE, wideLayout)

          onNodeWithTag(AppShellTestTags.STATUS_HELD).assertIsDisplayed()
          onNodeWithText(text).assertIsDisplayed()
          onNodeWithText("Show").assertIsDisplayed()
          assertEquals(1, count(SOME_HELD) + count(TOO_LONG))
          assertEquals(if (state == SyncState.Idle) 0 else 1, count(FAILURE))
        }
      }
    }

  @Test
  fun `when nothing is held, or the mode does not own what is held, then there is no line`() =
    inBothLayouts { wideLayout ->
      listOf(
        AppMode.ONLINE to listOf(waiting),
        AppMode.OFFLINE to listOf(refused),
        AppMode.DEMO to listOf(refused),
      ).forEach { (mode, unsent) ->
        show(online.copy(unsent = unsent), mode, wideLayout)

        onNodeWithTag(AppShellTestTags.STATUS_HELD).assertDoesNotExist()
      }
    }

  @Test
  fun `when nothing is held then the dot opens the log and Close closes it`() =
    onlineAppTest(unsent = listOf(waiting)) {
      onNodeWithContentDescription("1 pending change").performClick()
      onNodeWithTag(FeedTestTags.SYNC_LOG_DIALOG).assertIsDisplayed()

      onNodeWithText("Close").performClick()
      onNodeWithTag(FeedTestTags.SYNC_LOG_DIALOG).assertDoesNotExist()
    }

  @Test
  fun `when a change is held then the line and the dot open the dialog, Close answers nothing and a button goes to the journal`() =
    onlineAppTest(unsent = listOf(refused, waiting)) { journal ->
      onNodeWithText("Show").performClick()
      onNodeWithTag(FeedTestTags.HELD_CHANGES_DIALOG).assertIsDisplayed()
      onNodeWithText("Close").performClick()
      onNodeWithTag(FeedTestTags.HELD_CHANGES_DIALOG).assertDoesNotExist()
      assertEquals(emptyList(), journal.calls)

      onNodeWithContentDescription("Sync failed, Changes not accepted: 1, 1 pending change").performClick()
      onNodeWithText("Send again").performClick()
      waitForIdle()
      assertEquals(listOf("sendAgain op-refused"), journal.calls)

      runOnUiThread { journal.view.update { it.copy(unsent = listOf(waiting)) } }
      waitForIdle()
      onNodeWithTag(FeedTestTags.HELD_CHANGES_DIALOG).assertDoesNotExist()
      onNodeWithTag(AppShellTestTags.STATUS_HELD).assertDoesNotExist()
    }

  private fun putThought(id: String) = PutThought(id, "note of $id", "A note", moment("2026-12-30T08:00:00Z"), base = null)

  private fun errorOf(code: String) = buildJsonObject { put("code", code) }

  private fun ComposeUiTest.count(text: String): Int = onAllNodesWithText(text).fetchSemanticsNodes().size

  private fun ComposeUiTest.show(
    view: JournalView,
    mode: AppMode,
    wideLayout: Boolean,
  ) {
    val appState = AppState(appMode = mode, periodStartDate = LocalDate(2026, 12, 28))
    setVibitsAppForTest(testFeatures(appState, FeedState(view), HabitsState()), { day }, { day }, wideLayout)
  }

  private fun onlineAppTest(
    unsent: List<Unsent>,
    block: ComposeUiTest.(FakeJournalRepository) -> Unit,
  ) = inBothLayouts { wideLayout ->
    val app = TestFeaturesGraph(AppFakes(AppMode.ONLINE))
    val journal = app.fakes.journals.of(AppMode.ONLINE)
    journal.view.update { it.copy(unsent = unsent) }
    try {
      setContent { VibitsTheme(wideLayout = wideLayout) { TestAppRoot(app) } }
      waitForIdle()
      block(journal)
    } finally {
      app.close()
    }
  }
}
