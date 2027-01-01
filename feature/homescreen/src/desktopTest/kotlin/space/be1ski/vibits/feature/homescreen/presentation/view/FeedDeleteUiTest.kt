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
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.feature.habits.domain.journalOf
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.homescreen.presentation.effect.AppEffect
import space.be1ski.vibits.feature.homescreen.presentation.noonUtcMemo
import space.be1ski.vibits.feature.homescreen.presentation.testOwners
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class FeedDeleteUiTest {
  private val today = LocalDate(2026, 11, 30)
  private val memos = List(3) { noonUtcMemo("memos/$it", "Memo $it", today) }
  private val feed = AppState(appMode = AppMode.OFFLINE, selectedScreen = Screen.FEED, periodStartDate = today)
  private val appFeature = RecordingFeature<AppAction, AppState, AppEffect, Nothing>(feed)
  private val memosFeature =
    RecordingFeature<MemosAction, MemosState, MemosEffect, Nothing>(MemosState(memos = memos, initialDataLoaded = true))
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

      assertDeleted(memos[1])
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
      showMemos(memos[0], memos[1].copy(content = "Memo 1, longer"), memos[2])

      assertQuestionClosed()
    }

  @Test
  fun `when the memo disappears and comes back then the question stays closed`() =
    runFeedTest {
      askToDeleteSecondMemo()

      showMemos(memos[0], memos[2])
      assertQuestionClosed()
      showMemos(memos[0], memos[1], memos[2])

      assertQuestionClosed()
    }

  @Test
  fun `when only the time of the memo changes then the memo with the new time is deleted`() =
    runFeedTest {
      askToDeleteSecondMemo()

      val touched = memos[1].copy(updateTime = Instant.parse("2026-11-30T15:00:00Z"))
      showMemos(memos[0], touched, memos[2])
      confirmDelete()

      assertDeleted(touched)
    }

  @Test
  fun `when a neighbour changes then the open question still deletes its memo`() =
    runFeedTest {
      askToDeleteSecondMemo()

      showMemos(memos[0].copy(content = "Memo 0, longer"), memos[1])
      confirmDelete()

      assertDeleted(memos[1])
    }

  private fun runFeedTest(block: ComposeUiTest.() -> Unit) =
    withEnglishLocale {
      runWideUiTest {
        val features =
          AppFeatures(
            app = appFeature,
            memos = memosFeature,
            habits = RecordingFeature(HabitsState()),
            settings = settingsFeature,
            loadPreferences = LoadPreferencesUseCase(FakePreferencesRepository()),
            owners = testOwners,
          )
        setContent { VibitsAppForTest(features, today, { today }, wideLayout) }
        block()
      }
    }

  private fun ComposeUiTest.askToDeleteSecondMemo() {
    onAllNodesWithContentDescription("Delete")[1].performClick()
    onNodeWithText("Delete memo?").assertExists()
  }

  private fun showMemos(vararg shown: Memo) =
    memosFeature.setState(memosFeature.state.value.copy(memos = shown.toList(), journal = journalOf(shown.toList())))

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

  private fun assertDeleted(vararg expected: Memo) =
    assertEquals(
      expected.map { MemosAction.Crud.DeleteMemo(it) },
      memosFeature.actions.filterIsInstance<MemosAction.Crud.DeleteMemo>(),
    )
}
