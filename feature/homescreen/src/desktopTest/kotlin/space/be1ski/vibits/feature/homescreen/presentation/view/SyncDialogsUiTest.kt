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
import space.be1ski.vibits.feature.sync.domain.model.ConflictType
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncEngine
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SyncDialogsUiTest {
  @Test
  fun `when the sync dot is clicked then the sync log opens and Close closes it`() =
    onlineAppTest(SyncResult.Success(emptyList())) {
      onNodeWithTag(FeedTestTags.SYNC_LOG_DIALOG).assertDoesNotExist()

      onNodeWithContentDescription("Synced").performClick()
      onNodeWithTag(FeedTestTags.SYNC_LOG_DIALOG).assertIsDisplayed()

      onNodeWithText("Close").performClick()
      onNodeWithTag(FeedTestTags.SYNC_LOG_DIALOG).assertDoesNotExist()
    }

  @Test
  fun `when Keep local is clicked in the conflict dialog then it closes and the local changes are kept`() =
    conflictDialogTest(button = "Keep local") { engine ->
      assertEquals(1, engine.forceLocalSyncCallCount)
      assertEquals(0, engine.forceServerSyncCallCount)
    }

  @Test
  fun `when Keep server is clicked in the conflict dialog then it closes and the server wins in every conflict`() =
    conflictDialogTest(button = "Keep server") { engine ->
      assertEquals(0, engine.forceLocalSyncCallCount)
      assertEquals(1, engine.forceServerSyncCallCount)
      assertEquals(setOf("op-1", "op-2"), engine.forceServerSyncOperationIds)
    }

  @Test
  fun `when Cancel is clicked in the conflict dialog then it closes and nothing is resolved`() =
    conflictDialogTest(button = "Cancel") { engine ->
      assertEquals(0, engine.forceLocalSyncCallCount)
      assertEquals(0, engine.forceServerSyncCallCount)
    }

  private fun conflictDialogTest(
    button: String,
    assertChoice: (FakeSyncEngine) -> Unit,
  ) = onlineAppTest(SyncResult.Conflict(listOf(conflict("op-1"), conflict("op-2")), memos = emptyList())) { engine ->
    onNodeWithTag(FeedTestTags.SYNC_CONFLICT_DIALOG).assertIsDisplayed()

    onNodeWithText(button).performClick()

    onNodeWithTag(FeedTestTags.SYNC_CONFLICT_DIALOG).assertDoesNotExist()
    assertChoice(engine)
  }

  private fun conflict(operationId: String) =
    SyncConflict(
      operation = SyncOperation(id = operationId, type = SyncOperationType.UPDATE, memoName = "memos/$operationId", content = "local"),
      localMemo = null,
      serverMemo = null,
      conflictType = ConflictType.SERVER_NEWER,
    )

  private fun onlineAppTest(
    firstSync: SyncResult,
    block: ComposeUiTest.(FakeSyncEngine) -> Unit,
  ) = inBothLayouts { wideLayout ->
    val app = TestFeaturesGraph(AppFakes(AppMode.ONLINE).apply { engine.performSyncResult = firstSync })
    try {
      setContent { VibitsTheme(wideLayout = wideLayout) { TestAppRoot(app) } }
      waitForIdle()
      block(app.fakes.engine)
    } finally {
      app.close()
    }
  }
}
