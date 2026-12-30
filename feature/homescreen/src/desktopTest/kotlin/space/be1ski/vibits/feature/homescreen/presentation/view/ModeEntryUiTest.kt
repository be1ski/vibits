package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CompletableDeferred
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.theme.VibitsTheme
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.homescreen.di.AppFakes
import space.be1ski.vibits.feature.homescreen.di.TestAppRoot
import space.be1ski.vibits.feature.homescreen.di.TestFeaturesGraph
import space.be1ski.vibits.feature.homescreen.domain.model.Screen
import space.be1ski.vibits.feature.homescreen.presentation.action.AppAction
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.presentation.view.FeedTestTags
import space.be1ski.vibits.feature.onboarding.presentation.action.OnboardingAction
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ModeEntryUiTest {
  private val note = Memo(name = "memos/1", content = "a note to see")

  @Test
  fun `when credentials are stored but no mode is chosen then a sync runs only after the choice of Online`() =
    liveAppTest(AppMode.NOT_SELECTED) { app ->
      assertEquals(emptyList(), app.fakes.calls)

      onNodeWithText("Use saved").performClick()
      waitForIdle()

      assertEquals(listOf("read", "sync token-1"), app.fakes.calls)
    }

  @Test
  fun `when the first load finds a conflict then the conflict dialog opens over its memos`() {
    val conflict =
      SyncConflict(
        operation = SyncOperation(id = "op-1", type = SyncOperationType.UPDATE, memoName = "memos/1", content = "local"),
        operationIds = setOf("op-1"),
        localMemo = null,
        serverMemo = null,
      )
    liveAppTest(AppMode.ONLINE, prepare = { engine.performSyncResult = SyncResult.Success(listOf(note), listOf(conflict)) }) { app ->
      openFeed(app)

      onNodeWithTag(FeedTestTags.SYNC_CONFLICT_DIALOG).assertIsDisplayed()
      onNodeWithText("a note to see").assertExists()
    }
  }

  @Test
  fun `when Offline is switched to Online with the same credentials then one sync runs after the read`() =
    liveAppTest(AppMode.OFFLINE) { app ->
      assertEquals(listOf("read"), app.fakes.calls)

      saveSettings(app, AppMode.ONLINE, token = "token-1")

      assertEquals(listOf("read", "read", "sync token-1"), app.fakes.calls)
    }

  @Test
  fun `when Offline is switched to Online with new credentials then one sync runs with them`() =
    liveAppTest(AppMode.OFFLINE) { app ->
      saveSettings(app, AppMode.ONLINE, token = "token-2")

      assertEquals(listOf("read", "read", "sync token-2"), app.fakes.calls)
    }

  @Test
  fun `when the same account takes a new token in Online then its memos stay on the screen during the one sync`() =
    liveAppTest(AppMode.ONLINE, prepare = { engine.performSyncResult = SyncResult.Success(listOf(note), conflicts = emptyList()) }) { app ->
      openFeed(app)
      val sync = CompletableDeferred<Unit>()
      app.fakes.syncGate = sync

      saveSettings(app, AppMode.ONLINE, token = "token-2")

      assertEquals(listOf("read", "sync token-1", "sync token-2"), app.fakes.calls)
      onNodeWithText("a note to see").assertExists()

      runOnUiThread { sync.complete(Unit) }
      waitForIdle()

      assertEquals(listOf("read", "sync token-1", "sync token-2"), app.fakes.calls)
      onNodeWithText("a note to see").assertExists()
    }

  @Test
  fun `when another account connects in Online then the old memos leave the screen before its one sync ends`() =
    liveAppTest(AppMode.ONLINE, prepare = { engine.performSyncResult = SyncResult.Success(listOf(note), conflicts = emptyList()) }) { app ->
      openFeed(app)
      onNodeWithText("a note to see").assertExists()
      app.fakes.user = ServerUser("users/bob", createTime = null)
      app.fakes.engine.performSyncResult =
        SyncResult.Success(listOf(Memo(name = "memos/2", content = "a note of the new account")), conflicts = emptyList())
      val sync = CompletableDeferred<Unit>()
      app.fakes.syncGate = sync

      saveSettings(app, AppMode.ONLINE, token = "token-2")

      assertEquals(listOf("read", "sync token-1", "read", "sync token-2"), app.fakes.calls)
      onNodeWithText("a note to see").assertDoesNotExist()

      runOnUiThread { sync.complete(Unit) }
      waitForIdle()

      assertEquals(listOf("read", "sync token-1", "read", "sync token-2"), app.fakes.calls)
      onNodeWithText("a note to see").assertDoesNotExist()
      onNodeWithText("a note of the new account").assertExists()
    }

  @Test
  fun `when the app starts in Online with data of an unknown account then it asks the server whose they are`() =
    liveAppTest(AppMode.ONLINE, prepare = { accounts.clear() }) { app ->
      assertEquals(OnlineAccount("https://memos.example", app.fakes.user), app.fakes.accounts.stored)
      assertEquals(listOf("read", "sync token-1"), app.fakes.calls)
    }

  @Test
  fun `when the app starts in another mode then it does not ask the server about the account`() =
    listOf(AppMode.OFFLINE, AppMode.DEMO, AppMode.NOT_SELECTED).forEach { mode ->
      liveAppTest(mode, prepare = { accounts.clear() }) { app ->
        assertEquals(0, app.fakes.connectionChecks, "$mode")
        assertEquals(null, app.fakes.accounts.stored, "$mode")
      }
    }

  @Test
  fun `when Online is switched to Offline with edited credentials then no sync runs`() =
    liveAppTest(AppMode.ONLINE) { app ->
      saveSettings(app, AppMode.OFFLINE, token = "token-2")

      assertEquals(AppMode.OFFLINE, app.fakes.modes.storedMode)
      assertEquals(listOf("read", "sync token-1", "read"), app.fakes.calls)
    }

  @Test
  fun `when Offline is switched to Online with operations in the queue then the dot shows them without a new write`() =
    liveAppTest(AppMode.OFFLINE, prepare = { syncStatus.value = SyncStatus(pendingCount = 1) }) { app ->
      assertFalse(isPendingDotShown())

      saveSettings(app, AppMode.ONLINE, token = "token-1")

      assertTrue(isPendingDotShown())
    }

  private fun ComposeUiTest.isPendingDotShown(): Boolean {
    val pixels = onRoot().captureToImage().toPixelMap()
    val pendingColor = Color(0xFFFF9800)
    return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] == pendingColor } }
  }

  @Test
  fun `when the onboarding is completed or skipped then the memos it wrote are loaded once and shown`() =
    listOf(OnboardingAction.Completion.GoToDashboard, OnboardingAction.Navigation.Skip).forEach { end ->
      liveAppTest(AppMode.OFFLINE, onboardingCompleted = false) { app ->
        assertEquals(listOf("read"), app.fakes.calls)
        app.fakes.repository.listMemosResult = Result.success(listOf(note))

        runOnUiThread { app.shown.onboarding.send(end) }
        openFeed(app)

        assertEquals(1, app.fakes.repository.listMemosCalls, "$end")
        onNodeWithText("a note to see").assertExists()
      }
    }

  @Test
  fun `when the stored memos cannot be read in Online then the load runs and its failure offers Retry`() =
    liveAppTest(
      AppMode.ONLINE,
      prepare = {
        repository.cachedMemosError = IllegalStateException("the database cannot be read")
        engine.performSyncResult = SyncResult.Error("HTTP 503", MemosHttpException(503), memos = null, conflicts = null)
      },
    ) { app ->
      assertEquals(listOf("read", "sync token-1"), app.fakes.calls)
      onNodeWithTag(AppShellTestTags.FIRST_LOAD_FAILURE).assertExists()

      app.fakes.engine.performSyncResult = SyncResult.Success(listOf(note), emptyList())
      onNodeWithText("Retry").performClick()
      openFeed(app)

      assertEquals(listOf("read", "sync token-1", "sync token-1"), app.fakes.calls)
      onNodeWithText("a note to see").assertExists()
    }

  private fun ComposeUiTest.openFeed(app: TestFeaturesGraph) {
    runOnUiThread { app.features.app.send(AppAction.Navigation.SelectScreen(Screen.FEED)) }
    waitForIdle()
  }

  private fun ComposeUiTest.saveSettings(
    app: TestFeaturesGraph,
    mode: AppMode,
    token: String,
  ) {
    runOnUiThread {
      app.features.openSettings()
      listOf(
        SettingsAction.Input.UpdateToken(token),
        SettingsAction.Input.SelectMode(mode),
        SettingsAction.SaveAndLogs.Save,
      ).forEach(app.features.settings::send)
    }
    waitForIdle()
  }

  private fun liveAppTest(
    mode: AppMode,
    onboardingCompleted: Boolean = true,
    prepare: AppFakes.() -> Unit = {},
    block: ComposeUiTest.(TestFeaturesGraph) -> Unit,
  ) = inBothLayouts { wideLayout ->
    val app = TestFeaturesGraph(AppFakes(mode, onboardingCompleted = onboardingCompleted).apply(prepare))
    try {
      setContent { VibitsTheme(wideLayout = wideLayout) { TestAppRoot(app) } }
      waitForIdle()
      block(app)
    } finally {
      app.close()
    }
  }
}
