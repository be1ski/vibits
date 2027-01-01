package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.habits.presentation.state.HabitsState
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.homescreen.domain.model.AppState
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.presentation.state.MemosState
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.memos.presentation.view.FeedTestTags
import space.be1ski.vibits.feature.sync.domain.model.DayMarks
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import kotlin.test.Test
import kotlin.test.assertEquals

private const val SOME_REFUSED = "The server did not accept some of your changes"
private const val TOO_LONG = "A text is too long for the server"
private const val FAILURE = "Couldn't refresh data from the server (HTTP 503)"
private const val SHORTEN_TEXT = "Too long for the server. Shorten it, then it is sent again."
private const val SHORTEN_DAY = "This day is too long for the server. Shorten its text in the storage, then send again."
private const val SAVE_ANEW = "Too long for the server. Copy the text and save it anew, shorter."
private const val COPY_TEXT = "It cannot be sent again. Copy the text if you still need it."
private const val NOT_SENT_AGAIN = "It cannot be sent again."

/** The line under the status of the app and the dialog behind it. */
@OptIn(ExperimentalTestApi::class)
class RefusedChangesUiTest {
  private val day = LocalDate(2026, 12, 30)
  private val memo = Memo("memos/1", "A memo of the server")
  private val newNote = refused("op-new", SyncOperationType.CREATE, "A refused note")
  private val loaded = MemosState(memos = listOf(memo), initialDataLoaded = true)
  private val hints = listOf(SHORTEN_TEXT, SHORTEN_DAY, SAVE_ANEW, COPY_TEXT, NOT_SENT_AGAIN)

  // ========== The line ==========

  @Test
  fun `when changes are refused then the line names a text that is too long, with and without a failure of the server`() =
    inBothLayouts { wideLayout ->
      val tooLong = newNote.copy(id = "op-long", status = SyncOperationStatus.TOO_LONG)
      listOf(listOf(newNote) to SOME_REFUSED, listOf(newNote, tooLong) to TOO_LONG).forEach { (refused, text) ->
        listOf(null, ServerFailure(503, ServerFailure.Retry.LOAD)).forEach { failure ->
          show(loaded.copy(syncStatus = SyncStatus(refused = refused), serverFailure = failure), wideLayout)

          onNodeWithTag(AppShellTestTags.STATUS_REFUSED).assertIsDisplayed()
          onNodeWithText(text).assertIsDisplayed()
          onNodeWithText("Show").assertIsDisplayed()
          assertEquals(1, onAllNodesWithText(SOME_REFUSED).fetchCount() + onAllNodesWithText(TOO_LONG).fetchCount())
          assertEquals(if (failure == null) 0 else 1, onAllNodesWithText(FAILURE).fetchCount())
        }
      }
    }

  @Test
  fun `when nothing is refused, or the mode is Offline or Demo, then there is no line`() =
    inBothLayouts { wideLayout ->
      val refused = SyncStatus(refused = listOf(newNote))
      listOf(
        Triple(AppMode.ONLINE, SyncStatus(pendingCount = 1), "no refusal"),
        Triple(AppMode.OFFLINE, refused, "offline"),
        Triple(AppMode.DEMO, refused, "demo"),
      ).forEach { (mode, status, case) ->
        show(loaded.copy(isOfflineMode = mode != AppMode.ONLINE, syncStatus = status), wideLayout, mode)

        assertEquals(0, onAllNodesWithText(SOME_REFUSED).fetchCount(), case)
        onNodeWithTag(AppShellTestTags.STATUS_REFUSED).assertDoesNotExist()
      }
    }

  // ========== The answers ==========

  @Test
  fun `when a button is clicked then the engine gets the shown operations with its choice and the dialog closes`() =
    mapOf("Send again" to RefusalChoice.SEND_AGAIN, "Discard all" to RefusalChoice.DISCARD).forEach { (button, choice) ->
      withRealFeatures { app ->
        onNodeWithText("Show").performClick()
        onNodeWithTag(FeedTestTags.REFUSED_CHANGES_DIALOG).assertIsDisplayed()
        changeQueue(app, SyncStatus(refused = listOf(newNote.copy(content = "Changed since"))))

        onNodeWithText(button).performClick()

        val answers = app.fakes.engine.refusalAnswers
        waitUntil(timeoutMillis = 5_000) { answers.isNotEmpty() }
        assertEquals(listOf(listOf(newNote) to choice), answers.toList())
        onNodeWithTag(FeedTestTags.REFUSED_CHANGES_DIALOG).assertDoesNotExist()
      }
    }

  @Test
  fun `when Close is clicked then the dialog closes, nothing is sent and the line is there until the last refusal goes`() =
    withRealFeatures { app ->
      onNodeWithText("Show").performClick()

      onNodeWithText("Close").performClick()

      onNodeWithTag(FeedTestTags.REFUSED_CHANGES_DIALOG).assertDoesNotExist()
      onNodeWithText(SOME_REFUSED).assertIsDisplayed()
      assertEquals(
        emptyList(),
        app.fakes.engine.refusalAnswers
          .toList(),
      )
      changeQueue(app, SyncStatus())
      onNodeWithText(SOME_REFUSED).assertDoesNotExist()
    }

  // ========== The dialog ==========

  @Test
  fun `when the dialog is open then each refused change has its text and the hint that helps`() =
    inBothLayouts { wideLayout ->
      val marks = refused("op-marks", SyncOperationType.MARKS, DayMarks(day, mapOf("#habits/run" to true)).toContent())
      val edit = refused("op-edit", SyncOperationType.UPDATE, "An edit").copy(baseContent = "Before")
      val oldEdit = edit.copy(baseContent = null)
      val delete = refused("op-delete", SyncOperationType.DELETE, content = null).copy(baseContent = "The deleted text")
      listOf(
        Triple(newNote, listOf("A refused note"), null),
        Triple(newNote.tooLong(), listOf("A refused note"), SHORTEN_TEXT),
        Triple(edit, listOf("An edit"), null),
        Triple(edit.tooLong(), listOf("An edit"), SHORTEN_TEXT),
        Triple(oldEdit, listOf("An edit"), COPY_TEXT),
        Triple(oldEdit.tooLong(), listOf("An edit"), SAVE_ANEW),
        Triple(marks, listOf("Habit marks for Dec 30, 2026"), null),
        Triple(marks.tooLong(), listOf("Habit marks for Dec 30, 2026"), SHORTEN_DAY),
        Triple(marks.copy(content = "unreadable"), listOf("Habit marks for "), null),
        Triple(delete, listOf("Deleted memo", "The deleted text"), null),
        Triple(delete.copy(baseContent = null), listOf("Deleted memo"), NOT_SENT_AGAIN),
      ).forEach { (operation, texts, hint) ->
        show(loaded.copy(openRefusals = listOf(operation)), wideLayout)

        onNodeWithText("Changes not accepted").assertIsDisplayed()
        onNodeWithText("The server did not accept these changes.").assertIsDisplayed()
        texts.forEach { onNodeWithText(it).assertIsDisplayed() }
        assertEquals(listOfNotNull(hint), hints.filter { onAllNodesWithText(it).fetchCount() == 1 }, "$operation")
        assertEquals(0, onAllNodes(hasText("#habits/run", substring = true)).fetchCount(), "$operation")
      }
    }

  @Test
  fun `when only leftovers are refused then they cannot be sent again, only discarded or kept`() =
    inBothLayouts { wideLayout ->
      val leftover = refused("op-old", SyncOperationType.UPDATE, "Of an older version")
      show(loaded.copy(openRefusals = listOf(leftover)), wideLayout)
      onNodeWithText("Send again").assertDoesNotExist()
      onNodeWithText("Discard all").assertIsDisplayed()
      onNodeWithText("Close").assertIsDisplayed()

      show(loaded.copy(openRefusals = listOf(leftover, newNote)), wideLayout)
      onNodeWithText("Send again").assertIsDisplayed()
    }

  @Test
  fun `when a text is over the limit of the server then the changes behind it and all buttons can be reached`() =
    inBothLayouts { wideLayout ->
      val long = newNote.copy(content = "A long line of a long note.\n".repeat(400)).tooLong()
      show(loaded.copy(openRefusals = listOf(long, refused("op-last", SyncOperationType.CREATE, "The last one"))), wideLayout)

      listOf("Send again", "Discard all", "Close").forEach { onNodeWithText(it).assertIsDisplayed() }
      onNodeWithText("The last one").performScrollTo().assertIsDisplayed()
    }

  // ========== Steps ==========

  private fun refused(
    id: String,
    type: SyncOperationType,
    content: String?,
  ) = SyncOperation(id, type, "memos/$id", content, status = SyncOperationStatus.FAILED)

  private fun SyncOperation.tooLong() = copy(status = SyncOperationStatus.TOO_LONG)

  private fun SemanticsNodeInteractionCollection.fetchCount(): Int = fetchSemanticsNodes().size

  private fun ComposeUiTest.show(
    memosState: MemosState,
    wideLayout: Boolean,
    mode: AppMode = AppMode.ONLINE,
  ) {
    val appState = AppState(appMode = mode, periodStartDate = LocalDate(2026, 12, 28))
    setVibitsAppForTest(testFeatures(appState, memosState, HabitsState()), { day }, { day }, wideLayout)
  }

  /** The app with its real features, over a queue with a refused note. */
  private fun withRealFeatures(block: ComposeUiTest.(TestFeaturesGraph) -> Unit) =
    inBothLayouts { wideLayout ->
      val synced = SyncResult.Success(listOf(memo), emptyList())
      val fakes = AppFakes(AppMode.ONLINE)
      fakes.engine.performSyncResult = synced
      fakes.engine.answerRefusedResult = synced
      fakes.syncStatus.value = SyncStatus(refused = listOf(newNote))
      val app = TestFeaturesGraph(fakes)
      try {
        setContent { VibitsTheme(wideLayout = wideLayout) { TestAppRoot(app) } }
        waitForIdle()
        block(app)
      } finally {
        app.close()
      }
    }

  /** Sets what the queue has now and waits until the app knows it. */
  private fun ComposeUiTest.changeQueue(
    app: TestFeaturesGraph,
    status: SyncStatus,
  ) {
    app.fakes.syncStatus.value = status
    waitUntil(timeoutMillis = 5_000) { app.features.memos.state.value.syncStatus == status }
  }
}
