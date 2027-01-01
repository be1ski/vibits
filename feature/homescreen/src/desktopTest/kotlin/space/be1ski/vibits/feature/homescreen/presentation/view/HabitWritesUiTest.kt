package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.feature.habits.di.HabitsDependencies
import space.be1ski.vibits.feature.habits.di.createHabitsFeature
import space.be1ski.vibits.feature.habits.domain.extractDoneHabitTags
import space.be1ski.vibits.feature.habits.domain.model.HabitColor
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.parseConfigFromContent
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.noonMemo
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.test.FakeStatefulMemosRepository
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadPreferencesUseCase
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import kotlin.test.Test
import kotlin.test.assertEquals

/** The screens have the ids of the journal, the memos keep their tags: what a screen writes, the old code has to read. */
@OptIn(ExperimentalTestApi::class)
class HabitWritesUiTest {
  private val today = LocalDate(2026, 11, 29)
  private val list =
    noonMemo("memos/list", "#habits/config\n\nGym | #habits/gym | #FF9800\nRead | #habits/read | #2196F3", LocalDate(2026, 11, 2), zone)
  private val day = noonMemo("memos/day", "#habits/daily 2026-11-29\n\nLegs hurt #habits/gym\n", today, zone)
  private val inMatrix = hasAnyAncestor(hasTestTag(StatsTestTags.WEEK_MATRIX))
  private val inEditor = hasAnyAncestor(hasTestTag(AppShellTestTags.HABIT_EDITOR_DIALOG))

  @Test
  fun `when a mark is set and another is taken away in the grid then the memo of the day has them under their tags`() =
    runApp { repository ->
      tapInMatrix("Read, Nov 29")
      assertEquals(setOf("#habits/gym", "#habits/read"), extractDoneHabitTags(repository.textOf(day)))

      tapInMatrix("Gym, Nov 29")
      assertEquals("#habits/daily 2026-11-29\n\nLegs hurt \n#habits/read\n", repository.textOf(day))
    }

  @Test
  fun `when a mark is set and another is taken away in the editor then the memo of the day has them under their tags`() =
    runApp { repository ->
      saveInEditor("Read")
      assertEquals(setOf("#habits/gym", "#habits/read"), extractDoneHabitTags(repository.textOf(day)))

      saveInEditor("Gym")
      assertEquals("#habits/daily 2026-11-29\n\nLegs hurt \n#habits/read\n", repository.textOf(day))
    }

  @Test
  fun `when a habit is renamed and saved then the old code reads the list with the same tags`() =
    runApp { repository ->
      onNodeWithContentDescription("Habits config").performClick()
      waitForIdle()
      onNode(hasText("Read") and hasAnyAncestor(hasTestTag(StatsTestTags.HABITS_CONFIG_DIALOG))).performTextReplacement("Read a book")
      onNodeWithText("Save").performClick()
      waitForIdle()

      val saved = repository.memos.single { it.name != list.name && it.name != day.name }
      assertEquals("#habits/config\n\nGym | #habits/gym | #FF9800\nRead a book | #habits/read | #2196F3\n", saved.content)
      assertEquals(
        listOf(
          HabitConfig("#habits/gym", "Gym", HabitColor(0xFFFF9800)),
          HabitConfig("#habits/read", "Read a book", HabitColor(0xFF2196F3)),
        ),
        parseConfigFromContent(saved.content),
      )
    }

  private fun ComposeUiTest.tapInMatrix(cell: String) {
    onNode(hasContentDescription(cell) and inMatrix).performClick()
    onNode(hasClickAction() and hasText("Update")).performClick()
    waitForIdle()
  }

  private fun ComposeUiTest.saveInEditor(habit: String) {
    onNodeWithContentDescription("Track today").performClick()
    waitForIdle()
    onNode(hasText("Update day") and inEditor).assertExists()
    onNode(hasText("Delete") and inEditor).assertDoesNotExist()
    onNode(hasText(habit) and isToggleable() and inEditor).performClick()
    onNode(hasText("Update") and inEditor).performClick()
    waitForIdle()
  }

  private fun FakeStatefulMemosRepository.textOf(memo: Memo): String = memos.single { it.name == memo.name }.content

  private fun runApp(block: ComposeUiTest.(FakeStatefulMemosRepository) -> Unit) =
    withEnglishLocale {
      runCompactUiTest {
        val repository = FakeStatefulMemosRepository(list, day)
        val recorded = testFeatures(appState, stateOf(repository), HabitsState())
        val memos = recorded.memos as RecordingFeature
        val habits =
          createHabitsFeature(
            HabitsDependencies(
              memosRepository = repository,
              buildActivityDataUseCase = BuildActivityDataUseCase(BuildDayDataUseCase()),
              saveDailyHabitMemo = SaveDailyHabitMemoUseCase(repository) { _, _, _ -> null },
              saveHabitsConfigMemo = SaveHabitsConfigMemoUseCase(repository),
            ),
            onRefresh = { memos.setState(stateOf(repository)) },
          )
        val features =
          AppFeatures(
            app = recorded.app,
            memos = memos,
            habits = habits,
            settings = RecordingFeature(SettingsState()),
            loadPreferences = LoadPreferencesUseCase(FakePreferencesRepository()),
          )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        habits.launchIn(scope)
        try {
          setVibitsAppForTest(features, today = { today }, clock = { today }, wideLayout = false)
          waitUntil(timeoutMillis = 10_000) {
            habits.state.value.activityDataCache
              .isNotEmpty()
          }
          waitForIdle()
          block(repository)
        } finally {
          scope.cancel()
        }
      }
    }

  private fun stateOf(repository: FakeStatefulMemosRepository) =
    MemosState(memos = repository.memos, initialDataLoaded = true, memosRevision = repository.updateMemoCalls + 1)

  private val appState = AppState(appMode = AppMode.OFFLINE, selectedScreen = Screen.HABITS, periodStartDate = today)

  private companion object {
    val zone = TimeZoneContext.System.currentTimeZone()
  }
}
