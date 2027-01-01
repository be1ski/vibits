package space.be1ski.vibits.feature.homescreen.di

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.useMemoryPreferences
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.onboarding.di.OnboardingDependencies
import space.be1ski.vibits.feature.settings.domain.model.ExportResult
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val OLD_DATA = """{"version":1,"memos":[{"name":"memos/1","content":"a note of 1.9.0"}]}"""

/** Offline and Demo in the real graph, over the files of a home folder of its own. */
class LocalModesTest {
  private val original = listOf("user.home", "vibits.env").associateWith { System.getProperty(it) }
  private val home = createTempDirectory("vibits-local-modes").toFile()
  private val oldData = File(home, "Documents/Vibits-local-modes/memos.json")
  private val dependencies get() = AppGraph.getGraph().appDependencies
  private val offlineFile get() = File(dependencies.loadAppDetails().offlineStorage)

  @BeforeTest
  fun setUp() {
    useMemoryPreferences()
    System.setProperty("user.home", home.path)
    System.setProperty("vibits.env", "local-modes")
    check(offlineFile.startsWith(home)) { "$offlineFile is not a file of this test" }
    oldData.parentFile.mkdirs()
    oldData.writeText(OLD_DATA)
  }

  @AfterTest
  fun tearDown() {
    runBlocking { AppGraph.endGraph() }
    original.forEach { (name, value) -> if (value == null) System.clearProperty(name) else System.setProperty(name, value) }
    home.deleteRecursively()
  }

  @Test
  fun `when data is written in Offline then it is there after Demo and after a restart and the export hands it out`() =
    onMainThread {
      start(AppMode.OFFLINE).run {
        assertTrue(dependencies.shouldShowOnboarding())
        makeFirstHabitAndCheckIn()
        writeThought("a thought of my own")
        val written = journal()
        assertEquals(listOf("Gym"), written.lists.flatMap { list -> list.habits.map { it.label } })
        assertEquals(listOf("gym"), written.days.flatMap { day -> day.marks.map { it.habit } })
        assertEquals(listOf("a thought of my own"), written.thoughts.map { it.text })

        val exported = assertNotNull(export())
        assertTrue(exported.name.startsWith("vibits_") && exported.extension == "json", exported.name)
        assertContentEquals(offlineFile.readBytes(), exported.readBytes())

        switchTo(AppMode.DEMO)
        assertTrue(loaded { it.owner == "demo" }.journal.days.size > 100)
        switchTo(AppMode.OFFLINE)
        assertEquals(written, loaded { it.owner == "offline" }.journal)

        AppGraph.endGraph()
        assertEquals(written, start(AppMode.OFFLINE).journal())
        assertFalse(dependencies.shouldShowOnboarding())
      }
    }

  @Test
  fun `when Demo is entered again then it starts afresh and nothing of it is on the disk`() =
    onMainThread {
      start(AppMode.DEMO).run {
        val fresh = loaded { it.owner == "demo" }.journal
        writeThought("a thought of a visitor")
        assertEquals(1, journal().thoughts.count { it.text == "a thought of a visitor" })

        switchTo(AppMode.DEMO)

        assertEquals(fresh, loaded { view -> view.journal.thoughts.none { it.text == "a thought of a visitor" } }.journal)
        assertFalse(offlineFile.exists())
      }
    }

  @Test
  fun `when Offline is entered after a reset while the change before it is still written then it is read after that`() =
    onMainThread {
      start(AppMode.OFFLINE)
      val onboarding = dependencies.onboardingDependencies
      val diskAnswers = CompletableDeferred<Unit>()
      AppGraph.getGraph().appCoroutineScope.launch {
        withContext(NonCancellable) {
          diskAnswers.await()
          makeFirstHabitAndCheckIn(onboarding)
        }
      }

      // Twice: the second graph is left before it has read anything
      repeat(2) { AppGraph.resetGraph() }
      val offline = start(AppMode.OFFLINE)
      delay(200)
      val isReadEarly = offline.feed.state.value.initialDataLoaded
      diskAnswers.complete(Unit)

      assertFalse(isReadEarly)
      assertEquals(listOf("Gym"), offline.journal().lists.flatMap { list -> list.habits.map { it.label } })
    }

  @Test
  fun `when only the settings are reset then the offline data is there when Offline is chosen again`() =
    onMainThread {
      val written =
        start(AppMode.OFFLINE).run {
          makeFirstHabitAndCheckIn()
          reset(everything = false)
          journal()
        }

      assertEquals(written, start(AppMode.OFFLINE).journal())
      assertFalse(dependencies.shouldShowOnboarding())
    }

  @Test
  fun `when everything is reset then the offline data is gone and that of the old version stays as it was`() =
    onMainThread {
      start(AppMode.OFFLINE).run {
        makeFirstHabitAndCheckIn()
        assertTrue(offlineFile.exists())
        reset(everything = true)
      }

      assertFalse(offlineFile.exists())
      assertEquals(OLD_DATA, oldData.readText())
      assertEquals(emptyList(), start(AppMode.OFFLINE).journal().lists)
      assertTrue(dependencies.shouldShowOnboarding())
    }

  @Test
  fun `when the file is no journal then the app says so and leaves it alone and the export hands it out as it lies`() =
    onMainThread {
      offlineFile.writeText("no journal")

      start(AppMode.OFFLINE).run {
        feed.state.first { it.failure == SyncState.Unreadable }
        assertFalse(dependencies.shouldShowOnboarding())
        assertEquals("no journal", assertNotNull(export()).readText())
      }
      assertEquals("no journal", offlineFile.readText())
    }

  @Test
  fun `when the file is no text then the export fails and the file stays`() =
    onMainThread {
      val broken = byteArrayOf(0x7B, 0xC3.toByte(), 0x28)
      offlineFile.writeBytes(broken)

      start(AppMode.OFFLINE).run {
        assertEquals(null, export())
      }
      assertContentEquals(broken, offlineFile.readBytes())
    }

  /** What the mode screen and the next screen do: the mode is stored, and new features begin in it. */
  private fun start(mode: AppMode): AppFeatures {
    dependencies.modeSelectionDependencies.saveAppMode(mode)
    AppGraph.getFeaturesHolder().release()
    return AppGraph.getFeaturesHolder().current(savedDrafts = null)
  }

  /** What the settings do. */
  private fun AppFeatures.switchTo(mode: AppMode) {
    dependencies.modeSelectionDependencies.saveAppMode(mode)
    enterMode(mode)
  }

  private suspend fun makeFirstHabitAndCheckIn(onboarding: OnboardingDependencies = dependencies.onboardingDependencies) {
    onboarding
      .createFirstHabit("Gym", DefaultHabitColor)
      .getOrThrow()
    onboarding
      .createFirstCheckIn(currentLocalDate())
      .getOrThrow()
  }

  private suspend fun AppFeatures.writeThought(text: String) {
    feed.send(FeedAction.CreateDialog.ShowCreateDialog)
    feed.send(FeedAction.CreateDialog.UpdateCreateContent(text))
    feed.send(FeedAction.CreateDialog.ConfirmCreateDialog)
    loaded { view -> view.journal.thoughts.any { it.text == text } }
  }

  private suspend fun AppFeatures.journal(): Journal = loaded { true }.journal

  private suspend fun AppFeatures.loaded(condition: (FeedState) -> Boolean): FeedState =
    feed.state.first { it.initialDataLoaded && condition(it) }

  /** The file, or null when the settings say that the export has failed. */
  private suspend fun AppFeatures.export(): File? {
    settings.send(SettingsAction.Export.ExportData)
    val result = settings.state.first { it.exportResult != null }.exportResult
    return (result as? ExportResult.Success)?.let { File(it.filePath) }
  }

  /** Ends as the root of the app ends a reset. */
  private suspend fun AppFeatures.reset(everything: Boolean) {
    openSettings()
    settings.send(SettingsAction.Reset.RequestReset)
    settings.state.first { it.canConfirmReset }
    settings.send(SettingsAction.Reset.ConfirmReset(everything))
    assertEquals<SettingsEffect.Notification>(SettingsEffect.Notification.ResetCompleted, settings.notifications.first())
    AppGraph.resetGraph()
  }

  private fun onMainThread(block: suspend CoroutineScope.() -> Unit) =
    runBlocking {
      withTimeout(30.seconds) { withContext(Dispatchers.Main) { block() } }
    }
}
