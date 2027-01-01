package space.be1ski.vibits.feature.feed.presentation.view

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.NativeClipboard
import androidx.compose.ui.platform.asAwtTransferable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.tripleClick
import androidx.compose.ui.test.withKeyDown
import org.jetbrains.skiko.hostOs
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.feed.presentation.RESERVED_TEXT
import space.be1ski.vibits.feature.feed.presentation.THOUGHT_CHANGED
import space.be1ski.vibits.feature.feed.presentation.THOUGHT_DELETED
import space.be1ski.vibits.feature.feed.presentation.TOO_LONG
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.entry
import space.be1ski.vibits.feature.feed.presentation.heldDeletion
import space.be1ski.vibits.feature.feed.presentation.heldEdit
import space.be1ski.vibits.feature.feed.presentation.heldListDeletion
import space.be1ski.vibits.feature.feed.presentation.heldMarks
import space.be1ski.vibits.feature.feed.presentation.state.FeedState
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.test.habitList
import space.be1ski.vibits.feature.journal.domain.test.journal
import space.be1ski.vibits.feature.journal.domain.unreadView
import java.awt.datatransfer.DataFlavor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val THOUGHT_CONFLICT = "Your local changes conflict with the server. Choose which version to keep."
private const val LIST_CONFLICT = "The habit list was changed on another device. Discard this change and make it again."
private const val DELETED_ELSEWHERE = "This was deleted on another device."
private const val SHORTEN_TEXT = "Too long for the server. Shorten it, then it is sent again."
private const val SHORTEN_DAY = "This day is too long for the server. Shorten its text in the storage, then send again."
private const val RESERVED = "The server keeps this beginning or this tag for its own records."
private const val HIDDEN_CONTENT = "This record has files, comments or links in the storage. It can only be deleted there."
private const val UNKNOWN_HABIT = "No habit list has this habit any more."

@OptIn(ExperimentalTestApi::class)
class HeldChangesDialogUiTest {
  private val surroundings = Surroundings()
  private val water = Habit("water", "Water", "#2196F3")
  private val reading = Habit("reading_id", "Reading", "#FF9800")
  private val listEdit = PutHabitList("list edit", list = "list", since = null, habits = listOf(water), base = emptyList())
  private val listDeletion = DeleteHabitList("list deletion", list = "list", base = listOf(water))
  private val twoMarks = heldMarks.copy(marks = listOf(Mark("water", done = true), Mark("old_habit", done = false)))
  private val otherList =
    """{"code": "conflict", "message": "Changed", "now": {"id": "list", "since": "2027-01-03T12:00:00Z",
      "habits": [{"id": "reading_id", "label": "Reading", "color": "#FF9800"}]}}"""
  private val listConflict = listEdit.entry(otherList)
  private val longText = "A long line of a note that is over the limit. ".repeat(300).trim()
  private val actions = mutableListOf<FeedAction>()
  private val clipboard = FakeClipboard()
  private var state by mutableStateOf(FeedState())

  @BeforeTest
  fun setSurroundings() = surroundings.set(language = "en")

  @AfterTest
  fun restoreSurroundings() = surroundings.restore()

  // ========== What an entry says ==========

  @Test
  fun `when a change is held then its entry reads what it was, why it is held and its buttons, in this order`() {
    val clock = """{"code": "clock", "message": "Ahead", "serverTime": "2027-01-05T08:00:00Z"}"""
    val marks = listOf("Habit marks for Jan 5, 2027", "Water", "old habit")
    val sendAgain = listOf("Send again", "Discard")
    listOf(
      heldEdit.entry(THOUGHT_CHANGED) to listOf(THOUGHT_CONFLICT, "Oat milk", "Keep local", "Soy milk", "Keep server"),
      heldDeletion.entry(THOUGHT_CHANGED) to
        listOf(THOUGHT_CONFLICT, "Deleted memo", "Buy milk", "Keep local", "Soy milk", "Keep server"),
      heldEdit.entry(THOUGHT_DELETED) to listOf("Oat milk", DELETED_ELSEWHERE, "Discard"),
      listConflict to
        listOf("Habits config", "Water", "water", LIST_CONFLICT, "Active since Jan 3, 2027", "Reading", "reading_id", "Discard"),
      listDeletion.entry(otherList) to
        listOf("Delete: Habits config", "Water", "water", LIST_CONFLICT, "Active since Jan 3, 2027", "Reading", "reading_id", "Discard"),
      listEdit.entry(THOUGHT_DELETED) to listOf("Habits config", "Water", "water", DELETED_ELSEWHERE, "Discard"),
      listDeletion.entry(THOUGHT_DELETED) to listOf("Delete: Habits config", "Water", "water", DELETED_ELSEWHERE, "Discard"),
      heldEdit.entry(TOO_LONG) to listOf("Oat milk", SHORTEN_TEXT, "Edit") + sendAgain,
      heldEdit.entry("""{"code": "too_long"}""") to listOf("Oat milk", SHORTEN_TEXT, "Edit") + sendAgain,
      twoMarks.entry(TOO_LONG) to marks + SHORTEN_DAY + sendAgain,
      listEdit.entry(TOO_LONG) to listOf("Habits config", "Water", "water", notAccepted("too_long")) + sendAgain,
      heldEdit.entry(RESERVED_TEXT) to listOf("Oat milk", RESERVED, "Edit") + sendAgain,
      heldDeletion.entry(RESERVED_TEXT) to listOf("Deleted memo", "Buy milk", RESERVED) + sendAgain,
      heldListDeletion.entry(refusal("hidden_content")) to listOf("Delete: Habits config", HIDDEN_CONTENT) + sendAgain,
      heldDeletion.entry(refusal("hidden_content")) to listOf("Deleted memo", "Buy milk", HIDDEN_CONTENT) + sendAgain,
      twoMarks.entry(clock) to marks + clockAhead("Jan 5, 2027 08:00") + sendAgain,
      twoMarks.entry(refusal("clock")) to marks + notAccepted("clock") + sendAgain,
      twoMarks.entry("""{"code": "unknown_habit", "message": "None", "habits": ["old_habit"]}""") to marks + UNKNOWN_HABIT + sendAgain,
      heldEdit.entry(refusal("later_version")) to listOf("Oat milk", notAccepted("later_version")) + sendAgain,
      heldEdit.entry("""{"message": "No code"}""") to listOf("Oat milk", notAccepted("unknown")) + sendAgain,
    ).forEach { (entry, expected) ->
      inBothLayouts {
        show(entry)

        assertEquals(listOf(expected), entryTexts(), "$entry")
      }
    }
  }

  @Test
  fun `when marks are held then a screen reader tells a mark that was set from one that was taken away`() =
    runCompactUiTest {
      show(twoMarks.entry(TOO_LONG))

      onNode(isToggleable() and hasText("Water")).assertIsOn()
      onNode(isToggleable() and hasText("old habit")).assertIsOff()
    }

  @Test
  fun `when several changes are held then a screen reader reads each with its own buttons before the next one`() =
    inBothLayouts {
      show(heldEdit.entry(TOO_LONG), twoMarks.entry(TOO_LONG))

      assertEquals(listOf("Oat milk", "Habit marks for Jan 5, 2027"), entryTexts().map { it.first() })
      entries().forEach { entry ->
        assertEquals(true, entry.config.getOrNull(SemanticsProperties.IsTraversalGroup))
        assertEquals("Discard", texts(entry).last())
      }
    }

  @Test
  fun `when the dialog is open then only the held changes are in it`() =
    runCompactUiTest {
      show(heldEdit.entry(TOO_LONG), heldMarks.entry(error = null))

      onNodeWithText("Changes not accepted").assertIsDisplayed()
      onNodeWithText("The server did not accept these changes.").assertIsDisplayed()
      assertEquals(1, entries().size)

      state = state.copy(showHeldDialog = false)
      waitForIdle()

      onNodeWithTag(FeedTestTags.HELD_CHANGES_DIALOG).assertDoesNotExist()
    }

  @Test
  fun `when one entry leaves the queue then the others stay`() =
    runCompactUiTest {
      show(heldEdit.entry(TOO_LONG), heldMarks.entry(TOO_LONG))

      state = state.copy(view = state.view.copy(unsent = state.unsent.drop(1)))
      waitForIdle()

      onNodeWithTag(FeedTestTags.HELD_CHANGES_DIALOG).assertIsDisplayed()
      assertEquals(listOf("Habit marks for Jan 5, 2027"), entryTexts().map { it.first() })
    }

  // ========== The buttons ==========

  @Test
  fun `when a button is clicked then the answer is about its own entry`() =
    inBothLayouts {
      actions.clear()
      val conflict = heldEdit.copy(id = "conflict")
      show(conflict.entry(THOUGHT_CHANGED), heldEdit.entry(TOO_LONG))

      click(0, "Keep local")
      click(0, "Keep server")
      listOf("Edit", "Send again", "Discard").forEach { click(1, it) }
      onNodeWithText("Discard all").performClick()
      onNodeWithText("Close").performClick()

      val expected =
        listOf<FeedAction>(
          FeedAction.Held.KeepMine("conflict"),
          FeedAction.Held.Discard("conflict"),
          FeedAction.Held.Edit("edit"),
          FeedAction.Held.SendAgain("edit"),
          FeedAction.Held.Discard("edit"),
          FeedAction.Held.DiscardAll,
          FeedAction.Held.Close,
        )
      assertEquals(expected, actions)
    }

  @Test
  fun `when a list conflict has to wait for the next read then Discard is off and nothing explains it`() =
    inBothLayouts {
      actions.clear()
      show(listConflict, heldEdit.entry(TOO_LONG))
      val textsWhileIdle = entryTexts()
      button(0, "Discard").assertIsEnabled()
      onNodeWithText("Discard all").assertIsEnabled()

      listOf(SyncState.Running, SyncState.NoConnection).forEach { sync ->
        state = state.copy(view = state.view.copy(state = sync))
        waitForIdle()

        button(0, "Discard").assertIsNotEnabled()
        button(1, "Discard").assertIsEnabled()
        onNodeWithText("Discard all").assertIsNotEnabled()
        assertEquals(textsWhileIdle, entryTexts(), "$sync")
      }
      click(0, "Discard")
      assertEquals(emptyList<FeedAction>(), actions)
    }

  // ========== A long text ==========

  @Test
  fun `when a text is long then it scrolls and its buttons and the next change stay in reach`() =
    inBothLayouts {
      show(heldEdit.copy(text = longText).entry(TOO_LONG), heldMarks.entry(TOO_LONG))

      listOf("Edit", "Discard all", "Close").forEach { onNodeWithText(it).assertIsDisplayed() }
      val scrolled =
        onNode(hasScrollAction() and hasAnyAncestor(hasTestTag(FeedTestTags.HELD_CHANGE)) and hasAnyDescendant(hasText(longText)))
      scrolled.performTouchInput { swipeUp() }
      waitForIdle()
      val range = scrolled.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
      assertTrue(range.value() > 0f, "${range.value()} of ${range.maxValue()}")
      onNodeWithText("Habit marks for Jan 5, 2027").performScrollTo().assertIsDisplayed()
    }

  /** Outside of the dialog, which gives its content the clipboard of the computer. */
  @Test
  fun `when a thought was deleted elsewhere then its text can be selected and copied`() =
    runCompactUiTest {
      val entry = heldEdit.copy(text = longText).entry(THOUGHT_DELETED)
      setThemedContent {
        CompositionLocalProvider(LocalClipboard provides clipboard) { HeldChange(entry, stateWith(entry), dispatch = {}) }
      }

      onNodeWithText(longText).performMouseInput { tripleClick(Offset(30f, 10f)) }
      onNodeWithText(longText).performKeyInput {
        withKeyDown(if (hostOs.isMacOS) Key.MetaLeft else Key.CtrlLeft) { pressKey(Key.C) }
      }
      waitForIdle()

      assertEquals(longText, clipboard.text)
    }

  // ========== Steps ==========

  private fun inBothLayouts(block: ComposeUiTest.() -> Unit) {
    runWideUiTest { block() }
    runCompactUiTest { block() }
  }

  private fun stateWith(vararg unsent: Unsent): FeedState {
    val journal = journal(lists = listOf(habitList("2027-01-01T12:00:00Z", "water" to "Water")))
    val view = unreadView.copy(journal = journal, owner = "account", unsent = unsent.toList(), state = SyncState.Idle, loaded = true)
    return FeedState(view = view, showHeldDialog = true)
  }

  private fun ComposeUiTest.show(vararg unsent: Unsent) {
    state = stateWith(*unsent)
    setThemedContent { HeldChangesDialog(state, dispatch = { actions += it }) }
    waitForIdle()
  }

  private fun ComposeUiTest.entries(): List<SemanticsNode> = onAllNodesWithTag(FeedTestTags.HELD_CHANGE).fetchSemanticsNodes()

  /** The texts of each entry in the order a screen reader meets them. */
  private fun ComposeUiTest.entryTexts(): List<List<String>> = entries().map(::texts)

  private fun texts(node: SemanticsNode): List<String> =
    node.config
      .getOrNull(SemanticsProperties.Text)
      .orEmpty()
      .map { it.text } + node.children.sortedWith(compareBy({ it.boundsInRoot.top }, { it.boundsInRoot.left })).flatMap(::texts)

  private fun ComposeUiTest.button(
    entry: Int,
    name: String,
  ) = onAllNodes(hasText(name) and isButton and hasAnyAncestor(hasTestTag(FeedTestTags.HELD_CHANGE)))
    .let { buttons ->
      val bounds = entries()[entry].boundsInRoot
      val index = buttons.fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.center.y in bounds.top..bounds.bottom }
      buttons[index]
    }

  private fun ComposeUiTest.click(
    entry: Int,
    name: String,
  ) = button(entry, name).performScrollTo().performClick()

  private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

  private fun refusal(code: String) = """{"code": "$code", "message": "Refused"}"""

  private fun notAccepted(code: String) = "The server did not accept this change ($code)."

  private fun clockAhead(time: String) =
    "The clock of this device was ahead of the server ($time there). Set it, then discard this change and make it again."

  /** Keeps the tests away from the clipboard of the computer they run on. */
  private class FakeClipboard : Clipboard {
    var text: String? = null

    @Deprecated("As in the interface")
    override val nativeClipboard: NativeClipboard get() = error("Not used")

    override suspend fun getClipEntry(): ClipEntry? = null

    @OptIn(ExperimentalComposeUiApi::class)
    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
      text = clipEntry?.asAwtTransferable?.getTransferData(DataFlavor.stringFlavor) as String?
    }
  }
}
