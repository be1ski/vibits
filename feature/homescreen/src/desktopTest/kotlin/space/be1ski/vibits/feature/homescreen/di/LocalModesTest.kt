package space.be1ski.vibits.feature.homescreen.di

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.habits.domain.model.DefaultHabitColor
import space.be1ski.vibits.feature.homescreen.TestHome
import space.be1ski.vibits.feature.homescreen.beginThought
import space.be1ski.vibits.feature.homescreen.exchange.TestSocket
import space.be1ski.vibits.feature.homescreen.holdingTheDisk
import space.be1ski.vibits.feature.homescreen.onMainThread
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.saveThought
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.settings.domain.model.ExportResult
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val OLD_DATA = """{"version":1,"memos":[{"name":"memos/1","content":"a note of 1.9.0"}]}"""

/** The modes in the real graph, over the files of a home folder of its own. For Online no server answers. */
class LocalModesTest {
  private val home = TestHome("local-modes")
  private val oldData = File(home.folder, "Documents/Vibits-local-modes/memos.json")
  private val dependencies get() = AppGraph.getGraph().appDependencies
  private val offlineFile get() = File(dependencies.loadAppDetails().offlineStorage)

  @BeforeTest
  fun setUp() {
    check(offlineFile.startsWith(home.folder)) { "$offlineFile is not a file of this test" }
    oldData.parentFile.mkdirs()
    oldData.writeText(OLD_DATA)
  }

  @AfterTest
  fun tearDown() {
    runBlocking { AppGraph.endGraph() }
    home.close()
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
  fun `when Offline is entered after a reset while the first habit is still written then the next change keeps it`() =
    onMainThread {
      start(AppMode.OFFLINE).journal()
      val onboarding = dependencies.onboardingDependencies
      // The screen is gone before the disk has answered, and the work of its graph knows nothing of this write
      launch(start = CoroutineStart.UNDISPATCHED) { onboarding.createFirstHabit("Gym", DefaultHabitColor) }.cancel()

      AppGraph.resetGraph()
      start(AppMode.OFFLINE).writeThought("a thought after the reset")
      AppGraph.endGraph()

      val written = start(AppMode.OFFLINE).journal()
      assertEquals(listOf("Gym"), written.lists.flatMap { list -> list.habits.map { it.label } })
      assertEquals(listOf("a thought after the reset"), written.thoughts.map { it.text })
    }

  @Test
  fun `when Online is entered after a reset while a thought is still written then the next change keeps it`() =
    onMainThread {
      home.putOnlineCopy()
      val before = start(AppMode.ONLINE)
      before.journal()
      val after =
        holdingTheDisk {
          before.beginThought("a thought before the reset")
          AppGraph.resetGraph()
          start(AppMode.ONLINE).also { it.saveThought("a thought after the reset") }
        }
      after.loaded { view -> view.journal.thoughts.any { it.text == "a thought after the reset" } }
      AppGraph.endGraph()

      val written = start(AppMode.ONLINE).journal()
      assertEquals(listOf("a thought after the reset", "a thought before the reset"), written.thoughts.map { it.text }.sorted())
    }

  @Test
  fun `when a reset has taken the mode but not the pair then nobody is asked until Online is entered again`() =
    TestSocket(server = "http://127.0.0.1:1").use { socket ->
      onMainThread {
        home.putOnlineCopy(socket.address)

        start(AppMode.NOT_SELECTED)
        delay(300)
        assertEquals(emptyList(), socket.asked.map { it.line })

        start(AppMode.ONLINE).feed.state.first { it.failure == SyncState.NoConnection }
        assertEquals(listOf("GET /api/v1/meta"), socket.asked.map { it.line })
      }
    }

  @Test
  fun `when only the settings are reset then the offline data is there when Offline is chosen again`() =
    onMainThread {
      val written =
        start(AppMode.OFFLINE).run {
          makeFirstHabitAndCheckIn()
          offlineFile.readBytes().also { reset(everything = false) }
        }

      assertContentEquals(written, offlineFile.readBytes())
      assertEquals(listOf("Gym"), start(AppMode.OFFLINE).journal().lists.flatMap { list -> list.habits.map { it.label } })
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

  private suspend fun makeFirstHabitAndCheckIn() {
    dependencies.onboardingDependencies
      .createFirstHabit("Gym", DefaultHabitColor)
      .getOrThrow()
    dependencies.onboardingDependencies
      .createFirstCheckIn(currentLocalDate())
      .getOrThrow()
  }

  private suspend fun AppFeatures.writeThought(text: String) {
    saveThought(text)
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
}
