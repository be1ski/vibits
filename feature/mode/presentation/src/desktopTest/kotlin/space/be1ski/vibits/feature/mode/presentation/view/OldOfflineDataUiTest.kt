package space.be1ski.vibits.feature.mode.presentation.view

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import org.jetbrains.compose.resources.getString
import space.be1ski.vibits.core.platform.export.createFileExporter
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.storage.OldOfflineData
import space.be1ski.vibits.core.platform.storage.createOldOfflineData
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.platform.test.FakeOldOfflineData
import space.be1ski.vibits.core.platform.test.createFakeLocalConfigProvider
import space.be1ski.vibits.core.strings.generated.Res
import space.be1ski.vibits.core.strings.generated.action_save_old_data
import space.be1ski.vibits.core.strings.generated.msg_export_failed
import space.be1ski.vibits.core.ui.test.runCompactUiTest
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadStoredOrConfiguredCredentialsUseCase
import space.be1ski.vibits.feature.mode.di.ModeSelectionDependencies
import space.be1ski.vibits.feature.mode.di.createModeSelectionFeature
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.SaveAppModeUseCase
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionOldDataEffectHandler
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The real files and the real exporter, in a home folder of the test. */
@OptIn(ExperimentalTestApi::class)
class OldOfflineDataUiTest {
  private val properties = listOf("user.home", "vibits.env").associateWith { System.getProperty(it) }
  private val home = createTempDirectory("vibits-old-data-ui").toFile()
  private val source = File(home, "Documents/Vibits/memos.json")

  @BeforeTest
  fun setUp() {
    System.setProperty("user.home", home.path)
    System.clearProperty("vibits.env")
    source.parentFile.mkdirs()
  }

  @AfterTest
  fun tearDown() {
    properties.forEach { (key, value) -> if (value == null) System.clearProperty(key) else System.setProperty(key, value) }
    home.deleteRecursively()
  }

  @Test
  fun `when the old data is there or nobody can tell then the button shows, after a failed reset too, and not when there is none`() =
    inBothLayouts { wideLayout ->
      listOf(true, null, false).forEach { isThere ->
        listOf(false, true).forEach { isResetFailed ->
          val state = ModeSelectionState(isResetFailed = isResetFailed)
          start(wideLayout, FakeOldOfflineData().apply { look = { isThere } }, state)

          val button = onNode(hasText(getString(Res.string.action_save_old_data)))
          if (isThere == false) button.assertDoesNotExist() else button.assertIsDisplayed().assertIsEnabled()
        }
      }
    }

  @Test
  fun `when the button is pressed then the file at the path on the screen equals the source, JSON or not`() =
    inBothLayouts { wideLayout ->
      listOf(
        "{\n    \"memos\": [\n        {\n            \"name\": \"memos/1\",\n            \"content\": \"Снег 🌨\"\n        }\n    ]\n}",
        "\uFEFF{ \"memos\": [ cut o\r\n",
      ).map { it.encodeToByteArray() }.forEach { bytes ->
        source.writeBytes(bytes)
        start(wideLayout)

        pressButton()

        val file = File(shownFile())
        assertEquals(File(home, "Documents/Vibits/vibits_old_2026-12-31T10-00-00.json"), file)
        assertContentEquals(bytes, file.readBytes())
        assertContentEquals(bytes, source.readBytes())
        file.delete()
        assertEquals(listOf("memos.json"), source.parentFile.list()?.toList())
      }
    }

  @Test
  fun `when the source is gone, no text, a folder or empty at the press then the screen says so, writes nothing and can try again`() =
    inBothLayouts { wideLayout ->
      listOf<() -> Unit>(
        { },
        { source.writeBytes("{\"memos\":[]}".encodeToByteArray().also { it[3] = 0xFF.toByte() }) },
        { source.mkdirs() },
        { source.writeText("") },
      ).forEach { damage ->
        source.writeText("{}")
        start(wideLayout)
        waitForButton()
        source.delete()
        damage()

        pressButton()
        waitUntilExactlyOneExists(hasText(getString(Res.string.msg_export_failed)), timeoutMillis = TIMEOUT)
        onNode(hasText(getString(Res.string.msg_export_failed))).assertIsDisplayed()
        assertEquals(emptyList(), source.parentFile.list()?.filter { it != "memos.json" })

        source.delete()
        source.writeText("{}")
        pressButton()
        val file = File(shownFile())
        onNode(hasText(getString(Res.string.msg_export_failed))).assertDoesNotExist()
        assertEquals("{}", file.readText())
        file.delete()
      }
    }

  @Test
  fun `when the window is too low then the button is reached by scrolling and its answer can be read`() =
    runDesktopComposeUiTest(width = 640, height = 400) {
      source.writeText("{}")
      start(wideLayout = false)
      waitForButton()

      onNodeWithTag(ModeSelectionTestTags.OLD_DATA_BUTTON).performScrollTo()
      pressButton()

      assertEquals("{}", File(shownFile()).readText())
      val answer = onNode(hasText("vibits_old_", substring = true)).assertIsDisplayed().getUnclippedBoundsInRoot()
      assertTrue(answer.top >= 0.dp && answer.bottom <= 400.dp, "$answer")
    }

  @Test
  fun `when a mode is pressed during a slow read then the file still goes out and the mode can be chosen after it`() =
    inBothLayouts { wideLayout ->
      val disk = CompletableDeferred<String>()
      val slow =
        FakeOldOfflineData().apply {
          look = { true }
          read = { disk.await() }
        }
      val modes = start(wideLayout, slow)
      val offline = if (wideLayout) ModeSelectionTestTags.OFFLINE_CARD else ModeSelectionTestTags.OFFLINE_BUTTON
      pressButton()

      onNodeWithTag(offline).performClick()
      waitForIdle()
      assertEquals(0, modes.saveCalls)

      disk.complete("{}")
      val file = File(shownFile())
      assertEquals("{}", file.readText())
      file.delete()
      onNodeWithTag(offline).performClick()
      waitForIdle()
      assertEquals(AppMode.OFFLINE, modes.storedMode)
    }

  private fun inBothLayouts(test: suspend ComposeUiTest.(Boolean) -> Unit) {
    runWideUiTest { test(true) }
    runCompactUiTest { test(false) }
  }

  private fun ComposeUiTest.start(
    wideLayout: Boolean,
    oldOfflineData: OldOfflineData = createOldOfflineData(),
    state: ModeSelectionState = ModeSelectionState(),
  ): FakeAppModeRepository {
    val modes = FakeAppModeRepository()
    val credentials = LoadCredentialsUseCase(FakeCredentialsRepository())
    val feature =
      createModeSelectionFeature(
        ModeSelectionDependencies(
          checkServer = { error("nobody connects here") },
          connectServer = { _, _ -> error("nobody connects here") },
          loadStoredOrConfiguredCredentials = LoadStoredOrConfiguredCredentialsUseCase(credentials, createFakeLocalConfigProvider()),
          saveAppMode = SaveAppModeUseCase(modes),
          oldDataHandler = ModeSelectionOldDataEffectHandler(oldOfflineData, createFileExporter(), FakeClock()),
        ),
        state,
      )
    setThemedContent(wideLayout = wideLayout) {
      LaunchedEffect(feature) { feature.launchIn(this) }
      ModeSelectionScreen(feature)
    }
    waitForIdle()
    return modes
  }

  /** The look at the disk runs beside the test. */
  private suspend fun ComposeUiTest.waitForButton(): SemanticsNodeInteraction {
    val button = hasText(getString(Res.string.action_save_old_data))
    waitUntilExactlyOneExists(button, timeoutMillis = TIMEOUT)
    return onNode(button)
  }

  private suspend fun ComposeUiTest.pressButton() = waitForButton().assertIsDisplayed().performClick()

  /** The answer as it stands on the screen. */
  private fun ComposeUiTest.shownFile(): String {
    val answer = hasText("vibits_old_", substring = true)
    waitUntilExactlyOneExists(answer, timeoutMillis = TIMEOUT)
    return onNode(answer)
      .fetchSemanticsNode()
      .config[SemanticsProperties.Text]
      .single()
      .text
  }

  private companion object {
    const val TIMEOUT = 5_000L
  }
}
