package space.be1ski.vibits.feature.homescreen.exchange

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Assume.assumeTrue
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DailyHabits
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.contract.Moment
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.contract.Thoughts
import space.be1ski.vibits.core.platform.app.DesktopStoragePaths
import space.be1ski.vibits.core.platform.env.createLocalConfigProvider
import space.be1ski.vibits.core.platform.network.createHttpClient
import space.be1ski.vibits.core.utils.date.currentLocalDate
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.homescreen.TestHome
import space.be1ski.vibits.feature.homescreen.di.AppGraph
import space.be1ski.vibits.feature.homescreen.presentation.AppFeatures
import space.be1ski.vibits.feature.homescreen.presentation.view.AppRoot
import space.be1ski.vibits.feature.homescreen.presentation.view.AppShellTestTags
import space.be1ski.vibits.feature.homescreen.presentation.view.withEnglishLocale
import space.be1ski.vibits.feature.journal.data.Answer
import space.be1ski.vibits.feature.journal.data.HttpVibitsApi
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.emptyJournal
import space.be1ski.vibits.feature.mode.presentation.view.ModeSelectionTestTags
import space.be1ski.vibits.feature.onboarding.presentation.view.OnboardingTestTags
import java.io.File
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource

private const val PATIENCE_MILLIS = 30_000L
private const val OLD_OFFLINE_DATA = """[{"name":"memos/1","content":"Kept by 1.9.0"}]"""

/** The app itself over the server that `server/exchange/run.sh` starts, with an empty Memos. Without it the test is skipped. */
@OptIn(ExperimentalTestApi::class)
class WholeAppTest {
  private val server = wanted("EXCHANGE_SERVER")
  private val keyFile = wanted("EXCHANGE_KEY_FILE")
  private val account = wanted("EXCHANGE_ACCOUNT")
  private val key = File(keyFile).readText().trim()
  private val home = TestHome("whole-app")
  private val client = createHttpClient()
  private val api = HttpVibitsApi(client, isHttpsOnly = false)
  private val connection = Credentials(server, key)
  private val socket by lazy { TestSocket(server) }
  private val oldOfflineData = File(DesktopStoragePaths.offlineMemosPath())
  private val documents = DesktopStoragePaths.appDataDir().toFile()

  private val now = Moment(Instant.fromEpochSeconds(Clock.System.now().epochSeconds))
  private val today: LocalDate = currentLocalDate()
  private val habits = listOf(Habit("water", "Water", "#2196F3"), Habit("reading", "Reading", "#4CAF50"))
  private lateinit var features: AppFeatures
  private val river = PutThought(newId(), newId(), "The river was high.", now, base = null)

  @AfterTest
  fun end() {
    runBlocking { AppGraph.endGraph() }
    client.close()
    home.close()
    socket.close()
  }

  @Test
  fun `when the app is updated from 1_9_0 and connected then it works with the server until it is reset`() {
    check(CONFIGURED.all { createLocalConfigProvider().get(it) == null }) { "Unset $CONFIGURED: the app would offer that pair" }
    val meta = fill()
    home.putOldStores()
    oldOfflineData.run {
      parentFile.mkdirs()
      writeText(OLD_OFFLINE_DATA)
    }

    runApp {
      see(hasTestTag(ModeSelectionTestTags.ONLINE_CARD))
      assertEquals(listOf(OLD_OFFLINE_FILE, NODE), home.names())
      connectWithAWrongKey()
      connect(meta)
      changeOnTheScreen()
    }
    does(PutThought(newId(), river.thought, "The river was low.", river.writtenAt, base = river.text))
    does(SetMarks(newId(), today, listOf(Mark("water", done = false))))
    runApp {
      see(hasText("1 of 2 habits done"))
      seeInFeed("The river was low.")
    }
    socket.hold()
    runApp { writeWithoutAnAnswer() }
    runApp { editWhileTheAnswersCome() }
    runApp {
      reset()
      // Without a restart
      workOffline()
      connectAgain()
    }
    assertEquals(listOf(1, 1, 1), listOf("Rain at night", "Snow on the road", "The river is rising.").map(::sent))
  }

  private fun ComposeUiTest.seeInFeed(text: String) {
    press(hasTestTag(AppShellTestTags.SIDEBAR_NAV_FEED))
    see(hasText(text))
  }

  /** The copy shows, and a change is on the disk and on the screen, before the server has answered anything. */
  private fun ComposeUiTest.writeWithoutAnAnswer() {
    see(hasText("1 of 2 habits done"))
    seeInFeed("The river was low.")
    writeThought("Snow on the road")
    see(hasText("Snow on the road"))
    assertTrue("Snow on the road" in File(documents, "queue.json").readText())
    openReset()
    see(unsentWarning)
  }

  private fun ComposeUiTest.editWhileTheAnswersCome() {
    seeInFeed("Snow on the road")
    press(hasText("The river was low."))
    see(hasSetTextAction()).performTextReplacement("The river is rising.")
    assertEquals(0, sent("Snow on the road"))

    socket.open()

    awaitSent("Snow on the road")
    see(hasText("The river is rising.") and hasSetTextAction())
    confirm("Save")
    awaitSent("The river is rising.")
    val thoughts = reads().thoughts
    assertEquals(listOf("Rain at night", "Snow on the road", "The river is rising."), thoughts.map { it.text }.sorted())
    assertEquals(river.thought, thoughts.single { it.text == "The river is rising." }.id)
  }

  private fun ComposeUiTest.openReset() {
    press(hasTestTag(AppShellTestTags.SIDEBAR_SETTINGS))
    see(hasText("Reset")).performScrollTo()
    press(hasText("Reset"))
  }

  private fun ComposeUiTest.reset() {
    openReset()
    see(hasText("Reset everything (including memos)") and isEnabled())
    onNode(unsentWarning).assertDoesNotExist()
    press(hasText("Reset everything (including memos)"))

    see(hasTestTag(ModeSelectionTestTags.ONLINE_CARD))
    onNodeWithText("Couldn't reset. Try again.").assertDoesNotExist()
    assertEquals(emptyList(), documents.list()?.toList())
    assertEquals(OLD_OFFLINE_DATA, oldOfflineData.readText())
    assertEquals(emptyList(), storedConnection())
    assertEquals("5", home.preferences.node(NODE).get(SEND_DELAY, null))
  }

  private fun ComposeUiTest.workOffline() {
    press(hasTestTag(ModeSelectionTestTags.OFFLINE_CARD))
    press(hasTestTag(OnboardingTestTags.WELCOME_CONTINUE_BUTTON))
    press(hasText("Create your own"))
    press(hasTestTag(OnboardingTestTags.CHOOSE_PRESET_CONTINUE_BUTTON))
    see(hasTestTag(OnboardingTestTags.HABIT_SETUP_NAME_FIELD)).performTextReplacement("Stretching")
    press(hasTestTag(OnboardingTestTags.HABIT_SETUP_CREATE_BUTTON))
    press(hasTestTag(OnboardingTestTags.SUCCESS_CHECKIN_BUTTON))
    see(hasText("1 of 1 habits done"))
    press(hasTestTag(AppShellTestTags.SIDEBAR_SETTINGS))
    press(hasText("Export"))
    press(hasText("Export data"))
    see(hasText("Exported to ", substring = true))

    val file = File(home.folder, "Documents/Vibits").listFiles().orEmpty().single()
    val exported = Json.decodeFromString<Journal>(file.readText())
    assertEquals(listOf("Stretching"), exported.lists.flatMap { it.habits }.map { it.label })
    assertEquals(listOf(today), exported.days.map { it.date })
  }

  /** The settings are open. */
  private fun ComposeUiTest.connectAgain() {
    val before = reads()
    press(hasText("Online"))
    write("Server address", socket.address)
    write("Key", key)
    confirm("Save")

    see(hasText("1 of 2 habits done"))
    see(hasText("Reading a book"))
    assertEquals(before, reads())
  }

  /** By commands, so that nothing here knows what stands behind the server. */
  private fun fill(): Meta {
    check(Regex("""http://127\.0\.0\.1:\d+""").matches(server)) { "The server of exchange/run.sh runs on this machine" }
    val meta = assertIs<Answer.Done<Meta>>(runBlocking { api.meta(connection) }).value
    check(meta.account == account) { "This is not the server of exchange/run.sh" }
    check(reads() == emptyJournal) { "There are records on the server" }
    does(PutHabitList(newId(), newId(), now, habits, base = null))
    does(SetMarks(newId(), today, listOf(Mark("water", done = true))))
    does(river)
    return meta
  }

  private fun ComposeUiTest.connectWithAWrongKey() {
    press(hasTestTag(ModeSelectionTestTags.ONLINE_CARD))
    write("Server address", socket.address)
    write("Key", "a-wrong-key")
    press(hasText("Save"))

    see(hasText("The server does not know this key."))

    assertEquals(listOf("GET /api/v1/meta"), socket.asked.map { it.line })
    assertEquals(emptyList(), documents.list()?.toList())
    assertEquals(emptyList(), storedConnection())
  }

  private fun ComposeUiTest.connect(meta: Meta) {
    socket.asked.clear()
    write("Key", key)
    confirm("Save")

    see(hasText("1 of 2 habits done"))
    see(hasText("Reading"))
    seeInFeed("The river was high.")
    press(hasTestTag(AppShellTestTags.SIDEBAR_SETTINGS))
    see(hasText("Server version: ", substring = true) and hasText(meta.server, substring = true))
    see(hasText("Memos version: ", substring = true) and hasText(meta.memos.orEmpty(), substring = true))
    press(hasText("Cancel"))
    // The check, and one pass
    assertEquals(
      listOf("GET /api/v1/meta", "GET /api/v1/meta", "GET /api/v1/habits/daily", "GET /api/v1/thoughts"),
      socket.asked.map { it.line },
    )
  }

  private fun ComposeUiTest.changeOnTheScreen() {
    socket.asked.clear()
    // The journal is at work already
    home.preferences.node(NODE).put(SEND_DELAY, "7")
    press(hasContentDescription("Habits config"))
    see(hasText("Reading") and hasSetTextAction()).performTextReplacement("Reading a book")
    confirm("Save")
    press(hasTestTag(AppShellTestTags.SIDEBAR_TRACK_TODAY))
    press(hasText("Reading a book") and isToggleable())
    confirm("Update")
    val lastChange = TimeSource.Monotonic.markNow()
    writeThought("Rain at night")

    awaitSent("Rain at night")
    // The delay of the settings begins anew with every change, so that a row of them is one pass
    assertTrue(socket.asked.first().cameAt - lastChange >= 7.seconds)
    assertEquals(
      listOf("GET /api/v1/meta") + List(3) { "POST /api/v1/commands" } + listOf("GET /api/v1/habits/daily", "GET /api/v1/thoughts"),
      socket.asked.map { it.line },
    )
    val journal = reads()
    assertEquals(listOf(listOf(habits[0], habits[1].copy(label = "Reading a book"))), journal.lists.map { it.habits })
    assertEquals(listOf(Day(today, listOf(Mark("water", done = true), Mark("reading", done = true)))), journal.days)
    assertEquals(listOf("Rain at night", "The river was high."), journal.thoughts.map { it.text }.sorted())
  }

  private fun ComposeUiTest.writeThought(text: String) {
    press(hasTestTag(AppShellTestTags.SIDEBAR_NEW_MEMO))
    see(hasSetTextAction()).performTextInput(text)
    confirm("Create")
  }

  /** The app from its start to the end of its process. */
  private fun runApp(block: ComposeUiTest.() -> Unit) =
    withEnglishLocale {
      val dependencies = AppGraph.createAppDependencies()
      runDesktopComposeUiTest(width = 1000, height = 900) {
        setContent { AppRoot(dependencies, onFeaturesReady = { features = it }) }
        block()
      }
      runBlocking { AppGraph.endGraph() }
    }

  private fun ComposeUiTest.see(what: SemanticsMatcher): SemanticsNodeInteraction {
    waitUntil(what.description, PATIENCE_MILLIS) { onAllNodes(what).fetchSemanticsNodes().isNotEmpty() }
    return onAllNodes(what)[0]
  }

  private fun ComposeUiTest.press(what: SemanticsMatcher) {
    see(what and isEnabled()).performClick()
    waitForIdle()
  }

  /** Presses [button] of a dialog, which closes once all is written. */
  private fun ComposeUiTest.confirm(button: String) {
    val matcher = hasText(button) and hasClickAction()
    press(matcher)
    waitUntil("no $button", PATIENCE_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  private fun ComposeUiTest.write(
    field: String,
    text: String,
  ) = see(hasText(field) and hasSetTextAction()).performTextReplacement(text)

  /** Until the answer to [text] has come, and the pass has ended that brought it. */
  private fun ComposeUiTest.awaitSent(text: String) {
    waitUntil("the answer to \"$text\"", PATIENCE_MILLIS) { socket.answered.any { text in it.body } }
    waitUntil("the end of the pass", PATIENCE_MILLIS) {
      features.feed.state.value
        .run { unsent.isEmpty() && view.state == SyncState.Idle }
    }
  }

  private fun storedConnection() =
    home.preferences
      .node(NODE)
      .keys()
      .filter { it in setOf("connection", "app_mode") }

  private fun sent(text: String): Int = socket.asked.count { text in it.body }

  private fun does(command: Command) {
    val answer = runBlocking { api.send(connection, command) }
    assertTrue(answer is Answer.Done, "$command: $answer")
  }

  private fun reads(): Journal =
    runBlocking {
      val habits = assertIs<Answer.Done<DailyHabits>>(api.dailyHabits(connection)).value
      val thoughts = assertIs<Answer.Done<Thoughts>>(api.thoughts(connection)).value
      Journal(habits.lists, habits.days, thoughts.thoughts)
    }

  private companion object {
    const val OLD_OFFLINE_FILE = "Documents/Vibits-whole-app/memos.json"
    const val NODE = "vibits-whole-app"
    const val SEND_DELAY = "ui_memos_auto_sync_debounce_seconds"
    val CONFIGURED = listOf("vibits.address", "vibits.key")
    val unsentWarning = hasText("Changes that haven't been sent to the server yet will be lost.")

    fun newId() = UUID.randomUUID().toString()

    fun wanted(name: String): String {
      val value = System.getenv(name)
      assumeTrue("$name is not set", value != null)
      return value
    }
  }
}
