package space.be1ski.vibits.feature.homescreen.presentation.view

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.semantics.AccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import space.be1ski.vibits.core.elm.test.RecordingFeature
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialFields
import space.be1ski.vibits.core.ui.form.rememberCredentialFormFields
import space.be1ski.vibits.core.ui.test.runWideUiTest
import space.be1ski.vibits.core.ui.test.setThemedContent
import space.be1ski.vibits.feature.memos.domain.model.ExportResult
import space.be1ski.vibits.feature.memos.domain.repository.ExportService
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect
import space.be1ski.vibits.feature.mode.presentation.reducer.modeSelectionReducer
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import space.be1ski.vibits.feature.mode.presentation.view.ModeSelectionScreen
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.reducer.settingsReducer
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import space.be1ski.vibits.feature.settings.presentation.view.SettingsDialog
import space.be1ski.vibits.feature.settings.presentation.view.SettingsPage
import kotlin.test.Test
import kotlin.test.assertEquals

private const val SERVER_ADDRESS = "Server address"
private const val ACCESS_TOKEN = "Access token"
private const val SAVE = "Save"
private const val ONE_FRAME_MS = 16L
private const val THREE_FRAMES_MS = 48L

private val isMac = System.getProperty("os.name").startsWith("Mac")

@OptIn(ExperimentalTestApi::class)
internal fun DesktopComposeUiTest.pressUndo() = pressKeyAtOnce(Key.Z, shortcut = true)

@OptIn(ExperimentalTestApi::class)
internal fun DesktopComposeUiTest.pressRedo() = pressKeyAtOnce(Key.Y, shortcut = true)

/** performKeyInput cannot be used inside [inOneCall]. */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
internal fun DesktopComposeUiTest.pressKeyAtOnce(
  key: Key,
  shortcut: Boolean = false,
) {
  scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown, isMetaPressed = shortcut && isMac, isCtrlPressed = shortcut && !isMac))
}

/**
 * Neither a frame nor a state notification comes while [block] runs. The snapshot is what holds the notification back:
 * the desktop scene sends one after every key, other platforms do not.
 */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.inOneCall(block: () -> Unit) {
  mainClock.autoAdvance = false
  runOnUiThread { Snapshot.withMutableSnapshot(block) }
}

/** Finding a node lets coroutines run, so it is done here, before the call that has to go without them. */
internal fun SemanticsNodeInteraction.preparedClick(): () -> Unit {
  val click = fetchSemanticsNode().config[SemanticsActions.OnClick].action
  return { assertEquals(true, click?.invoke()) }
}

internal fun SemanticsNodeInteraction.preparedTextAction(
  key: SemanticsPropertyKey<AccessibilityAction<(AnnotatedString) -> Boolean>>,
): (String) -> Unit {
  val act = fetchSemanticsNode().config[key].action
  return { text -> assertEquals(true, act?.invoke(AnnotatedString(text))) }
}

@OptIn(ExperimentalTestApi::class)
class CredentialFieldsUiTest {
  private val shortcutKey = if (isMac) Key.MetaLeft else Key.CtrlLeft
  private val exportService =
    object : ExportService {
      override fun exportLogs() = ExportResult.Success("/fake")

      override fun exportMemos() = ExportResult.Success("/fake")
    }

  @Test
  fun `when an address is typed one key per frame and the answers come a frame late then it arrives whole`() =
    credentialsTest(roundTripMs = ONE_FRAME_MS) { host ->
      typeOneKeyPerFrame(SERVER_ADDRESS, "abcdef")

      assertEquals("abcdef", host.baseUrl)
      field(SERVER_ADDRESS).assertTextContains("abcdef")
    }

  @Test
  fun `when an address is typed one key per frame and the answers come three frames late then it arrives whole`() =
    credentialsTest(roundTripMs = THREE_FRAMES_MS) { host ->
      typeOneKeyPerFrame(SERVER_ADDRESS, "abcdef")

      assertEquals("abcdef", host.baseUrl)
      field(SERVER_ADDRESS).assertTextContains("abcdef")
    }

  @Test
  fun `when a token is typed one key per frame and the answers come a frame late then it arrives whole`() =
    credentialsTest(roundTripMs = ONE_FRAME_MS) { host ->
      typeOneKeyPerFrame(ACCESS_TOKEN, "abcdef")

      assertEquals("abcdef", host.token)
    }

  @Test
  fun `when a token is typed one key per frame and the answers come three frames late then it arrives whole`() =
    credentialsTest(roundTripMs = THREE_FRAMES_MS) { host ->
      typeOneKeyPerFrame(ACCESS_TOKEN, "abcdef")

      assertEquals("abcdef", host.token)
    }

  @Test
  fun `when a typed letter is deleted before its answer comes then the credentials end up empty`() =
    credentialsTest(roundTripMs = THREE_FRAMES_MS) { host ->
      for (label in listOf(SERVER_ADDRESS, ACCESS_TOKEN)) {
        mainClock.autoAdvance = false
        field(label).performTextInput("a")
        mainClock.advanceTimeByFrame()
        field(label).performTextClearance()
        finishRoundTrips()
      }

      assertEquals("" to "", host.baseUrl to host.token)
    }

  @Test
  fun `when saved credentials are filled in then they replace the typed text and are not reported as typed`() =
    credentialsTest(roundTripMs = ONE_FRAME_MS) { host ->
      typeOneKeyPerFrame(SERVER_ADDRESS, "abc")
      typeOneKeyPerFrame(ACCESS_TOKEN, "abc")
      host.reported.clear()

      host.fill(SERVER_ADDRESS, "https://memos.example")
      host.fill(ACCESS_TOKEN, "saved")
      finishRoundTrips()
      assertEquals(emptyList(), host.reported)

      typeOneKeyPerFrame(SERVER_ADDRESS, "/")
      typeOneKeyPerFrame(ACCESS_TOKEN, "+")
      assertEquals(listOf("https://memos.example/", "saved+"), host.reported)
    }

  @Test
  fun `when the filled in token was typed before then it still replaces the text`() =
    credentialsTest(roundTripMs = ONE_FRAME_MS) { host ->
      typeOneKeyPerFrame(ACCESS_TOKEN, "savedx")

      host.fill(ACCESS_TOKEN, "saved")
      finishRoundTrips()

      typeOneKeyPerFrame(ACCESS_TOKEN, "+")
      assertEquals("saved+", host.token)
    }

  @Test
  fun `when the state skips answers and one of the skipped texts is filled in then it replaces the text`() =
    credentialsTest(roundTripMs = ONE_FRAME_MS) { host ->
      mainClock.autoAdvance = false
      field(ACCESS_TOKEN).performTextInput("saved")
      field(ACCESS_TOKEN).performTextInput("x")
      finishRoundTrips()
      assertEquals(listOf("saved", "savedx"), host.reported)

      host.fill(ACCESS_TOKEN, "saved")
      finishRoundTrips()

      typeOneKeyPerFrame(ACCESS_TOKEN, "+")
      assertEquals("saved+", host.token)
    }

  @Test
  fun `when a text typed on the way to the current one is filled in then it replaces the text`() =
    credentialsTest(roundTripMs = null) { host ->
      for (label in listOf(SERVER_ADDRESS, ACCESS_TOKEN)) {
        mainClock.autoAdvance = false
        for (typed in listOf("a", "ab", "a")) {
          field(label).performTextReplacement(typed)
          mainClock.advanceTimeByFrame()
        }
        host.answerAll()
        finishRoundTrips()

        host.fill(label, "ab")
        finishRoundTrips()
        host.reported.clear()
        field(label).performTextInput("+")
        finishRoundTrips()
        assertEquals(listOf("ab+"), host.reported)
      }
    }

  @Test
  fun `when a letter is typed and removed before the state answers and that text is filled in then it replaces the text`() =
    credentialsTest(roundTripMs = null) { host ->
      for (label in listOf(SERVER_ADDRESS, ACCESS_TOKEN)) {
        host.fill(label, "a")
        finishRoundTrips()
        mainClock.autoAdvance = false
        for (typed in listOf("ab", "a")) {
          field(label).performTextReplacement(typed)
          mainClock.advanceTimeByFrame()
        }
        host.answerAll()
        finishRoundTrips()

        host.fill(label, "ab")
        finishRoundTrips()
        host.reported.clear()
        field(label).performTextInput("+")
        finishRoundTrips()
        assertEquals(listOf("ab+"), host.reported)
      }
    }

  @Test
  fun `when a letter is typed and removed within one frame and that text is filled in then it replaces the text`() =
    credentialsTest(roundTripMs = null) { host ->
      for (label in listOf(SERVER_ADDRESS, ACCESS_TOKEN)) {
        host.fill(label, "a")
        finishRoundTrips()
        mainClock.autoAdvance = false
        field(label).performTextReplacement("ab")
        field(label).performTextReplacement("a")
        host.answerAll()

        host.fill(label, "ab")
        finishRoundTrips()
        host.reported.clear()
        field(label).performTextInput("+")
        finishRoundTrips()
        assertEquals(listOf("ab+"), host.reported)
      }
    }

  @Test
  fun `when Save is pressed right after typing the address then it is reported once and before Save`() =
    credentialsTest(roundTripMs = ONE_FRAME_MS) { host ->
      typeAndPressSaveInOneCall(SERVER_ADDRESS, "abc")
      finishRoundTrips()

      assertEquals(listOf("abc", SAVE), host.reported)
    }

  @Test
  fun `when Save is pressed right after typing the token then it is reported once and before Save`() =
    credentialsTest(roundTripMs = ONE_FRAME_MS) { host ->
      typeAndPressSaveInOneCall(ACCESS_TOKEN, "abc")
      finishRoundTrips()

      assertEquals(listOf("abc", SAVE), host.reported)
    }

  @Test
  fun `when typing is undone and redone with the keyboard then each text is reported once`() =
    credentialsTest(roundTripMs = ONE_FRAME_MS) { host ->
      for (label in listOf(SERVER_ADDRESS, ACCESS_TOKEN)) {
        host.reported.clear()
        field(label).performTextInput("abc")
        finishRoundTrips()

        field(label).performKeyInput { withKeyDown(shortcutKey) { pressKey(Key.Z) } }
        finishRoundTrips()
        assertEquals(listOf("abc", ""), host.reported)

        field(label).performKeyInput { withKeysDown(listOf(shortcutKey, Key.ShiftLeft)) { pressKey(Key.Z) } }
        finishRoundTrips()
        assertEquals(listOf("abc", "", "abc"), host.reported)
      }
    }

  @Test
  fun `when typing is undone and Save is pressed at once in mode selection then Submit comes after the text on the screen`() =
    withEnglishLocale {
      runWideUiTest {
        val feature = modeSelection()
        setThemedContent { ModeSelectionScreen(feature) }
        val sent = listOf(SERVER_ADDRESS, ACCESS_TOKEN).map { label -> undoAndSave(label) { feature.actions } }

        assertEquals(
          listOf(
            listOf(
              ModeSelectionAction.Input.UpdateBaseUrl("abc"),
              ModeSelectionAction.Input.UpdateBaseUrl(""),
              ModeSelectionAction.Validation.Submit,
            ),
            listOf(
              ModeSelectionAction.Input.UpdateToken("abc"),
              ModeSelectionAction.Input.UpdateToken(""),
              ModeSelectionAction.Validation.Submit,
            ),
          ),
          sent,
        )
      }
    }

  @Test
  fun `when typing is undone and Save is pressed at once in settings then Save comes after the text on the screen`() =
    withEnglishLocale {
      val state = SettingsState(isOpen = true, appMode = AppMode.ONLINE)
      val screens =
        listOf<@Composable ((SettingsAction) -> Unit) -> Unit>(
          { dispatch -> SettingsPage(state = state, dispatch = dispatch, exportService = exportService) },
          { dispatch -> SettingsDialog(state = state, dispatch = dispatch, exportService = exportService) },
        )
      val sent =
        screens.map { screen ->
          val actions = mutableListOf<SettingsAction>()
          runDesktopComposeUiTest(width = 900, height = 1200) {
            setThemedContent { screen(actions::add) }
            for (label in listOf(SERVER_ADDRESS, ACCESS_TOKEN)) undoAndSave(label) { actions }
          }
          actions
        }

      val expected =
        listOf(
          SettingsAction.Input.UpdateBaseUrl("abc"),
          SettingsAction.Input.UpdateBaseUrl(""),
          SettingsAction.SaveAndLogs.Save,
          SettingsAction.Input.UpdateToken("abc"),
          SettingsAction.Input.UpdateToken(""),
          SettingsAction.SaveAndLogs.Save,
        )
      assertEquals(listOf(expected, expected), sent)
    }

  @Test
  fun `when a letter is typed and undone before the next notification then the text on the screen is reported`() =
    credentialsTest(roundTripMs = ONE_FRAME_MS) { host ->
      for (label in listOf(SERVER_ADDRESS, ACCESS_TOKEN)) {
        field(label).performTextInput("a")
        finishRoundTrips()
        val replaceText = field(label).preparedTextAction(SemanticsActions.SetText)
        inOneCall {
          replaceText("ab")
          pressUndo()
        }
        finishRoundTrips()
      }

      assertEquals("a" to "a", host.baseUrl to host.token)
    }

  @Test
  fun `when the same letter is typed and undone twice then the text on the screen is reported both times`() =
    credentialsTest(roundTripMs = ONE_FRAME_MS) { host ->
      field(ACCESS_TOKEN).performTextInput("a")
      finishRoundTrips()
      val replaceText = field(ACCESS_TOKEN).preparedTextAction(SemanticsActions.SetText)
      repeat(2) {
        inOneCall {
          replaceText("ab")
          pressUndo()
        }
        finishRoundTrips()
      }

      assertEquals(listOf("a", "ab", "a", "ab", "a"), host.reported)
    }

  @Test
  fun `when a deleted text is brought back by undo and the app stops before the next frame then the text is reported`() =
    withEnglishLocale {
      runWideUiTest {
        val lifecycleOwner = ResumedLifecycleOwner()
        val reported = mutableListOf<String>()
        setThemedContent {
          CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
            Column {
              CredentialFields(
                rememberCredentialFormFields(
                  baseUrl = "",
                  token = "",
                  fillId = 0,
                  onBaseUrlChange = { reported += it },
                  onTokenChange = { reported += it },
                ),
              )
            }
          }
        }
        for (label in listOf(SERVER_ADDRESS, ACCESS_TOKEN)) {
          field(label).performTextInput("abc")
          waitForIdle()
          field(label).performTextClearance()
          waitForIdle()
          reported.clear()

          var reportedAtStop = emptyList<String>()
          inOneCall {
            pressUndo()
            lifecycleOwner.lifecycle.currentState = Lifecycle.State.CREATED
            reportedAtStop = reported.toList()
          }
          assertEquals(listOf("abc"), reportedAtStop, label)

          runOnUiThread { lifecycleOwner.lifecycle.currentState = Lifecycle.State.RESUMED }
          finishRoundTrips()
        }
      }
    }

  @Test
  fun `when the dialog of mode selection is opened again then the typed credentials are gone from the screen`() =
    withEnglishLocale {
      runWideUiTest {
        val feature = modeSelection()
        setThemedContent { ModeSelectionScreen(feature) }
        field(SERVER_ADDRESS).performTextInput("https://typed.example")
        waitForIdle()

        val closed = modeSelectionReducer(ModeSelectionAction.Dialog.Dismiss, feature.state.value).state
        feature.setState(modeSelectionReducer(ModeSelectionAction.Dialog.Show, closed).state)
        field(SERVER_ADDRESS).assertExists()
        onNodeWithText("https://typed.example").assertDoesNotExist()
      }
    }

  @Test
  fun `when settings are opened again then the saved credentials replace the typed ones on the screen`() =
    withEnglishLocale {
      runWideUiTest {
        var state by mutableStateOf(openSettings(SettingsState(), "https://saved.example"))
        setThemedContent {
          SettingsPage(
            state = state,
            dispatch = {},
            exportService = exportService,
          )
        }
        field(SERVER_ADDRESS).performTextReplacement("https://typed.example")
        waitForIdle()

        state = openSettings(settingsReducer(SettingsAction.Dialog.Dismiss, state).state, "https://saved.example")
        field(SERVER_ADDRESS).assertTextContains("https://saved.example")
      }
    }

  private fun modeSelection() =
    RecordingFeature<ModeSelectionAction, ModeSelectionState, ModeSelectionEffect.Command, ModeSelectionEffect.Notification>(
      ModeSelectionState(showCredentialsDialog = true),
    )

  /** Returns what [actions] gained. */
  private fun <T> DesktopComposeUiTest.undoAndSave(
    label: String,
    actions: () -> List<T>,
  ): List<T> {
    val before = actions().size
    field(label).performTextInput("abc")
    waitForIdle()
    val pressSave = onNodeWithText(SAVE).preparedClick()
    inOneCall {
      pressUndo()
      pressSave()
    }
    finishRoundTrips()
    return actions().drop(before)
  }

  private fun openSettings(
    state: SettingsState,
    baseUrl: String,
  ): SettingsState =
    settingsReducer(
      SettingsAction.Dialog.Open(
        baseUrl = baseUrl,
        token = "saved",
        appMode = AppMode.ONLINE,
        language = AppLanguage.ENGLISH,
        theme = AppTheme.SYSTEM,
        syncDebounceSeconds = 30,
      ),
      state,
    ).state

  private fun credentialsTest(
    roundTripMs: Long?,
    block: DesktopComposeUiTest.(CredentialsHost) -> Unit,
  ) = withEnglishLocale {
    runWideUiTest {
      val host = CredentialsHost()
      setThemedContent {
        val scope = rememberCoroutineScope()

        fun report(
          typed: String,
          answer: () -> Unit,
        ) {
          host.reported += typed
          if (roundTripMs == null) {
            host.heldAnswers += answer
          } else {
            scope.launch {
              delay(roundTripMs)
              answer()
            }
          }
        }
        Column {
          CredentialFields(
            rememberCredentialFormFields(
              baseUrl = host.baseUrl,
              token = host.token,
              fillId = host.fillId,
              onBaseUrlChange = { typed -> report(typed) { host.baseUrl = typed } },
              onTokenChange = { typed -> report(typed) { host.token = typed } },
            ),
          )
          Button(onClick = { host.reported += SAVE }) { Text(SAVE) }
        }
      }
      block(host)
    }
  }

  private fun ComposeUiTest.field(label: String) = onNode(hasSetTextAction() and hasText(label))

  private fun ComposeUiTest.typeOneKeyPerFrame(
    label: String,
    text: String,
  ) {
    mainClock.autoAdvance = false
    text.forEach {
      field(label).performTextInput(it.toString())
      mainClock.advanceTimeByFrame()
    }
    finishRoundTrips()
  }

  private fun ComposeUiTest.typeAndPressSaveInOneCall(
    label: String,
    text: String,
  ) {
    val insertText = field(label).preparedTextAction(SemanticsActions.InsertTextAtCursor)
    val pressSave = onNodeWithText(SAVE).preparedClick()
    inOneCall {
      insertText(text)
      pressSave()
    }
  }

  private fun ComposeUiTest.finishRoundTrips() {
    mainClock.advanceTimeBy(THREE_FRAMES_MS * 4)
    mainClock.autoAdvance = true
    waitForIdle()
  }
}

private class CredentialsHost {
  var fillId by mutableIntStateOf(0)
    private set
  var baseUrl by mutableStateOf("")
  var token by mutableStateOf("")
  val reported = mutableListOf<String>()
  val heldAnswers = mutableListOf<() -> Unit>()

  /** Fills a value in from outside, as opening Settings does; the answers to typing leave [fillId] alone. */
  fun fill(
    label: String,
    value: String,
  ) {
    if (label == SERVER_ADDRESS) baseUrl = value else token = value
    fillId++
  }

  fun answerAll() {
    heldAnswers.forEach { it() }
    heldAnswers.clear()
  }
}
