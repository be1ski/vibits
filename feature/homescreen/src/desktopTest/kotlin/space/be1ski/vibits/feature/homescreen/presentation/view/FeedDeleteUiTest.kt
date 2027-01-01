package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.effect.FeedEffect
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.effect.AppEffect
import space.be1ski.vibits.feature.homescreen.presentation.testJournals
import space.be1ski.vibits.feature.homescreen.presentation.testStoredSettings
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class FeedDeleteUiTest {
  private val today = LocalDate(2026, 11, 30)
  private val thoughts = List(3) { thought("Memo $it", "${today}T12:00:00Z", id = "$it") }
  private val feed = AppState(appMode = AppMode.OFFLINE, selectedScreen = Screen.FEED, periodStartDate = today)
  private val appFeature = RecordingFeature<AppAction, AppState, AppEffect, Nothing>(feed)
  private val feedFeature =
    RecordingFeature<FeedAction, FeedState, FeedEffect, Nothing>(loadedFeed(journal(thoughts = thoughts), AppMode.OFFLINE))
  private val settingsFeature =
    RecordingFeature<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>(SettingsState())
  private var wideLayout by mutableStateOf(false)

  @Test
  fun `when the layout changes there and back then the open question still deletes its memo and only once`() =
    runFeedTest {
      askToDeleteSecondMemo()

      wideLayout = true
      waitForIdle()
      onNodeWithText("Delete memo?").assertExists()
      wideLayout = false
      confirmDelete()

      assertDeleted(thoughts[1])
      assertQuestionClosed()
    }

  @Test
  fun `when the question is cancelled in the other layout then nothing is deleted and it stays closed`() =
    runFeedTest {
      askToDeleteSecondMemo()

      wideLayout = true
      waitForIdle()
      onNodeWithText("Cancel").performClick()
      wideLayout = false

      assertQuestionClosed()
      assertDeleted()
    }

  @Test
  fun `when another screen replaces the feed then the open question does not wait for the next visit`() =
    runFeedTest {
      askToDeleteSecondMemo()

      appFeature.setState(feed.copy(selectedScreen = Screen.STATS))
      waitForIdle()
      appFeature.setState(feed)

      assertQuestionClosed()
    }

  @Test
  fun `when Settings replace the feed in the wide layout then the open question does not wait for the way back`() =
    runFeedTest {
      wideLayout = true
      waitForIdle()
      askToDeleteSecondMemo()

      settingsFeature.setState(SettingsState(isOpen = true))
      waitForIdle()
      settingsFeature.setState(SettingsState())

      assertQuestionClosed()
    }

  @Test
  fun `when the memo gets another text during a change of the layout then the question closes`() =
    runFeedTest {
      askToDeleteSecondMemo()

      wideLayout = true
      showThoughts(thoughts[0], thoughts[1].copy(text = "Memo 1, longer"), thoughts[2])

      assertQuestionClosed()
    }

  @Test
  fun `when the memo disappears and comes back then the question stays closed`() =
    runFeedTest {
      askToDeleteSecondMemo()

      showThoughts(thoughts[0], thoughts[2])
      assertQuestionClosed()
      showThoughts(thoughts[0], thoughts[1], thoughts[2])

      assertQuestionClosed()
    }

  @Test
  fun `when only the time of the memo changes then the memo with the new time is deleted`() =
    runFeedTest {
      askToDeleteSecondMemo()

      val touched = thoughts[1].copy(writtenAt = moment("2026-11-30T15:00:00Z"))
      showThoughts(thoughts[0], touched, thoughts[2])
      confirmDelete()

      assertDeleted(touched)
    }

  @Test
  fun `when a neighbour changes then the open question still deletes its memo`() =
    runFeedTest {
      askToDeleteSecondMemo()

      showThoughts(thoughts[0].copy(text = "Memo 0, longer"), thoughts[1])
      confirmDelete()

      assertDeleted(thoughts[1])
    }

  private fun runFeedTest(block: ComposeUiTest.() -> Unit) =
    withEnglishLocale {
      runWideUiTest {
        val features =
          AppFeatures(
            app = appFeature,
            feed = feedFeature,
            habits = RecordingFeature(HabitsState()),
            settings = settingsFeature,
            storedSettings = testStoredSettings(),
            journals = testJournals(),
          )
        setContent { VibitsAppForTest(features, today, { today }, wideLayout) }
        block()
      }
    }

  private fun ComposeUiTest.askToDeleteSecondMemo() {
    onAllNodesWithContentDescription("Delete")[1].performClick()
    onNodeWithText("Delete memo?").assertExists()
  }

  private fun showThoughts(vararg shown: Thought) {
    val state = feedFeature.state.value
    feedFeature.setState(state.copy(view = state.view.copy(journal = journal(thoughts = shown.toList()))))
  }

  private fun ComposeUiTest.confirmDelete() {
    waitForIdle()
    onNodeWithText("Delete").performClick()
    waitForIdle()
  }

  private fun ComposeUiTest.assertQuestionClosed() {
    waitForIdle()
    onNodeWithText("Memo 0").assertExists()
    onNodeWithText("Delete memo?").assertDoesNotExist()
  }

  private fun assertDeleted(vararg expected: Thought) =
    assertEquals(
      expected.map { FeedAction.Crud.DeleteThought(it, "offline") },
      feedFeature.actions.filterIsInstance<FeedAction.Crud.DeleteThought>(),
    )
}
