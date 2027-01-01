package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.flow.update
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.view.StatsTestTags
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class ReloadOnReturnUiTest {
  private val today = currentLocalDate()
  private val note = thought("an old note", noon("$today"))
  private val noteFromPhone = thought("written on the phone", noon("$today"), id = "phone")
  private val habits = habitList(noon("$today"), "exercise" to "Exercise")
  private val textField = hasSetTextAction()

  @Test
  fun `when the app comes back 60 seconds after the last pass then one starts and the screen shows what it brings`() =
    returnTest { screen ->
      runOnUiThread { screen.features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED)) }

      comeBack(screen, after = 60.seconds)
      assertEquals(listOf("synchronize"), screen.online.calls)

      show(screen, journal(thoughts = listOf(note, noteFromPhone)))
      onNodeWithText("written on the phone").assertIsDisplayed()
    }

  @Test
  fun `when the app comes back 59 seconds after the last pass then none starts`() =
    returnTest { screen ->
      comeBack(screen, after = 59.seconds)

      assertEquals(emptyList(), screen.online.calls)
    }

  @Test
  fun `when the first load failed and the app comes back 60 seconds later then a pass starts`() =
    returnTest { screen ->
      runOnUiThread {
        screen.online.view.update { unreadView.copy(owner = it.owner, state = SyncState.Key, passEndedAt = it.passEndedAt) }
      }
      waitForIdle()
      onNodeWithTag(AppShellTestTags.FIRST_LOAD_FAILURE).assertExists()

      comeBack(screen, after = 60.seconds)

      assertEquals(listOf("synchronize"), screen.online.calls)
    }

  @Test
  fun `when a return brings another text of the thought being edited then the typed text stays and Save starts from the opened one`() =
    returnTest { screen ->
      runOnUiThread { screen.features.feed.send(FeedAction.EditDialog.ShowEditDialog(note, ownerOf(AppMode.ONLINE))) }
      onNode(textField).performTextReplacement("a typed text")

      comeBack(screen, after = 60.seconds)
      assertEquals(listOf("synchronize"), screen.online.calls)
      show(screen, journal(thoughts = listOf(note.copy(text = "a newer note"))))

      onNode(textField).assertTextContains("a typed text")
      onNodeWithText("Save").performClick()
      waitForIdle()
      val saved =
        assertIs<PutThought>(
          screen.online.sent
            .single()
            .first,
        )
      assertEquals(listOf(note.id, "a typed text", "an old note"), listOf(saved.thought, saved.text, saved.base))
    }

  @Test
  fun `when a return brings another habit list while the settings are open then the typed name stays`() =
    returnTest(journal(lists = listOf(habits))) { screen ->
      val feed = screen.features.feed.state.value
      runOnUiThread { screen.features.habits.send(HabitsAction.Config.OpenConfigDialog(feed.journal, feed.owner, list = null)) }
      onNode(textField).performTextReplacement("Running")

      comeBack(screen, after = 60.seconds)
      assertEquals(listOf("synchronize"), screen.online.calls)
      show(screen, journal(lists = listOf(habitList(noon("$today"), "exercise" to "Exercise", "reading" to "Reading"))))

      onNodeWithTag(StatsTestTags.HABITS_CONFIG_DIALOG).assertExists()
      onNode(textField).assertTextContains("Running")
    }

  /** A Web tab that another one has put aside: it is stopped, but its last picture stays. */
  @Test
  fun `when the features are stopped under a screen that stays then a return neither starts a pass nor new ones`() =
    listOf(true, false).forEach { isStopped ->
      returnTest { screen ->
        if (isStopped) runOnUiThread { screen.graph.reset() }

        comeBack(screen, after = 60.seconds)

        assertEquals(if (isStopped) 0 else 1, screen.online.calls.size, "stopped: $isStopped")
        assertEquals(if (isStopped) 0 else 1, screen.fakes.journals.runningFeeds, "stopped: $isStopped")
      }
    }

  private fun ComposeUiTest.show(
    screen: ReturnScreen,
    journal: Journal,
  ) {
    runOnUiThread { screen.online.view.update { it.copy(journal = journal) } }
    waitForIdle()
    assertEquals(journal, screen.features.feed.state.value.journal)
  }

  private fun ComposeUiTest.comeBack(
    screen: ReturnScreen,
    after: Duration,
  ) {
    runOnUiThread { screen.lifecycleOwner.lifecycle.currentState = Lifecycle.State.STARTED }
    waitForIdle()
    screen.fakes.clock.move(after)
    runOnUiThread { screen.lifecycleOwner.lifecycle.currentState = Lifecycle.State.RESUMED }
    waitForIdle()
  }

  /** The app in Online after a pass that left [records]. */
  private fun returnTest(
    records: Journal = journal(thoughts = listOf(note)),
    block: ComposeUiTest.(ReturnScreen) -> Unit,
  ) = withEnglishLocale {
    runCompactUiTest {
      val screen = ReturnScreen(records)
      try {
        setContent {
          CompositionLocalProvider(LocalLifecycleOwner provides screen.lifecycleOwner) {
            VibitsTheme(wideLayout = false) { TestAppRoot(screen.graph) }
          }
        }
        waitForIdle()
        block(screen)
      } finally {
        screen.graph.close()
      }
    }
  }

  internal class ReturnScreen(
    records: Journal,
  ) {
    val fakes = AppFakes(AppMode.ONLINE)
    val online = fakes.journals.of(AppMode.ONLINE)
    val graph = TestFeaturesGraph(fakes)
    val lifecycleOwner = ResumedLifecycleOwner()
    val features: AppFeatures get() = graph.features

    init {
      fakes.show(AppMode.ONLINE, records)
    }
  }
}
