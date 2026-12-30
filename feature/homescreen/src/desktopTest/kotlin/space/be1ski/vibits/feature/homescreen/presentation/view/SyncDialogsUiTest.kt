package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.memos.presentation.view.FeedTestTags
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncEngine
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SyncDialogsUiTest {
  private val conflicts = listOf(conflict("op-1"), conflict("op-2"))

  @Test
  fun `when the sync dot is clicked then the sync log opens and Close closes it`() =
    onlineAppTest(conflicts = emptyList()) {
      onNodeWithTag(FeedTestTags.SYNC_LOG_DIALOG).assertDoesNotExist()

      onNodeWithContentDescription("Synced").performClick()
      onNodeWithTag(FeedTestTags.SYNC_LOG_DIALOG).assertIsDisplayed()

      onNodeWithText("Close").performClick()
      onNodeWithTag(FeedTestTags.SYNC_LOG_DIALOG).assertDoesNotExist()
    }

  @Test
  fun `when Keep local is clicked in the conflict dialog then it closes and is the answer to every shown conflict`() =
    conflictDialogTest(button = "Keep local") { engine ->
      assertEquals(listOf(conflicts to ConflictChoice.KEEP_LOCAL), engine.answers)
    }

  @Test
  fun `when Keep server is clicked in the conflict dialog then it closes and is the answer to every shown conflict`() =
    conflictDialogTest(button = "Keep server") { engine ->
      assertEquals(listOf(conflicts to ConflictChoice.KEEP_SERVER), engine.answers)
    }

  @Test
  fun `when Cancel is clicked in the conflict dialog then it closes without an answer and the sync dot opens it again`() =
    conflictDialogTest(button = "Cancel") { engine ->
      assertEquals(emptyList(), engine.answers)

      onNodeWithContentDescription("Synced").performClick()
      onNodeWithTag(FeedTestTags.SYNC_CONFLICT_DIALOG).assertIsDisplayed()
      onNodeWithTag(FeedTestTags.SYNC_LOG_DIALOG).assertDoesNotExist()
    }

  private fun conflictDialogTest(
    button: String,
    assertAfterClick: ComposeUiTest.(FakeSyncEngine) -> Unit,
  ) = onlineAppTest(conflicts) { engine ->
    onNodeWithTag(FeedTestTags.SYNC_CONFLICT_DIALOG).assertIsDisplayed()

    onNodeWithText(button).performClick()

    onNodeWithTag(FeedTestTags.SYNC_CONFLICT_DIALOG).assertDoesNotExist()
    assertAfterClick(engine)
  }

  private fun conflict(operationId: String) =
    SyncConflict(
      operation = SyncOperation(id = operationId, type = SyncOperationType.UPDATE, memoName = "memos/$operationId", content = "local"),
      operationIds = setOf(operationId),
      localMemo = null,
      serverMemo = null,
    )

  private fun onlineAppTest(
    conflicts: List<SyncConflict>,
    block: ComposeUiTest.(FakeSyncEngine) -> Unit,
  ) = inBothLayouts { wideLayout ->
    val app = TestFeaturesGraph(AppFakes(AppMode.ONLINE).apply { engine.performSyncResult = SyncResult.Success(emptyList(), conflicts) })
    try {
      setContent { VibitsTheme(wideLayout = wideLayout) { TestAppRoot(app) } }
      waitForIdle()
      block(app.fakes.engine)
    } finally {
      app.close()
    }
  }
}
